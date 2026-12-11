package com.nodia.respira.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// La ruta de hoy solo añade un punto cuando el móvil se ha movido al menos 5 m
public class RecorridoTest {
    @Test
    public void anotaSoloSiSeHaMovido() {
        Recorrido r = new Recorrido("RSP-4F7K", "10:42");
        assertTrue(r.anotar(39.0000, -0.1600));
        assertFalse(r.anotar(39.00002, -0.1600));            // ~2 m: mismo sitio
        assertTrue(r.anotar(39.0001, -0.1600));              // ~11 m
        assertFalse(r.anotar(Double.NaN, -0.16));
        assertEquals(2, r.ruta.size());
    }

    @Test
    public void dejaDeCrecerEnElTope() {
        Recorrido r = new Recorrido("RSP-4F7K", "10:42");
        for (int i = 0; i < Recorrido.MAX_PUNTOS + 10; i++) r.anotar(39 + i * 0.0001, -0.16);
        assertEquals(Recorrido.MAX_PUNTOS, r.ruta.size());
    }

    // Cada punto lleva la última lectura de cada magnitud; una lectura nueva colorea el último punto
    @Test
    public void lasLecturasViajanConLaRuta() {
        Recorrido r = new Recorrido("RSP-4F7K", "10:42");
        r.medir("ruido", 50);                               // antes de tener posición
        assertTrue(r.anotar(39.0000, -0.1600));
        assertEquals(50.0, Recorrido.valor(r.ruta.get(0), "ruido"), 1e-9);
        assertNull(Recorrido.valor(r.ruta.get(0), "o3"));
        r.medir("o3", 0.07);                                // llega sin moverse: al último punto
        assertEquals(0.07, Recorrido.valor(r.ruta.get(0), "o3"), 1e-9);
        assertTrue(r.anotar(39.0001, -0.1600));
        r.medir("ruido", 70);
        assertEquals(50.0, Recorrido.valor(r.ruta.get(0), "ruido"), 1e-9);
        assertEquals(70.0, Recorrido.valor(r.ruta.get(1), "ruido"), 1e-9);
        assertEquals(0.07, Recorrido.valor(r.ruta.get(1), "o3"), 1e-9);   // se arrastra
        r.medir("no2", 30);                                 // gas sin sensor: se ignora
        assertNull(Recorrido.valor(new double[]{39, -0.16}, "ruido"));      // rutas antiguas sin valores
    }
}
