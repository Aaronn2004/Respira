package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetalleGraficaTest {
    private Serie serie(String inicio, Double valor) {
        long desde = Instant.parse(inicio).toEpochMilli();
        return new Serie(new Double[]{valor, valor}, null, desde, desde + 3600000, 1800000);
    }

    @Test public void mediaMuestraExtremosFechaUnidadNivelYOrigenSinInventarInstante() {
        Serie s = serie("2026-11-22T22:45:00Z", 0.06);
        s.origen = new String[]{"real", "simulado"};
        SeleccionGrafica p = SeleccionGrafica.intervalo(s, Magnitud.O3, 0);
        String texto = DetalleGrafica.texto(p, Magnitud.O3);
        assertEquals("Media del intervalo", DetalleGrafica.titulo(p));
        assertTrue(texto.contains("22/11/2026 23:45:00 +01:00"));
        assertTrue(texto.contains("23/11/2026 00:15:00 +01:00"));
        assertTrue(texto.contains("Valor medio: 0.060 ppm"));
        assertTrue(texto.contains("Nivel: Medio"));
        assertTrue(texto.contains("Origen: Real"));
        assertFalse(texto.contains("Instante:"));
        assertTrue(DetalleGrafica.texto(SeleccionGrafica.intervalo(s, Magnitud.O3, 1), Magnitud.O3).contains("Simulado"));
    }

    @Test public void usaUnidadYUmbralExistentesDeCadaMagnitud() {
        for (Magnitud m : Magnitud.values()) {
            Serie s = serie("2026-11-22T00:00:00Z", m.limiteAlto);
            String texto = DetalleGrafica.texto(SeleccionGrafica.intervalo(s, m, 0), m);
            assertTrue(texto.contains(m.formatear(m.limiteAlto) + " " + m.unidad));
            assertTrue(texto.contains("Nivel: Alto"));
        }
    }

    @Test public void picoMuestraInstanteDeLecturaYSuOrigen() {
        Serie s = serie("2026-11-22T00:00:00Z", 0.05);
        long t = s.desde + 123456;
        s.picos.add(new Serie.Evento(t, t, 0.095, "alto", "simulado"));
        SeleccionGrafica p = SeleccionGrafica.pico(s, 0);
        assertEquals("Pico P1", DetalleGrafica.titulo(p));
        String texto = DetalleGrafica.texto(p, Magnitud.O3);
        assertTrue(texto.contains("01:02:03 +01:00"));
        assertTrue(texto.contains("Lectura del pico: 0.095 ppm"));
        assertTrue(texto.contains("Origen: Simulado"));
        assertFalse(texto.contains("Valor medio"));
    }

    @Test public void alertaExplicaQueMaximoCorrespondeALasMediasYConservaOrigenMixto() {
        Serie s = serie("2026-11-22T00:00:00Z", 0.05);
        s.alertas.add(new Serie.Evento(s.desde, s.hasta, 0.093, "alto", "mixto"));
        String texto = DetalleGrafica.texto(SeleccionGrafica.alerta(s, 0), Magnitud.O3);
        assertTrue(texto.contains("Máximo de las medias: 0.093 ppm"));
        assertTrue(texto.contains("Mixto (real y simulado)"));
    }

    @Test public void aproximacionNoSePresentaComoMediaMedidaNiComoDatoReal() {
        Serie s = serie("2026-11-22T00:00:00Z", null);
        s.aprox[0] = 0.04;
        SeleccionGrafica p = SeleccionGrafica.intervalo(s, Magnitud.O3, 0);
        assertEquals("Aproximación del intervalo", DetalleGrafica.titulo(p));
        String texto = DetalleGrafica.texto(p, Magnitud.O3);
        assertTrue(texto.contains("Valor aproximado: 0.040 ppm"));
        assertTrue(texto.contains("Aproximado por interpolación; no es una medición"));
        assertFalse(texto.contains("Origen: Real"));
    }

    @Test public void ausenciaNoMuestraCeroNiUnOrigenInventado() {
        Serie s = serie("2026-11-22T00:00:00Z", null);
        SeleccionGrafica p = SeleccionGrafica.intervalo(s, Magnitud.O3, 0);
        assertEquals("Sin mediciones disponibles", DetalleGrafica.titulo(p));
        String texto = DetalleGrafica.texto(p, Magnitud.O3);
        assertFalse(texto.contains("0.000"));
        assertFalse(texto.contains("Origen:"));
        s.valores[0] = 0.05;
        assertTrue(DetalleGrafica.texto(SeleccionGrafica.intervalo(s, Magnitud.O3, 0), Magnitud.O3)
                .contains("Origen: No disponible"));
    }

    @Test public void cambioDeHorarioDistingueLasDosHorasCivilesIguales() {
        Serie s = serie("2026-10-25T00:45:00Z", 0.05);
        String texto = DetalleGrafica.texto(SeleccionGrafica.intervalo(s, Magnitud.O3, 0), Magnitud.O3);
        assertTrue(texto.contains("25/10/2026 02:45:00 +02:00"));
        assertTrue(texto.contains("25/10/2026 02:15:00 +01:00"));
    }
}
