package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import org.junit.Test;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class UxGraficaTest {
    private Serie serie(boolean semana, Magnitud m) {
        long paso = semana ? 10800000L : 1800000L;
        Double[] valores = new Double[semana ? 56 : 48];
        Arrays.fill(valores, m.limiteMedio * .8);
        long desde = Instant.parse("2026-11-26T00:00:00Z").toEpochMilli();
        Serie s = new Serie(valores, null, desde, desde + paso * valores.length, paso);
        s.origen = new String[valores.length];
        Arrays.fill(s.origen, "real");
        return s;
    }

    private List<SeleccionGrafica> resolver(Serie s, Magnitud m, long t, double valor, double ancho) {
        VentanaGrafica v = VentanaGrafica.interactiva(s);
        double[] limites = GraficaHistorica.limites(s, m);
        return SeleccionGrafica.resolver(s, m, v, v.x(t, 0, ancho),
                (limites[1] - valor) / (limites[1] - limites[0]) * 200, ancho, 200, 16);
    }

    @Test public void puntoClaroSeleccionDirectaSinAlertasNiIntervalosVecinos() {
        for (boolean semana : new boolean[]{false, true}) for (Magnitud m : Magnitud.values())
            for (double ancho : new double[]{220, 340, 700}) {
                Serie s = serie(semana, m);
                s.alertas.add(new Serie.Evento(s.desde, s.hasta, m.limiteAlto, "alto", "real"));
                List<SeleccionGrafica> opciones = resolver(s, m, s.instanteDelTramo(20), s.valores[20], ancho);
                assertEquals(1, opciones.size());
                assertEquals("I21", opciones.get(0).id());
            }
    }

    @Test public void marcadorClaroPriorizaPicoConValorOriginalYConservaAlternativas() {
        Serie s = serie(true, Magnitud.O3);
        long t = s.instanteDelTramo(20);
        s.picos.add(new Serie.Evento(t, t, .095, "alto", "simulado"));
        List<SeleccionGrafica> lista = resolver(s, Magnitud.O3, t, .095, 340);
        assertEquals(1, lista.size());
        assertEquals("P1", lista.get(0).id());
        assertEquals(.095, lista.get(0).valor, 0);
        assertEquals(t, lista.get(0).desde);
        assertTrue(PresentacionGrafica.resumen(lista.get(0), Magnitud.O3).contains("Simulado"));
    }

    @Test public void picosCoincidentesSonAmbiguosPeroNoArrastranElFondo() {
        Serie s = serie(false, Magnitud.O3);
        long t = s.instanteDelTramo(10);
        s.picos.add(new Serie.Evento(t, t, s.valores[10], "bajo", "real"));
        s.picos.add(new Serie.Evento(t, t, s.valores[10], "bajo", "simulado"));
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, .093, "alto", "real"));
        List<SeleccionGrafica> lista = resolver(s, Magnitud.O3, t, s.valores[10], 340);
        assertEquals(2, lista.size());
        assertEquals("P1", lista.get(0).id());
        assertEquals("P2", lista.get(1).id());
    }

    @Test public void empateRealEntreMediasMantieneDialogo() {
        Serie s = serie(true, Magnitud.O3);
        List<SeleccionGrafica> lista = resolver(s, Magnitud.O3,
                (s.instanteDelTramo(10) + s.instanteDelTramo(11)) / 2, s.valores[10], 340);
        assertEquals(2, lista.size());
    }

    @Test public void toqueLejanoNoSeleccionaUnaMedia() {
        Serie s = serie(false, Magnitud.O3);
        assertTrue(SeleccionGrafica.resolver(s, Magnitud.O3, VentanaGrafica.interactiva(s),
                100, 0, 340, 200, 16).isEmpty());
        s.valores[14] = null;
        List<SeleccionGrafica> vacio = SeleccionGrafica.resolver(s, Magnitud.O3, VentanaGrafica.interactiva(s),
                100, 0, 340, 200, 16);
        assertEquals(SeleccionGrafica.Tipo.AUSENTE, vacio.get(0).tipo);
        assertNull(vacio.get(0).valor);
    }

    @Test public void formatosCompactosConservanSemanticaEnTresMagnitudes() {
        for (Magnitud m : Magnitud.values()) {
            Serie s = serie(false, m);
            SeleccionGrafica media = SeleccionGrafica.intervalo(s, m, 0);
            String texto = PresentacionGrafica.resumen(media, m);
            assertTrue(texto.contains("Valor medio"));
            assertTrue(texto.contains(m.unidad));
            assertTrue(texto.contains("Real"));
            assertFalse(texto.contains("Instante"));
            s.valores[0] = null; s.aprox[0] = m.limiteMedio;
            assertTrue(PresentacionGrafica.resumen(SeleccionGrafica.intervalo(s, m, 0), m)
                    .contains("Aproximado por interpolación; no es una medición"));
            s.aprox[0] = null;
            assertTrue(PresentacionGrafica.resumen(SeleccionGrafica.intervalo(s, m, 0), m)
                    .contains("Sin mediciones disponibles"));
        }
    }

    @Test public void alertaUsaExtremosYMaximoOriginales() {
        Serie s = serie(true, Magnitud.O3);
        s.alertas.add(new Serie.Evento(s.desde - 5000, s.hasta + 5000, .093, "alto", "mixto"));
        SeleccionGrafica a = SeleccionGrafica.alerta(s, 0);
        String texto = PresentacionGrafica.resumen(a, Magnitud.O3);
        assertTrue(texto.contains("Máximo de las medias: 0.093"));
        assertTrue(texto.contains("Mixto"));
        assertEquals(s.desde - 5000, a.desde);
        assertEquals(s.hasta + 5000, a.hasta);
    }

    @Test public void resolucionProcedeDelPasoRealSinSuposicionesDePeriodo() {
        assertEquals("Medias de 30 min", PresentacionGrafica.resolucion(1800000));
        assertEquals("Medias de 3 h", PresentacionGrafica.resolucion(10800000));
        assertEquals("Medias de 90 s", PresentacionGrafica.resolucion(90000));
        assertEquals("Medias de 1500 ms", PresentacionGrafica.resolucion(1500));
        assertEquals("Resolución no disponible", PresentacionGrafica.resolucion(0));
    }

    @Test public void avisoNoOcultaSimulacionMixtaNiAfirmaOrigenRealDesconocido() {
        Serie s = serie(true, Magnitud.O3);
        assertEquals("Datos reales.", PresentacionGrafica.avisoOrigen(s));
        s.origen[5] = "mixto";
        assertEquals("Datos reales y simulados.", PresentacionGrafica.avisoOrigen(s));
        Arrays.fill(s.origen, null);
        assertEquals("Hay datos de origen no disponible.", PresentacionGrafica.avisoOrigen(s));
        s.picos.add(new Serie.Evento(s.desde, s.desde, .095, "alto", "simulado"));
        assertTrue(PresentacionGrafica.avisoOrigen(s).startsWith("Datos simulados."));
    }

    @Test public void horasRepetidasDistinguenOffsetYCambioDeDia() {
        long a = Instant.parse("2026-10-25T00:20:39Z").toEpochMilli();
        long b = Instant.parse("2026-10-25T01:20:39Z").toEpochMilli();
        assertTrue(PresentacionGrafica.hora(a, true).endsWith("+02:00"));
        assertTrue(PresentacionGrafica.hora(b, true).endsWith("+01:00"));
        String rango = PresentacionGrafica.franja(Instant.parse("2026-11-26T22:30:00Z").toEpochMilli(),
                Instant.parse("2026-11-26T23:30:00Z").toEpochMilli());
        assertTrue(rango.contains("26 nov")); assertTrue(rango.contains("27 nov"));
    }

    @Test public void tooltipSiempreDentroDelAreaVisibleInclusoConFuenteGrande() {
        for (double w : new double[]{180, 260, 500}) for (double h : new double[]{90, 180, 400})
            for (double x : new double[]{0, 150, 320}) for (double y : new double[]{20, 100, 210}) {
                double[] caja = PresentacionGrafica.colocar(x, y, w, h, 0, 20, 320, 210, 12);
                assertTrue(caja[0] >= 0); assertTrue(caja[1] >= 20);
                assertTrue(caja[0] + caja[2] <= 320); assertTrue(caja[1] + caja[3] <= 210);
            }
    }

    @Test public void tooltipEvitaPicoYRotuloCuandoExisteEspacioLibre() {
        double[] caja = PresentacionGrafica.colocar(300, 150, 100, 80, 0, 0, 400, 250, 12,
                java.util.Collections.singletonList(new double[]{150, 30, 310, 140}));
        assertFalse(300 >= caja[0] && 300 <= caja[0] + caja[2] && 150 >= caja[1] && 150 <= caja[1] + caja[3]);
        double solape = Math.max(0, Math.min(caja[0] + caja[2], 310) - Math.max(caja[0], 150))
                * Math.max(0, Math.min(caja[1] + caja[3], 140) - Math.max(caja[1], 30));
        assertEquals(0, solape, 0);
    }

    @Test public void seleccionExteriorSeOcultaYReapareceSinCambiarIdentidad() {
        Serie s = serie(true, Magnitud.O3);
        s.picos.add(new Serie.Evento(s.desde, s.desde, .095, "alto", "real"));
        SeleccionGrafica p = SeleccionGrafica.pico(s, 0);
        VentanaGrafica v = VentanaGrafica.interactiva(s);
        assertFalse(PresentacionGrafica.visible(p, v.zoom(4, .8)));
        assertTrue(PresentacionGrafica.visible(p, v));
        assertEquals("P1", p.id());
        assertFalse(PresentacionGrafica.visible(null, v));
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, .093, "alto", "real"));
        SeleccionGrafica a = SeleccionGrafica.alerta(s, 0);
        assertTrue(PresentacionGrafica.visible(a, v.zoom(4, .8)));
        assertEquals(v.zoom(4, .8).instante(.5), PresentacionGrafica.ancla(a, s, v.zoom(4, .8)));
    }

    @Test public void botonesUsanZoomCentradoLimitesYRestauracionEnAmbosPeriodos() {
        for (boolean semana : new boolean[]{false, true}) {
            Serie s = serie(semana, Magnitud.O3);
            VentanaGrafica v = VentanaGrafica.interactiva(s);
            long centro = v.instante(.5);
            for (int i = 0; i < 20; i++) v = v.zoom(2, .5);
            assertEquals(centro, v.instante(.5));
            assertEquals(6 * s.pasoMs, v.duracionVisible());
            for (int i = 0; i < 20; i++) v = v.zoom(.5, .5);
            assertTrue(v.esCompleta());
        }
    }
}
