package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import org.junit.Test;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class SeleccionGraficaTest {
    private Serie serie(boolean semana, Magnitud m) {
        int n = semana ? 56 : 48;
        long paso = semana ? 10800000L : 1800000L;
        long desde = Instant.parse("2026-11-21T23:35:00Z").toEpochMilli();
        Double[] valores = new Double[n];
        Arrays.fill(valores, m.limiteMedio * 0.8);
        Serie s = new Serie(valores, null, desde, desde + n * paso, paso);
        s.origen = new String[n];
        Arrays.fill(s.origen, "real");
        return s;
    }

    private List<SeleccionGrafica> tocar(Serie s, Magnitud m, int indice, double ancho) {
        double[] limites = GraficaHistorica.limites(s, m);
        double x = s.posicionTemporal(s.instanteDelTramo(indice)) * ancho;
        Double valor = s.valores[indice] == null ? s.aprox[indice] : s.valores[indice];
        double y = valor == null ? 100 : (limites[1] - valor) / (limites[1] - limites[0]) * 200;
        return SeleccionGrafica.candidatos(s, m, x, y, ancho, 200, 16);
    }

    @Test public void seleccionaLaMediaEnSuCoordenadaEnAmbosPeriodosYTresMagnitudes() {
        for (boolean semana : new boolean[]{false, true}) for (Magnitud m : Magnitud.values()) {
            Serie s = serie(semana, m);
            for (double ancho : new double[]{220, 340, 700}) {
                SeleccionGrafica p = tocar(s, m, 15, ancho).get(0);
                assertEquals(SeleccionGrafica.Tipo.MEDIA, p.tipo);
                assertEquals(15, p.indice);
                assertEquals(s.valores[15], p.valor);
                assertEquals(s.desde + 15 * s.pasoMs, p.desde);
                assertEquals(s.desde + 16 * s.pasoMs, p.hasta);
            }
        }
    }

    @Test public void picosConservanIdentidadHoraYValorAunqueNoEstanEnLaCurva() {
        Serie s = serie(false, Magnitud.O3);
        for (int i = 0; i < 3; i++) {
            long instante = s.desde + (i + 1) * 3600000L + 12345;
            s.picos.add(new Serie.Evento(instante, instante, 0.12 - i * 0.01, "alto", "simulado"));
        }
        double[] limites = GraficaHistorica.limites(s, Magnitud.O3);
        for (int i = 0; i < 3; i++) {
            Serie.Evento e = s.picos.get(i);
            List<SeleccionGrafica> lista = SeleccionGrafica.candidatos(s, Magnitud.O3,
                    s.posicionTemporal(e.desde) * 340, (limites[1] - e.valor) / (limites[1] - limites[0]) * 200,
                    340, 200, 10);
            SeleccionGrafica p = lista.get(0);
            assertEquals("P" + (i + 1), p.id());
            assertEquals(e.desde, p.desde);
            assertEquals(e.valor, p.valor, 0);
            assertEquals("simulado", p.origen);
            assertEquals("alto", p.nivel);
        }
    }

    @Test public void alertaRecortadaConservaLosExtremosOriginalesYMaximoDeBackend() {
        Serie s = serie(true, Magnitud.O3);
        s.alertas.add(new Serie.Evento(s.desde - 999, s.hasta + 777, 0.097, "alto", "mixto"));
        List<SeleccionGrafica> lista = SeleccionGrafica.candidatos(s, Magnitud.O3, 100, 0, 340, 200, 10);
        SeleccionGrafica a = lista.stream().filter(p -> p.tipo == SeleccionGrafica.Tipo.ALERTA).findFirst().get();
        assertEquals(s.desde - 999, a.desde);
        assertEquals(s.hasta + 777, a.hasta);
        assertEquals(0.097, a.valor, 0);
        assertEquals("mixto", a.origen);
        assertEquals("alto", a.nivel);
    }

    @Test public void interpolacionNuncaHeredaOrigenNiSustituyeLaMediaExistente() {
        Serie s = serie(false, Magnitud.O3);
        s.valores[4] = null;
        s.aprox[4] = 0.045;
        s.origen[4] = "real";
        SeleccionGrafica p = tocar(s, Magnitud.O3, 4, 340).get(0);
        assertEquals(SeleccionGrafica.Tipo.APROXIMACION, p.tipo);
        assertNull(p.origen);
        s.valores[4] = 0.060;
        assertEquals(SeleccionGrafica.Tipo.MEDIA, SeleccionGrafica.intervalo(s, Magnitud.O3, 4).tipo);
        assertEquals(0.060, SeleccionGrafica.intervalo(s, Magnitud.O3, 4).valor, 0);
    }

    @Test public void huecoNoSeConvierteEnCeroYElCeroRealEsSeleccionable() {
        Serie s = serie(false, Magnitud.TEMP);
        s.valores[9] = null;
        SeleccionGrafica vacio = tocar(s, Magnitud.TEMP, 9, 340).stream()
                .filter(p -> p.indice == 9).findFirst().get();
        assertEquals(SeleccionGrafica.Tipo.AUSENTE, vacio.tipo);
        assertNull(vacio.valor);
        s.valores[9] = 0.0;
        SeleccionGrafica cero = tocar(s, Magnitud.TEMP, 9, 340).get(0);
        assertEquals(SeleccionGrafica.Tipo.MEDIA, cero.tipo);
        assertEquals(0, cero.valor, 0);
    }

    @Test public void picoMediaYDosAlertasCoincidentesSiguenSiendoOpcionesIndependientes() {
        Serie s = serie(false, Magnitud.O3);
        long t = s.instanteDelTramo(10);
        s.picos.add(new Serie.Evento(t, t, s.valores[10], "bajo", "real"));
        s.picos.add(new Serie.Evento(t, t, s.valores[10], "bajo", "simulado"));
        s.alertas.add(new Serie.Evento(t - 1000, t + 1000, 0.093, "alto", "real"));
        s.alertas.add(new Serie.Evento(t - 2000, t + 2000, 0.094, "alto", "simulado"));
        List<SeleccionGrafica> lista = tocar(s, Magnitud.O3, 10, 340);
        for (String id : new String[]{"P1", "P2", "A1", "A2", "I11"})
            assertEquals(1, lista.stream().filter(p -> id.equals(p.id())).count());
    }

    @Test public void intervalosProximosSeOfrecenSinCambiarSusFechas() {
        Serie s = serie(true, Magnitud.RUIDO);
        List<SeleccionGrafica> lista = tocar(s, Magnitud.RUIDO, 20, 220);
        assertTrue(lista.stream().anyMatch(p -> p.indice == 19));
        assertTrue(lista.stream().anyMatch(p -> p.indice == 21));
        for (SeleccionGrafica p : lista) assertEquals(s.desde + p.indice * s.pasoMs, p.desde);
    }

    @Test public void fueraDelAreaNoSeSeleccionaNadaYExtremosPertenecenALaVentana() {
        Serie s = serie(true, Magnitud.O3);
        assertTrue(SeleccionGrafica.candidatos(s, Magnitud.O3, -1, 20, 340, 200, 16).isEmpty());
        assertTrue(SeleccionGrafica.candidatos(s, Magnitud.O3, 341, 20, 340, 200, 16).isEmpty());
        assertTrue(SeleccionGrafica.candidatos(s, Magnitud.O3, 20, -1, 340, 200, 16).isEmpty());
        assertEquals(0, SeleccionGrafica.candidatos(s, Magnitud.O3, 0, 0, 340, 200, 1).get(0).indice);
        assertEquals(55, SeleccionGrafica.candidatos(s, Magnitud.O3, 340, 0, 340, 200, 1).get(0).indice);
    }

    @Test public void sinEventosSeConsultaLaSerieSinInventarPicosOAlertas() {
        Serie s = serie(false, Magnitud.O3);
        assertTrue(tocar(s, Magnitud.O3, 1, 340).stream().allMatch(p -> p.tipo == SeleccionGrafica.Tipo.MEDIA));
        assertNull(SeleccionGrafica.pico(s, 0));
        assertNull(SeleccionGrafica.alerta(s, 0));
    }

    @Test public void serieTotalmenteVaciaPermiteIdentificarElIntervaloAusente() {
        Serie s = serie(false, Magnitud.O3);
        Arrays.fill(s.valores, null);
        List<SeleccionGrafica> lista = SeleccionGrafica.candidatos(s, Magnitud.O3, 100, 100, 340, 200, 16);
        assertEquals(1, lista.size());
        assertEquals(SeleccionGrafica.Tipo.AUSENTE, lista.get(0).tipo);
    }

    @Test public void sinMetadatosTemporalesNoInventaHoras() {
        Serie s = new Serie(new Double[]{0.04, 0.05}, null);
        assertTrue(SeleccionGrafica.candidatos(s, Magnitud.O3, 100, 100, 340, 200, 16).isEmpty());
        assertNull(SeleccionGrafica.intervalo(s, Magnitud.O3, 0));
    }

    @Test public void noOfreceFranjasNoPintadasPeroPermiteConsultarSusReferencias() {
        Serie s = serie(false, Magnitud.O3);
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, 0.08, "medio", "real"));
        assertTrue(tocar(s, Magnitud.O3, 4, 340).stream().noneMatch(p -> p.tipo == SeleccionGrafica.Tipo.ALERTA));
        assertEquals("medio", SeleccionGrafica.alerta(s, 0).nivel);
    }

    @Test public void noSeleccionaEventosFueraDeVentanaNiReasignaNumeroDePico() {
        Serie s = serie(false, Magnitud.O3);
        s.picos.add(new Serie.Evento(s.desde - 1, s.desde - 1, 0.1, "alto", "real"));
        s.picos.add(new Serie.Evento(s.hasta, s.hasta, 0.095, "alto", "real"));
        s.alertas.add(new Serie.Evento(s.hasta, s.hasta + 100, 0.1, "alto", "real"));
        assertNull(SeleccionGrafica.pico(s, 0));
        assertEquals("P2", SeleccionGrafica.pico(s, 1).id());
        assertNull(SeleccionGrafica.alerta(s, 0));
    }

    @Test public void seleccionNoModificaMediasAproximacionesNiEventos() {
        Serie s = serie(false, Magnitud.O3);
        Double[] antes = s.valores.clone();
        Double[] aproximaciones = s.aprox.clone();
        tocar(s, Magnitud.O3, 15, 340);
        assertArrayEquals(antes, s.valores);
        assertArrayEquals(aproximaciones, s.aprox);
        assertTrue(s.picos.isEmpty());
        assertTrue(s.alertas.isEmpty());
    }
}
