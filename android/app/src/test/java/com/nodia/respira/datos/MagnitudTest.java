package com.nodia.respira.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

// Gases simulados (GAS-01..05): mismos cortes y formato que la web y el servidor
public class MagnitudTest {
    @Test
    public void losGasesSonSimuladosYNoSonDelNodo() {
        for (Magnitud g : new Magnitud[]{Magnitud.NO2, Magnitud.SO2, Magnitud.CO}) {
            assertTrue(g.simulada);
            assertFalse(Arrays.asList(Magnitud.delNodo()).contains(g));
        }
        assertEquals(Arrays.asList(Magnitud.O3, Magnitud.TEMP, Magnitud.RUIDO), Arrays.asList(Magnitud.delNodo()));
        assertFalse(Magnitud.O3.simulada);
        assertEquals(Magnitud.NO2, Magnitud.desdeId("no2"));
    }

    @Test
    public void nivelesYFormato() {
        assertEquals(Nivel.BAJO, Magnitud.NO2.nivel(14.0));
        assertEquals(Nivel.MEDIO, Magnitud.NO2.nivel(40.0));
        assertEquals(Nivel.ALTO, Magnitud.SO2.nivel(350.0));
        assertEquals(Nivel.MEDIO, Magnitud.CO.nivel(4.5));
        assertEquals("0.24", Magnitud.CO.formatear(0.24));
        assertEquals("14", Magnitud.NO2.formatear(14.4));
    }

    @Test
    public void elGeneralDelMapaDeCalorNoCuentaLosGases() {
        MapaCalor.Celda c = new MapaCalor.Celda(39, -0.16, 0.030, null, null, 500.0, 500.0, 50.0, 4);
        assertEquals(0.0, MapaCalor.posicion(c, null), 1e-9);
        assertEquals(2.0, MapaCalor.posicion(c, Magnitud.NO2), 1e-9);
    }
}
