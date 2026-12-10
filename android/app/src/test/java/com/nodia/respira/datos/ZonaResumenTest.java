package com.nodia.respira.datos;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;

import org.junit.Test;

// El resumen de «Mis parques» agrupa el origen cuando las tres magnitudes coinciden
public class ZonaResumenTest {
    @Test
    public void tresSimuladasSeResumenEnUnaPalabra() {
        Zona z = new Zona("p1", "parque", "Parc", new ArrayList<>(), 5, 10, 0.03, 18.0, 45.0).conSimulado(true);
        assertEquals("Estado general: Bueno · datos simulados", z.resumen());
    }
}
