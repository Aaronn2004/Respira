package com.nodia.respira.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class GestoGraficaTest {
    @Test public void toqueCortoToleraElTemblorSinIniciarPan() {
        GestoGrafica g = new GestoGrafica(8);
        g.iniciar(100, 100);
        assertEquals(GestoGrafica.Modo.PENDIENTE, g.mover(103, 104, true));
        assertTrue(g.esToque(103, 104));
    }

    @Test public void panEnAmbosSentidosNoConsultaAunqueSeRegreseAlInicio() {
        for (int sentido : new int[]{-1, 1}) {
            GestoGrafica g = new GestoGrafica(8);
            g.iniciar(100, 100);
            assertEquals(GestoGrafica.Modo.HORIZONTAL, g.mover(100 + sentido * 20, 102, true));
            assertFalse(g.esToque(100, 100));
            assertEquals(GestoGrafica.Modo.HORIZONTAL, g.mover(100 - sentido * 20, 120, true));
        }
    }

    @Test public void verticalCedeLaPaginaInclusoConZoomYSinCambiarDeEjeAMitad() {
        for (boolean zoom : new boolean[]{false, true}) {
            GestoGrafica g = new GestoGrafica(8);
            g.iniciar(100, 100);
            assertEquals(GestoGrafica.Modo.VERTICAL, g.mover(102, 125, zoom));
            assertEquals(GestoGrafica.Modo.VERTICAL, g.mover(180, 130, zoom));
            assertFalse(g.esToque(100, 100));
        }
    }

    @Test public void sinZoomNoSeIniciaPan() {
        GestoGrafica g = new GestoGrafica(8);
        g.iniciar(0, 0);
        assertEquals(GestoGrafica.Modo.VERTICAL, g.mover(20, 0, false));
        assertFalse(g.esToque(0, 0));
    }

    @Test public void dedosAdicionalesYRetiradaNoSeConviertenEnToqueOPan() {
        GestoGrafica g = new GestoGrafica(8);
        g.iniciar(100, 100);
        g.variosDedos();
        assertEquals(GestoGrafica.Modo.MULTIPLE, g.mover(200, 100, true));
        g.retirarDedo();
        assertEquals(GestoGrafica.Modo.TERMINANDO, g.mover(200, 100, true));
        assertFalse(g.esToque(100, 100));
        g.variosDedos();
        assertEquals(GestoGrafica.Modo.MULTIPLE, g.modo());
    }

    @Test public void cancelacionYProximoDownRestauranLaConsulta() {
        GestoGrafica g = new GestoGrafica(8);
        g.iniciar(10, 10);
        g.variosDedos();
        g.cancelar();
        assertFalse(g.esToque(10, 10));
        assertEquals(GestoGrafica.Modo.INACTIVO, g.modo());
        g.iniciar(30, 30);
        assertTrue(g.esToque(30, 30));
    }

    @Test public void upConDistanciaGrandeNoEsToqueAunqueNoSeRecibaMove() {
        GestoGrafica g = new GestoGrafica(8);
        g.iniciar(0, 0);
        assertFalse(g.esToque(40, 0));
    }
}
