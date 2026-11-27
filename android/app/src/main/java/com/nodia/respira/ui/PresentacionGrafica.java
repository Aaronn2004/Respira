package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Presentación pura: nunca redondea ni modifica los instantes del modelo. */
public final class PresentacionGrafica {
    private static final Locale ES = new Locale("es", "ES");
    private PresentacionGrafica() { }

    public static String hora(long instante, boolean fecha) {
        ZonedDateTime t = Instant.ofEpochMilli(instante).atZone(GraficaHistorica.ZONA);
        String texto = DateTimeFormatter.ofPattern(fecha ? "d MMM · HH:mm" : "HH:mm", ES).format(t);
        return GraficaHistorica.ZONA.getRules().getValidOffsets(t.toLocalDateTime()).size() > 1
                ? texto + " " + t.getOffset().getId() : texto;
    }

    public static String franja(long desde, long hasta) {
        boolean mismoDia = Instant.ofEpochMilli(desde).atZone(GraficaHistorica.ZONA).toLocalDate()
                .equals(Instant.ofEpochMilli(hasta).atZone(GraficaHistorica.ZONA).toLocalDate());
        return hora(desde, true) + "–" + hora(hasta, !mismoDia);
    }

    public static String resolucion(long pasoMs) {
        if (pasoMs <= 0) return "Resolución no disponible";
        String paso = pasoMs % 3600000 == 0 ? pasoMs / 3600000 + " h"
                : pasoMs % 60000 == 0 ? pasoMs / 60000 + " min"
                : pasoMs % 1000 == 0 ? pasoMs / 1000 + " s" : pasoMs + " ms";
        return "Medias de " + paso;
    }

    public static String resumen(SeleccionGrafica s, Magnitud m) {
        String tiempo = s.tipo == SeleccionGrafica.Tipo.PICO ? hora(s.desde, true) : franja(s.desde, s.hasta);
        // Conserva conceptos, unidades, nivel y origen; únicamente abrevia las fechas.
        return tiempo + "\n" + DetalleGrafica.contenido(s, m);
    }

    public static String avisoOrigen(Serie serie) {
        boolean real = false, simulado = false, desconocido = false;
        for (int i = 0; i < serie.valores.length; i++) {
            if (serie.valores[i] == null) continue;
            String o = serie.origen == null || i >= serie.origen.length ? null : serie.origen[i];
            real |= "real".equals(o) || "mixto".equals(o);
            simulado |= "simulado".equals(o) || "mixto".equals(o);
            desconocido |= !"real".equals(o) && !"simulado".equals(o) && !"mixto".equals(o);
        }
        for (Serie.Evento e : serie.picos) {
            real |= "real".equals(e.origen) || "mixto".equals(e.origen);
            simulado |= "simulado".equals(e.origen) || "mixto".equals(e.origen);
        }
        for (Serie.Evento e : serie.alertas) {
            real |= "real".equals(e.origen) || "mixto".equals(e.origen);
            simulado |= "simulado".equals(e.origen) || "mixto".equals(e.origen);
        }
        String texto = real && simulado ? "Datos reales y simulados." : simulado ? "Datos simulados."
                : real ? "Datos reales." : "";
        return texto + (desconocido ? (texto.isEmpty() ? "" : " ") + "Hay datos de origen no disponible." : "");
    }

    public static boolean visible(SeleccionGrafica s, VentanaGrafica v) {
        return s != null && v != null && (s.tipo == SeleccionGrafica.Tipo.PICO
                ? v.contiene(s.desde) : v.intersecta(s.desde, s.hasta));
    }

    /** Ancla de presentación. Un intervalo parcialmente visible se ancla a su parte visible. */
    public static long ancla(SeleccionGrafica s, Serie serie, VentanaGrafica v) {
        long instante = s.tipo == SeleccionGrafica.Tipo.PICO ? s.desde
                : s.tipo == SeleccionGrafica.Tipo.ALERTA || s.tipo == SeleccionGrafica.Tipo.AUSENTE
                ? Math.max(s.desde, v.visibleDesde())
                    + (Math.min(s.hasta, v.visibleHasta()) - Math.max(s.desde, v.visibleDesde())) / 2
                : serie.instanteDelTramo(s.indice);
        return Math.max(v.visibleDesde(), Math.min(v.visibleHasta(), instante));
    }

    /** Caja dentro del rectángulo visible; prefiere un lado que no cubra el ancla. */
    public static double[] colocar(double x, double y, double ancho, double alto,
                                    double izquierda, double arriba, double derecha, double abajo, double margen) {
        return colocar(x, y, ancho, alto, izquierda, arriba, derecha, abajo, margen,
                java.util.Collections.emptyList());
    }

    public static double[] colocar(double x, double y, double ancho, double alto,
                                    double izquierda, double arriba, double derecha, double abajo, double margen,
                                    java.util.List<double[]> obstaculos) {
        double w = Math.min(ancho, Math.max(0, derecha - izquierda));
        double h = Math.min(alto, Math.max(0, abajo - arriba));
        double px = x + margen + w <= derecha ? x + margen : x - margen - w;
        double py = y - margen - h >= arriba ? y - margen - h : y + margen;
        double[][] opciones = {{px, py}, {izquierda, arriba}, {derecha - w, arriba},
                {izquierda, abajo - h}, {derecha - w, abajo - h}};
        double[] mejor = null;
        double coste = Double.POSITIVE_INFINITY;
        for (double[] opcion : opciones) {
            double a = Math.max(izquierda, Math.min(derecha - w, opcion[0]));
            double b = Math.max(arriba, Math.min(abajo - h, opcion[1]));
            double puntuacion = Math.hypot(a + w / 2 - x, b + h / 2 - y);
            if (x >= a && x <= a + w && y >= b && y <= b + h) puntuacion += 1e9;
            for (double[] r : obstaculos) puntuacion += 100 * Math.max(0, Math.min(a + w, r[2]) - Math.max(a, r[0]))
                    * Math.max(0, Math.min(b + h, r[3]) - Math.max(b, r[1]));
            if (puntuacion < coste) { coste = puntuacion; mejor = new double[]{a, b, w, h}; }
        }
        return mejor;
    }
}
