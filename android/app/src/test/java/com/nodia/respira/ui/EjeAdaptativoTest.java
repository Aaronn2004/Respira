package com.nodia.respira.ui;

import com.nodia.respira.datos.Serie;
import java.time.Instant;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EjeAdaptativoTest {
    @Test public void duracionesAnchosYFechasMantienenReferenciasLegibles() {
        for (String fecha : new String[]{"2026-03-29T00:00:00Z", "2026-10-25T00:00:00Z", "2026-12-31T22:35:00Z"}) {
            long inicio = Instant.parse(fecha).toEpochMilli();
            Serie s = new Serie(new Double[56], null, inicio, inicio + 604800000L, 10800000L);
            for (int horas : new int[]{3, 6, 12, 24, 72, 168}) for (int ancho : new int[]{220, 340, 700}) {
                VentanaGrafica v = new VentanaGrafica(s.desde, s.hasta, 1).conIntervaloVisible(inicio, inicio + horas * 3600000L);
                List<GraficaHistorica.Marca> marcas = GraficaHistorica.marcas(s, v, ancho, 60);
                assertTrue(marcas.size() >= 2);
                double derecha = -1000;
                for (GraficaHistorica.Marca m : marcas) {
                    assertTrue(v.contiene(m.instante));
                    assertEquals(v.posicion(m.instante), m.posicion, 0);
                    double x = Math.max(0, Math.min(ancho - 60, m.posicion * ancho - 30));
                    assertTrue(x >= derecha);
                    derecha = x + 60;
                }
            }
        }
    }

    @Test public void alertaQueAtraviesaLaVentanaNoInventaUnExtremo() {
        Serie s = new Serie(new Double[48], null, 100000, 86500000, 1800000);
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, 0.093, "alto", "real"));
        VentanaGrafica v = VentanaGrafica.interactiva(s).zoom(4, 0.5);
        ReferenciasGrafica.Referencia r = ReferenciasGrafica.eventos(s, v, 340, 48).get(0);
        assertEquals("A1", r.id);
        assertEquals(0, r.instantes.length);
        assertTrue(r.lineas[0].contains("continúa"));
        assertEquals(ReferenciasGrafica.hora(s.desde), r.lineas[1]);
        assertEquals(ReferenciasGrafica.hora(s.hasta), r.lineas[2]);
        assertEquals(0.093, s.alertas.get(0).valor, 0);
    }
}
