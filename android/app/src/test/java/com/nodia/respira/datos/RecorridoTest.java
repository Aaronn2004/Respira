package com.nodia.respira.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
