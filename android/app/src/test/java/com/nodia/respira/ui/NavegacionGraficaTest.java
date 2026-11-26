package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class NavegacionGraficaTest {
    private Serie serie(boolean semana, Magnitud m) {
        long desde = Instant.parse("2026-10-24T23:35:00Z").toEpochMilli();
        int n = semana ? 56 : 48;
        long paso = semana ? 10800000L : 1800000L;
        Double[] valores = new Double[n];
        Arrays.fill(valores, m.limiteMedio * 0.8);
        return new Serie(valores, null, desde, desde + n * paso, paso);
    }

    @Test public void limitesProcedenDeLaResolucionYNoDelNombreDelPeriodo() {
        for (boolean semana : new boolean[]{false, true}) {
            Serie s = serie(semana, Magnitud.O3);
            VentanaGrafica v = VentanaGrafica.interactiva(s);
            assertTrue(v.esCompleta());
            assertEquals(1, v.aumento(), 0);
            assertEquals((semana ? 18 : 3) * 3600000L, v.zoom(1000, 0.5).duracionVisible());
            assertEquals(s.valores.length / 6.0, v.zoom(1000, 0.5).aumento(), 1e-10);
        }
        Serie otra = new Serie(new Double[20], null, 100, 20100, 1000);
        assertEquals(6000, VentanaGrafica.interactiva(otra).duracionMinima());
        Serie corta = new Serie(new Double[3], null, 100, 2600, 1000);
        assertTrue(VentanaGrafica.interactiva(corta).zoom(10, 0.5).esCompleta());
        assertNull(VentanaGrafica.interactiva(new Serie(new Double[]{null}, null)));
    }

    @Test public void ampliarYReducirConservanFocoInclusoCuandoSeMueve() {
        Serie s = serie(false, Magnitud.O3);
        VentanaGrafica v = VentanaGrafica.interactiva(s).zoom(2, 0.5);
        long instante = v.instante(0.4);
        VentanaGrafica ampliada = v.zoom(2, 0.4, 0.6);
        assertTrue(Math.abs(instante - ampliada.instante(0.6)) <= 1);
        VentanaGrafica reducida = ampliada.zoom(0.5, 0.6, 0.4);
        assertTrue(Math.abs(v.visibleDesde() - reducida.visibleDesde()) <= 1);
        assertEquals(v.duracionVisible(), reducida.duracionVisible());
    }

    @Test public void panSigueAlDedoEnAmbosSentidosYRespetaBordes() {
        VentanaGrafica v = VentanaGrafica.interactiva(serie(false, Magnitud.O3)).zoom(4, 0.5);
        assertEquals(v.visibleDesde() - v.duracionVisible() / 4, v.desplazarPixeles(80, 320).visibleDesde());
        assertEquals(v.visibleDesde() + v.duracionVisible() / 4, v.desplazarPixeles(-80, 320).visibleDesde());
        assertEquals(v.desde(), v.desplazarPixeles(100000, 320).visibleDesde());
        assertEquals(v.hasta(), v.desplazarPixeles(-100000, 320).visibleHasta());
        assertEquals(v.duracionVisible(), v.desplazarPixeles(-100000, 320).duracionVisible());
        assertTrue(v.restaurar().desplazarPixeles(80, 320).esCompleta());
    }

    @Test public void restaurarRecuperaExactamenteLaRespuestaOriginal() {
        for (boolean semana : new boolean[]{false, true}) {
            Serie s = serie(semana, Magnitud.O3);
            VentanaGrafica v = VentanaGrafica.interactiva(s).zoom(20, 0.3).desplazarPixeles(-30, 320).restaurar();
            assertEquals(s.desde, v.visibleDesde());
            assertEquals(s.hasta, v.visibleHasta());
            assertTrue(v.zoom(0.1, 0.8).esCompleta());
        }
    }

    @Test public void seleccionDespuesDeZoomYPanEnTresMagnitudesYDosPeriodos() {
        for (Magnitud m : Magnitud.values()) for (boolean semana : new boolean[]{false, true}) {
            Serie s = serie(semana, m);
            VentanaGrafica v = VentanaGrafica.interactiva(s).zoom(4, 0.5).desplazarPixeles(-30, 320);
            int i = (int) ((v.instante(0.5) - s.desde) / s.pasoMs);
            double[] limites = GraficaHistorica.limites(s, m);
            double x = v.x(s.instanteDelTramo(i), 0, 320);
            double y = (limites[1] - s.valores[i]) / (limites[1] - limites[0]) * 200;
            SeleccionGrafica seleccion = SeleccionGrafica.candidatos(s, m, v, x, y, 320, 200, 10).get(0);
            assertEquals(i, seleccion.indice);
            assertEquals(s.valores[i], seleccion.valor);
        }
    }

    @Test public void eventosInterpolacionYHuecosNoSeModificanAlNavegar() {
        Serie s = serie(false, Magnitud.O3);
        s.valores[24] = null; s.aprox[24] = 0.048;
        s.valores[25] = null;
        long pico = s.instanteDelTramo(23);
        s.picos.add(new Serie.Evento(s.desde, s.desde, 0.13, "alto", "real"));
        s.picos.add(new Serie.Evento(pico, pico, 0.12, "alto", "simulado"));
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, 0.10, "alto", "mixto"));
        VentanaGrafica v = VentanaGrafica.interactiva(s).zoom(4, 0.5).desplazarPixeles(-10, 320);
        assertEquals("P2", GraficaHistorica.picos(s, v).get(0).etiqueta);
        for (int i : new int[]{24, 25}) {
            List<SeleccionGrafica> opciones = SeleccionGrafica.candidatos(s, Magnitud.O3, v,
                    v.x(s.instanteDelTramo(i), 0, 320), 0, 320, 200, 1);
            SeleccionGrafica dato = opciones.stream().filter(o -> o.id().equals("I" + (i + 1))).findFirst().get();
            assertEquals(i == 24 ? SeleccionGrafica.Tipo.APROXIMACION : SeleccionGrafica.Tipo.AUSENTE, dato.tipo);
            assertTrue(opciones.stream().anyMatch(o -> o.id().equals("A1") && o.desde == s.desde && o.hasta == s.hasta));
        }
        assertNull(s.valores[24]); assertNull(s.valores[25]);
        assertEquals(0.048, s.aprox[24], 0);
        assertEquals(2, s.picos.size());
    }

    @Test public void rechazaGeometriaNoFinita() {
        VentanaGrafica v = VentanaGrafica.interactiva(serie(false, Magnitud.O3));
        assertThrows(IllegalArgumentException.class, () -> v.desplazarPixeles(Double.NaN, 320));
        assertThrows(IllegalArgumentException.class, () -> v.desplazarPixeles(10, 0));
        assertThrows(IllegalArgumentException.class, () -> v.zoom(2, 0.5, Double.NaN));
    }
}
