package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Textos de presentación: conserva la semántica y procedencia del dato seleccionado. */
public final class DetalleGrafica {
    private static final DateTimeFormatter FECHA = DateTimeFormatter
            .ofPattern("dd/MM/yyyy HH:mm:ss XXX", new Locale("es", "ES"))
            .withZone(GraficaHistorica.ZONA);

    private DetalleGrafica() { }

    public static String titulo(SeleccionGrafica s) {
        switch (s.tipo) {
            case PICO: return "Pico " + s.id();
            case ALERTA: return "Alerta " + s.id();
            case APROXIMACION: return "Aproximación del intervalo";
            case AUSENTE: return "Sin mediciones disponibles";
            default: return "Media del intervalo";
        }
    }

    public static String opcion(SeleccionGrafica s, Magnitud m) {
        return titulo(s) + " · " + FECHA.format(Instant.ofEpochMilli(s.desde))
                + (s.valor == null ? "" : " · " + m.formatear(s.valor) + " " + m.unidad);
    }

    public static String texto(SeleccionGrafica s, Magnitud m) {
        String fechas = s.tipo == SeleccionGrafica.Tipo.PICO
                ? "Instante: " + fecha(s.desde)
                : "Inicio: " + fecha(s.desde) + "\nFin: " + fecha(s.hasta);
        return fechas + "\n" + contenido(s, m);
    }

    static String contenido(SeleccionGrafica s, Magnitud m) {
        if (s.tipo == SeleccionGrafica.Tipo.AUSENTE) return "Sin mediciones disponibles";
        String concepto = s.tipo == SeleccionGrafica.Tipo.ALERTA ? "Máximo de las medias"
                : s.tipo == SeleccionGrafica.Tipo.MEDIA ? "Valor medio"
                : s.tipo == SeleccionGrafica.Tipo.APROXIMACION ? "Valor aproximado" : "Lectura del pico";
        String valor = s.valor == null ? "No disponible" : m.formatear(s.valor) + " " + m.unidad;
        String origen = s.tipo == SeleccionGrafica.Tipo.APROXIMACION
                ? "Aproximado por interpolación; no es una medición" : origen(s.origen);
        return concepto + ": " + valor + "\nNivel: " + nivel(s.nivel)
                + "\nOrigen: " + origen;
    }

    private static String fecha(long instante) { return FECHA.format(Instant.ofEpochMilli(instante)); }

    private static String nivel(String nivel) {
        if ("bajo".equalsIgnoreCase(nivel)) return "Bajo";
        if ("medio".equalsIgnoreCase(nivel)) return "Medio";
        if ("alto".equalsIgnoreCase(nivel)) return "Alto";
        return "No disponible";
    }

    private static String origen(String origen) {
        if ("real".equals(origen)) return "Real";
        if ("simulado".equals(origen)) return "Simulado";
        if ("mixto".equals(origen)) return "Mixto (real y simulado)";
        return "No disponible";
    }
}
