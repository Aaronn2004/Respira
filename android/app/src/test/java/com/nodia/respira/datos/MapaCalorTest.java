package com.nodia.respira.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Arrays;

// Misma escala que posEscala() y colorCelda() de web/js/mapa-google.js
public class MapaCalorTest {
    @Test public void refrescoSoloSustituyeElLoteCuandoCambiaElContenido() {
        MapaCalor.Celda a = new MapaCalor.Celda(39, 0, null, 18.0, null, 1);
        MapaCalor.Celda copia = new MapaCalor.Celda(39, 0, null, 18.0, null, 1);
        MapaCalor.Celda otra = new MapaCalor.Celda(39, 0, null, 18.1, null, 1);
        MapaCalor mapa = new MapaCalor(24, true, Arrays.asList(a));
        org.junit.Assert.assertTrue(mapa.mismosDatos(new MapaCalor(24, true, Arrays.asList(copia))));
        org.junit.Assert.assertFalse(mapa.mismosDatos(new MapaCalor(24, false, Arrays.asList(copia))));
        org.junit.Assert.assertFalse(mapa.mismosDatos(new MapaCalor(24, true, Arrays.asList(otra))));
        org.junit.Assert.assertFalse(mapa.mismosDatos(MapaCalor.VACIO));
    }

    private static final int VERDE = 0x2E9D5B, AMBAR = 0xD99A1E, ROJO = 0xCF4436;

    @Test
    public void escalaIgualQueLaWeb() {
        assertEquals(0.0, MapaCalor.posicion(Magnitud.O3, 0.030), 1e-9);    // mitad del límite medio
        assertEquals(0.7, MapaCalor.posicion(Magnitud.O3, 0.060), 1e-9);    // empieza Medio
        assertEquals(1.0, MapaCalor.posicion(Magnitud.RUIDO, 60.0), 1e-9);  // centro de Medio
        assertEquals(1.6, MapaCalor.posicion(Magnitud.TEMP, 32.0), 1e-9);   // empieza Alto
        assertEquals(2.0, MapaCalor.posicion(Magnitud.TEMP, 99.0), 1e-9);   // tope
        assertNull(MapaCalor.posicion(Magnitud.O3, null));
    }

    @Test
    public void generalEsLaMediaDeLasQueHay() {
        MapaCalor.Celda c = new MapaCalor.Celda(39, -0.16, 0.060, null, 60.0, 4);
        assertEquals(0.85, MapaCalor.posicion(c, null), 1e-9);
        assertNull(MapaCalor.posicion(new MapaCalor.Celda(39, -0.16, null, null, null, 0), null));
    }

    @Test
    public void colorMezclaLosNiveles() {
        assertEquals(0xFF000000 | VERDE, MapaCalor.color(0, VERDE, AMBAR, ROJO));
        assertEquals(0xFF000000 | AMBAR, MapaCalor.color(1, VERDE, AMBAR, ROJO));
        assertEquals(0xFF000000 | ROJO, MapaCalor.color(2, VERDE, AMBAR, ROJO));
    }

    @Test
    public void celdaCercanaSoloDentroDeSuCirculo() {
        MapaCalor.Celda a = new MapaCalor.Celda(39.0000, -0.1600, 0.05, null, null, 3);
        MapaCalor mapa = new MapaCalor(24, true, Arrays.asList(a));
        assertSame(a, mapa.cercana(39.0001, -0.1600, Magnitud.O3));       // ~11 m
        assertNull(mapa.cercana(39.0010, -0.1600, Magnitud.O3));          // ~111 m
        assertNull(mapa.cercana(39.0001, -0.1600, Magnitud.TEMP));        // sin dato de temperatura
    }
}
