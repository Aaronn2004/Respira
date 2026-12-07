package com.nodia.respira.ui;

import com.nodia.respira.datos.Serie;
import java.time.Instant;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class VentanaGraficaTest {
    private static final long INICIO = Instant.parse("2026-11-21T23:35:00Z").toEpochMilli();
    private static final long HORA = 3600000L;

    @Test public void inicialCoincideExactamenteConLaSerie24hY7d() {
        for (int dias : new int[]{1, 7}) {
            int n = dias == 1 ? 48 : 56;
            long paso = dias * 24 * HORA / n;
            Double[] valores = new Double[n];
            Arrays.fill(valores, 0.05);
            Serie s = new Serie(valores, null, INICIO, INICIO + n * paso, paso);
            VentanaGrafica v = VentanaGrafica.completa(s);
            assertTrue(v.esCompleta());
            assertEquals(s.desde, v.visibleDesde());
            assertEquals(s.hasta, v.visibleHasta());
            assertEquals(paso, v.duracionMinima());
            for (int i = 0; i < n; i++) assertEquals(s.posicionTemporal(s.instanteDelTramo(i)),
                    v.posicion(s.instanteDelTramo(i)), 0);
        }
    }

    @Test public void tiempoPixelYConversiónInversaConMargenesYDistintosAnchos() {
        for (int dias : new int[]{1, 7}) {
            VentanaGrafica v = new VentanaGrafica(INICIO, INICIO + dias * 24 * HORA, HORA / 2).zoom(4, 0.5);
            for (double ancho : new double[]{220, 320.5, 1080}) {
                for (long t = v.visibleDesde(); t <= v.visibleHasta(); t += 123457) {
                    assertEquals(t, v.instanteEnX(v.x(t, 40, ancho), 40, ancho));
                }
                assertEquals(40, v.x(v.visibleDesde(), 40, ancho), 0);
                assertEquals(40 + ancho, v.x(v.visibleHasta(), 40, ancho), 0);
            }
        }
    }

    @Test public void posicionesFueraDeVentanaNoSeAplastenContraLosBordes() {
        VentanaGrafica v = new VentanaGrafica(0, 10000, 100).conIntervaloVisible(4000, 6000);
        assertEquals(-0.5, v.posicion(3000), 0);
        assertEquals(1.5, v.posicion(7000), 0);
        assertEquals(3000, v.instante(-0.5));
        assertEquals(7000, v.instante(1.5));
    }

    @Test public void zoomConservaAnclaInteriorConPrecisionDeUnMilisegundo() {
        VentanaGrafica v = new VentanaGrafica(INICIO, INICIO + 7 * 24 * HORA, HORA);
        for (double ancla : new double[]{0, 0.13, 0.5, 0.87, 1}) {
            for (double factor : new double[]{1, 2, 3.7, 20}) {
                VentanaGrafica ampliada = v.zoom(factor, ancla);
                assertTrue(Math.abs(v.instante(ancla) - ampliada.instante(ancla)) <= 1);
            }
        }
    }

    @Test public void zoomLimitaDuracionMinimaYVistaCompleta() {
        VentanaGrafica v = new VentanaGrafica(INICIO, INICIO + 24 * HORA, HORA / 2);
        VentanaGrafica minima = v.zoom(Double.MAX_VALUE, 0.5);
        assertEquals(HORA / 2, minima.duracionVisible());
        assertEquals(HORA / 2, minima.zoom(2, 0.5).duracionVisible());
        assertTrue(minima.zoom(Double.MIN_VALUE, 0.2).esCompleta());
        assertTrue(v.zoom(0.5, 0.5).esCompleta());
    }

    @Test public void desplazamientoSaturaSinSalirNiCambiarDuracion() {
        VentanaGrafica v = new VentanaGrafica(INICIO, INICIO + 24 * HORA, HORA).zoom(4, 0.5);
        VentanaGrafica izquierda = v.desplazar(Long.MIN_VALUE);
        VentanaGrafica derecha = v.desplazar(Long.MAX_VALUE);
        assertEquals(INICIO, izquierda.visibleDesde());
        assertEquals(INICIO + 24 * HORA, derecha.visibleHasta());
        assertEquals(v.duracionVisible(), izquierda.duracionVisible());
        assertEquals(v.duracionVisible(), derecha.duracionVisible());
        assertEquals(v.visibleDesde() + HORA, v.desplazar(HORA).visibleDesde());
    }

    @Test public void alReducirCercaDeBordeSePriorizaDominioSinPerderDuracion() {
        VentanaGrafica v = new VentanaGrafica(0, 10000, 100).conIntervaloVisible(0, 1000);
        VentanaGrafica nueva = v.zoom(0.5, 0.9);
        assertEquals(0, nueva.visibleDesde());
        assertEquals(2000, nueva.visibleHasta());
    }

    @Test public void intervaloExplicitoRespetaLimitesYMinimo() {
        VentanaGrafica v = new VentanaGrafica(1000, 11000, 1000);
        assertEquals(1000, v.conIntervaloVisible(-1000, 2000).visibleDesde());
        assertEquals(4000, v.conIntervaloVisible(-1000, 2000).visibleHasta());
        assertEquals(1000, v.conIntervaloVisible(4000, 4001).duracionVisible());
        assertTrue(v.conIntervaloVisible(-20000, 20000).esCompleta());
        assertEquals(11000, v.conIntervaloVisible(20000, 23000).visibleHasta());
    }

    @Test public void restaurarNoModificaLaVentanaAnteriorNiElModelo() {
        Serie s = new Serie(new Double[]{0.04, null}, null, INICIO, INICIO + HORA, HORA / 2);
        VentanaGrafica completa = VentanaGrafica.completa(s);
        VentanaGrafica parcial = completa.zoom(2, 0.25).desplazar(HORA);
        VentanaGrafica restaurada = parcial.restaurar();
        assertTrue(completa.esCompleta());
        assertFalse(parcial.esCompleta());
        assertTrue(restaurada.esCompleta());
        assertEquals(INICIO, s.desde);
        assertEquals(INICIO + HORA, s.hasta);
        assertArrayEquals(new Double[]{0.04, null}, s.valores);
    }

    @Test public void fechasYHorarioDeVeranoNoCambianLaDistanciaTemporal() {
        for (String iso : new String[]{"2026-03-29T00:30:00Z", "2026-10-25T00:30:00Z", "2026-12-31T23:30:00Z"}) {
            long inicio = Instant.parse(iso).toEpochMilli();
            VentanaGrafica v = new VentanaGrafica(inicio, inicio + 2 * HORA, 1000);
            assertEquals(0.5, v.posicion(inicio + HORA), 0);
            assertEquals(inicio + HORA, v.instante(0.5));
            assertEquals(inicio + HORA, v.zoom(2, 0.5).instante(0.5));
        }
    }

    @Test public void distinguePuntosLimiteDeIntervalosSinInterseccion() {
        VentanaGrafica v = new VentanaGrafica(0, 10000, 100).conIntervaloVisible(2000, 4000);
        assertTrue(v.contiene(2000));
        assertTrue(v.contiene(4000));
        assertFalse(v.contiene(1999));
        assertFalse(v.contiene(4001));
        assertFalse(v.intersecta(1000, 2000));
        assertFalse(v.intersecta(4000, 5000));
        assertTrue(v.intersecta(1000, 3000));
        assertTrue(v.intersecta(3000, 5000));
    }

    @Test public void sinMetadatosNoCreaUnaVentanaInventada() {
        assertNull(VentanaGrafica.completa(null));
        assertNull(VentanaGrafica.completa(new Serie(new Double[]{null, null}, null)));
    }

    @Test public void rechazaOperacionesInvalidas() {
        VentanaGrafica v = new VentanaGrafica(0, 10000, 100);
        assertThrows(IllegalArgumentException.class, () -> new VentanaGrafica(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new VentanaGrafica(0, 10, 11));
        assertThrows(IllegalArgumentException.class, () -> v.zoom(0, 0.5));
        assertThrows(IllegalArgumentException.class, () -> v.zoom(Double.NaN, 0.5));
        assertThrows(IllegalArgumentException.class, () -> v.zoom(2, 1.1));
        assertThrows(IllegalArgumentException.class, () -> v.conIntervaloVisible(100, 100));
        assertThrows(IllegalArgumentException.class, () -> v.instanteEnX(1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> v.instante(Double.NaN));
    }
}
