package com.nodia.respira.ui.mapa;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.MapaCalor;
import com.nodia.respira.datos.Nivel;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class CampoCalorTest {
    @Test public void umbralesSinCerosInnecesariosSalvoOzono() {
        assertEquals("25", escala(Magnitud.TEMP).umbral(25));
        assertEquals("32", escala(Magnitud.TEMP).umbral(32));
        assertEquals("4", escala(Magnitud.CO).umbral(4));
        assertEquals("10", escala(Magnitud.CO).umbral(10));
        assertEquals("0.060", escala(Magnitud.O3).umbral(0.06));
        assertEquals("0.090", escala(Magnitud.O3).umbral(0.09));
    }

    @Test public void minutosRepetidosYRuidoFiltradoNoBastanParaInterpolar() {
        MapaCalor.Celda a = new MapaCalor.Celda(39, 0, null, 18.0, 40.0, 1);
        MapaCalor.Celda b = new MapaCalor.Celda(39.0002, 0, null, 20.0, 42.0, 1);
        MapaCalor uno = new MapaCalor(24, true, Arrays.asList(a, a));
        MapaCalor dos = new MapaCalor(24, true, Arrays.asList(a, b));
        assertFalse(TeselasCalorContinuo.hayPosicionesDistintas(uno, Magnitud.TEMP));
        assertFalse(TeselasCalorContinuo.hayPosicionesDistintas(dos, Magnitud.RUIDO));
        assertTrue(TeselasCalorContinuo.hayPosicionesDistintas(dos, Magnitud.TEMP));
    }

    private static EscalaCalor escala(Magnitud m) {
        return new EscalaCalor(m, 0xff2e9d5b, 0xffd99a1e, 0xffcf4436);
    }

    @Test public void cortesFisicosYColoresDeLaLeyendaEnLasSeisMagnitudes() {
        for (Magnitud m : Magnitud.values()) {
            double bajo = m.limiteMedio;
            double alto = m.limiteAlto;
            assertEquals(Nivel.BAJO, m.nivel(Math.nextDown(bajo)));
            assertEquals(Nivel.MEDIO, m.nivel(bajo));
            assertEquals(Nivel.MEDIO, m.nivel(Math.nextUp(bajo)));
            assertEquals(Nivel.MEDIO, m.nivel(Math.nextDown(alto)));
            assertEquals(Nivel.ALTO, m.nivel(alto));
            assertEquals(Nivel.ALTO, m.nivel(Math.nextUp(alto)));
            EscalaCalor escala = escala(m);
            assertEquals(0xffd99a1e, escala.color(bajo));
            assertEquals(0xffcf4436, escala.color(alto));
            assertEquals(escala.color(bajo), escala.colorLeyenda(1.0 / 3));
            assertEquals(escala.color(alto), escala.colorLeyenda(2.0 / 3));
            assertEquals(escala.color((bajo + alto) / 2), escala.colorLeyenda(0.5));
            assertEquals(escala.color(bajo), escala.color(Math.nextDown(bajo)));
            assertEquals(escala.color(alto), escala.color(Math.nextUp(alto)));
        }
    }

    @Test public void usaLosColoresDelTemaOscuro() {
        EscalaCalor escala = new EscalaCalor(Magnitud.TEMP, 0xff4cc27d, 0xfff0b53c, 0xfff06b5c);
        assertEquals(0xff4cc27d, escala.colorLeyenda(1.0 / 6));
        assertEquals(0xfff0b53c, escala.color(25));
        assertEquals(0xfff06b5c, escala.color(32));
    }

    @Test public void soloMinutosPublicosYGeneralSinCampo() {
        MapaCalor.Celda punto = new MapaCalor.Celda(0, 0, null, 0.0, 60.0, 10);
        assertNull(CampoCalor.valorPublico(punto, null, true));
        assertNull(CampoCalor.valorPublico(punto, Magnitud.O3, true));
        assertEquals(0, CampoCalor.valorPublico(punto, Magnitud.TEMP, false), 0);
        assertEquals(0, new CampoCalor(MapaCalor.VACIO, escala(Magnitud.TEMP)).pixel(0, 0));
    }

    @Test public void ruidoSoloEnMinutosSimuladosIdentificables() {
        MapaCalor.Celda sinOrigen = new MapaCalor.Celda(0, 0, null, null, 60.0, 1);
        MapaCalor.Celda sim = new MapaCalor.Celda(0, 0, null, null, 60.0, 1.0, null, null, 1);
        assertNull(CampoCalor.valorPublico(sinOrigen, Magnitud.RUIDO, true));
        assertNull(CampoCalor.valorPublico(sim, Magnitud.RUIDO, false));
        assertEquals(60, CampoCalor.valorPublico(sim, Magnitud.RUIDO, true), 0);
    }

    @Test public void mismaFronteraEntreTeselasYZoomSinCambiosDeColor() {
        for (double temp : new double[]{-5, 0, 25, 32}) {
            MapaCalor datos = new MapaCalor(24, false, Arrays.asList(
                    new MapaCalor.Celda(0, -0.00015, null, temp, null, 1),
                    new MapaCalor.Celda(0, 0.00015, null, temp, null, 999)));
            EscalaCalor escala = escala(Magnitud.TEMP);
            CampoCalor campo = new CampoCalor(datos, escala);
            for (int zoom = 13; zoom <= 20; zoom++) {
                int mundo = 1 << zoom;
                int x = mundo / 2;
                assertTrue(campo.intersecta(x - 1, x, zoom));
                assertTrue(campo.intersecta(x, x, zoom));
                double lat = CampoCalor.latitud((double) x / mundo);
                int izq = campo.pixel(lat, CampoCalor.longitud((x - 1 + 1.0) / mundo));
                int der = campo.pixel(lat, CampoCalor.longitud((double) x / mundo));
                assertEquals(izq, der);
                assertEquals(160, der >>> 24);
                assertEquals(escala.color(temp) & 0xffffff, der & 0xffffff);
            }
            assertEquals(0, campo.pixel(0.01, 0));
            assertEquals(0, new CampoCalor(datos, escala(Magnitud.O3)).pixel(0, 0));
        }
    }
}
