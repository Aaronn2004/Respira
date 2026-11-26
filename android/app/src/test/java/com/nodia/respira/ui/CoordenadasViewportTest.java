package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CoordenadasViewportTest {
    private Serie serie(boolean semana, Magnitud m) {
        int n = semana ? 56 : 48;
        long paso = semana ? 10800000 : 1800000;
        long inicio = Instant.parse("2026-10-24T22:35:00Z").toEpochMilli();
        Double[] valores = new Double[n];
        Arrays.fill(valores, m.limiteMedio * 0.8);
        return new Serie(valores, null, inicio, inicio + n * paso, paso);
    }

    private VentanaGrafica ventana(Serie s) {
        return VentanaGrafica.completa(s).conIntervaloVisible(s.desde + 10 * s.pasoMs, s.desde + 20 * s.pasoMs);
    }

    @Test public void dibujoYSeleccionCoincidenEnAmbosPeriodosYTresMagnitudes() {
        for (boolean semana : new boolean[]{false, true}) for (Magnitud m : Magnitud.values()) {
            Serie s = serie(semana, m);
            VentanaGrafica v = ventana(s);
            double[] limites = GraficaHistorica.limites(s, m);
            for (double ancho : new double[]{220, 340, 700}) for (int i = 10; i < 20; i++) {
                double x = v.x(s.instanteDelTramo(i), 0, ancho);
                double y = (limites[1] - s.valores[i]) / (limites[1] - limites[0]) * 200;
                SeleccionGrafica seleccion = SeleccionGrafica.candidatos(s, m, v, x, y, ancho, 200, 10).get(0);
                assertEquals(i, seleccion.indice);
                assertEquals(s.valores[i], seleccion.valor);
            }
        }
    }

    @Test public void picosLimiteConservanP2P3YNoSeOfreceP1Exterior() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        for (long t : new long[]{v.visibleDesde() - 1, v.visibleDesde(), v.visibleHasta()})
            s.picos.add(new Serie.Evento(t, t, 0.12, "alto", "real"));
        List<GraficaHistorica.Pico> picos = GraficaHistorica.picos(s, v);
        assertEquals(2, picos.size());
        assertEquals("P2", picos.get(0).etiqueta);
        assertEquals(0, picos.get(0).posicion, 0);
        assertEquals("P3", picos.get(1).etiqueta);
        assertEquals(1, picos.get(1).posicion, 0);
        double[] limites = GraficaHistorica.limites(s, Magnitud.O3);
        double y = (limites[1] - 0.12) / (limites[1] - limites[0]) * 200;
        List<SeleccionGrafica> candidatos = SeleccionGrafica.candidatos(s, Magnitud.O3, v, 0, y, 340, 200, 16);
        assertTrue(candidatos.stream().anyMatch(p -> p.id().equals("P2")));
        assertFalse(candidatos.stream().anyMatch(p -> p.id().equals("P1")));
        assertEquals(3, GraficaHistorica.picos(s, v.restaurar()).size());
    }

    @Test public void alertaParcialConservaA2YDatosOriginalesSinCrearHorasEnElRecorte() {
        Serie s = serie(true, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        s.alertas.add(new Serie.Evento(s.desde, s.desde + s.pasoMs, 0.10, "alto", "real"));
        Serie.Evento a = new Serie.Evento(v.visibleDesde() - s.pasoMs, v.instante(0.5), 0.093, "alto", "mixto");
        s.alertas.add(a);
        GraficaHistorica.Alto alto = GraficaHistorica.altos(s, v, 340, 40).get(0);
        assertSame(a, alto.evento);
        assertEquals(0, alto.inicio, 0);
        assertEquals(0.5, alto.fin, 0);
        List<ReferenciasGrafica.Referencia> refs = ReferenciasGrafica.eventos(s, v, 340, 48);
        assertEquals(1, refs.size());
        assertEquals("A2 fin", refs.get(0).id);
        assertEquals(a.hasta, refs.get(0).instantes[0]);
        SeleccionGrafica elegida = SeleccionGrafica.candidatos(s, Magnitud.O3, v, 40, 0, 340, 200, 10).stream()
                .filter(p -> p.tipo == SeleccionGrafica.Tipo.ALERTA).findFirst().get();
        assertEquals("A2", elegida.id());
        assertEquals(a.desde, elegida.desde);
        assertEquals(a.valor, elegida.valor, 0);
    }

    @Test public void alertasCubriendoLaVentanaYDiferentesBordesSeRecortan() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, 0.1, "alto", "real"));
        s.alertas.add(new Serie.Evento(v.instante(0.75), s.hasta, 0.1, "alto", "simulado"));
        s.alertas.add(new Serie.Evento(s.desde, v.visibleDesde(), 0.1, "alto", "real"));
        List<GraficaHistorica.Alto> altos = GraficaHistorica.altos(s, v, 340, 40);
        assertEquals(2, altos.size());
        assertEquals(0, altos.get(0).inicio, 0);
        assertEquals(1, altos.get(0).fin, 0);
        assertEquals(0.75, altos.get(1).inicio, 0);
        assertEquals(1, altos.get(1).fin, 0);
        assertTrue(ReferenciasGrafica.eventos(s, v, 340, 48).stream().allMatch(r -> r.id.equals("A2 inicio")));
    }

    @Test public void referenciasRotulosYSeleccionUsanElMismoInstante() {
        Serie s = serie(true, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        long t = v.instante(0.37);
        s.picos.add(new Serie.Evento(t, t, 0.12, "alto", "simulado"));
        double[] limites = GraficaHistorica.limites(s, Magnitud.O3);
        ReferenciasGrafica.Referencia ref = ReferenciasGrafica.eventos(s, v, 340, 48).get(0);
        ReferenciasGrafica.RotuloPico rotulo = ReferenciasGrafica.rotulosPicos(s, v, 340, 200,
                limites[0], limites[1], 24, 16, 7).get(0);
        assertEquals(v.x(t, 0, 340), ref.posiciones[0] * 340, 1e-9);
        assertEquals(v.x(t, 0, 340), rotulo.x, 1e-9);
        assertEquals("P1", SeleccionGrafica.candidatos(s, Magnitud.O3, v, rotulo.x, rotulo.y, 340, 200, 10).get(0).id());
    }

    @Test public void huecosYInterpolacionesMantienenIndiceValorYIntervalo() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        s.valores[13] = null;
        s.valores[14] = null;
        s.aprox[14] = 0.05;
        for (int i : new int[]{13, 14}) {
            double x = v.x(s.instanteDelTramo(i), 0, 340);
            SeleccionGrafica p = SeleccionGrafica.candidatos(s, Magnitud.O3, v, x, 0, 340, 200, 1)
                    .stream().filter(a -> a.indice == i).findFirst().get();
            assertEquals(s.desde + i * s.pasoMs, p.desde);
            assertEquals(i == 13 ? SeleccionGrafica.Tipo.AUSENTE : SeleccionGrafica.Tipo.APROXIMACION, p.tipo);
            assertEquals(i == 13 ? null : Double.valueOf(0.05), p.valor);
        }
    }

    @Test public void puntosExterioresNoSonCandidatosAunqueQuedenDentroDelRadio() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = VentanaGrafica.completa(s).conIntervaloVisible(s.instanteDelTramo(10) + 1, s.instanteDelTramo(20));
        double[] limites = GraficaHistorica.limites(s, Magnitud.O3);
        double y = (limites[1] - s.valores[11]) / (limites[1] - limites[0]) * 200;
        List<SeleccionGrafica> lista = SeleccionGrafica.candidatos(s, Magnitud.O3, v, 1, y, 340, 200, 16);
        // El intervalo 10 sigue siendo consultable bajo el dedo, pero no como punto cercano fuera del recorte.
        assertEquals(10, lista.get(lista.size() - 1).indice);
        assertEquals(1, lista.stream().filter(p -> p.indice == 10).count());
        assertTrue(lista.stream().noneMatch(p -> p.indice < 10 || p.indice > 20));
    }

    @Test public void bordeDerechoConsultaElIntervaloVisibleYNoElSiguiente() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = ventana(s);
        List<SeleccionGrafica> lista = SeleccionGrafica.candidatos(s, Magnitud.O3, v, 340, 0, 340, 200, 1);
        assertEquals(1, lista.size());
        assertEquals(19, lista.get(0).indice);
        assertEquals(v.visibleHasta(), lista.get(0).hasta);
    }

    @Test public void escalaVerticalYResumenNoCambianAlFiltrarEventos() {
        Serie s = serie(false, Magnitud.O3);
        s.picos.add(new Serie.Evento(s.desde, s.desde, 0.5, "alto", "real"));
        s.minimo = 0.02; s.media = 0.06; s.maximo = 0.5; s.conResumen = true;
        double[] antes = GraficaHistorica.limites(s, Magnitud.O3);
        assertTrue(GraficaHistorica.picos(s, ventana(s)).isEmpty());
        assertArrayEquals(antes, GraficaHistorica.limites(s, Magnitud.O3), 0);
        assertEquals(0.5, s.maximo, 0);
        assertEquals(0.06, s.media, 0);
        assertTrue(s.conResumen);
    }

    @Test public void marcasSoloReproyectanLasOriginalesSinEjeAdaptativoNuevo() {
        for (boolean semana : new boolean[]{false, true}) {
            Serie s = serie(semana, Magnitud.O3);
            List<GraficaHistorica.Marca> originales = GraficaHistorica.marcas(s, 340, 60);
            VentanaGrafica v = VentanaGrafica.completa(s).zoom(2, 0.5);
            List<GraficaHistorica.Marca> visibles = GraficaHistorica.marcas(s, v, 340, 60);
            assertEquals(originales.stream().filter(m -> v.contiene(m.instante)).count(), visibles.size());
            for (GraficaHistorica.Marca m : visibles) {
                GraficaHistorica.Marca original = originales.stream().filter(o -> o.instante == m.instante).findFirst().get();
                assertEquals(original.hora, m.hora);
                assertEquals(original.fecha, m.fecha);
                assertEquals(v.posicion(m.instante), m.posicion, 0);
            }
        }
    }

    @Test public void ventanaCompletaConservaCoordenadasYReferenciasDeFase1() {
        Serie s = serie(false, Magnitud.O3);
        s.picos.add(new Serie.Evento(s.instanteDelTramo(10), s.instanteDelTramo(10), 0.12, "alto", "real"));
        VentanaGrafica v = VentanaGrafica.completa(s);
        List<ReferenciasGrafica.Referencia> antes = ReferenciasGrafica.eventos(s, 340, 48);
        List<ReferenciasGrafica.Referencia> ahora = ReferenciasGrafica.eventos(s, v, 340, 48);
        assertEquals(antes.size(), ahora.size());
        assertArrayEquals(antes.get(0).posiciones, ahora.get(0).posiciones, 0);
        assertArrayEquals(antes.get(0).lineas, ahora.get(0).lineas);
    }
}
