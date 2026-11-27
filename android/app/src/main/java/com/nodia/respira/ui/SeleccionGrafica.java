package com.nodia.respira.ui;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Selección de datos existentes. Sin Android, red ni cálculo de mediciones o eventos. */
public final class SeleccionGrafica {
    public enum Tipo { MEDIA, APROXIMACION, AUSENTE, PICO, ALERTA }

    public final Tipo tipo;
    public final int indice;
    public final long desde, hasta;
    public final Double valor;
    public final String origen, nivel;

    private SeleccionGrafica(Tipo tipo, int indice, long desde, long hasta,
                            Double valor, String origen, String nivel) {
        this.tipo = tipo;
        this.indice = indice;
        this.desde = desde;
        this.hasta = hasta;
        this.valor = valor;
        this.origen = origen;
        this.nivel = nivel;
    }

    public String id() {
        return tipo == Tipo.PICO ? "P" + (indice + 1)
                : tipo == Tipo.ALERTA ? "A" + (indice + 1) : "I" + (indice + 1);
    }

    public static SeleccionGrafica intervalo(Serie serie, Magnitud magnitud, int indice) {
        if (!serie.tieneIntervalo() || indice < 0 || indice >= serie.valores.length) return null;
        long desde = serie.desde + indice * serie.pasoMs;
        Double valor = finito(serie.valores[indice]);
        Tipo tipo = Tipo.MEDIA;
        String origen = serie.origen != null && indice < serie.origen.length ? serie.origen[indice] : null;
        if (valor == null) {
            valor = serie.aprox.length == serie.valores.length ? finito(serie.aprox[indice]) : null;
            tipo = valor == null ? Tipo.AUSENTE : Tipo.APROXIMACION;
            origen = null; // Una interpolación no hereda el origen de una lectura.
        }
        return new SeleccionGrafica(tipo, indice, desde, Math.min(serie.hasta, desde + serie.pasoMs),
                valor, origen, valor == null ? null : magnitud.nivel(valor).nombre);
    }

    public static SeleccionGrafica pico(Serie serie, int indice) {
        for (GraficaHistorica.Pico pico : GraficaHistorica.picos(serie)) {
            if (pico.etiqueta.equals("P" + (indice + 1))) {
                return evento(Tipo.PICO, indice, pico.evento);
            }
        }
        return null;
    }

    public static SeleccionGrafica alerta(Serie serie, int indice) {
        if (indice < 0 || indice >= serie.alertas.size()) return null;
        Serie.Evento evento = serie.alertas.get(indice);
        if (!serie.tieneIntervalo() || evento.desde >= evento.hasta
                || evento.hasta <= serie.desde || evento.desde >= serie.hasta) return null;
        return evento(Tipo.ALERTA, indice, evento);
    }

    private static SeleccionGrafica evento(Tipo tipo, int indice, Serie.Evento e) {
        return new SeleccionGrafica(tipo, indice, e.desde, e.hasta, finito(e.valor), e.origen, e.nivel);
    }

    private static Double finito(Double valor) {
        return valor != null && Double.isFinite(valor) ? valor : null;
    }

    /** Coordenadas locales del área trazada, iguales a las usadas por Canvas. */
    public static List<SeleccionGrafica> candidatos(Serie serie, Magnitud magnitud,
            double x, double y, double ancho, double alto, double radio) {
        return candidatos(serie, magnitud, VentanaGrafica.completa(serie), x, y, ancho, alto, radio);
    }

    public static List<SeleccionGrafica> candidatos(Serie serie, Magnitud magnitud, VentanaGrafica ventana,
            double x, double y, double ancho, double alto, double radio) {
        List<SeleccionGrafica> salida = new ArrayList<>();
        if (serie == null || ventana == null || serie.valores.length == 0
                || ancho <= 0 || alto <= 0 || x < 0 || x > ancho || y < 0 || y > alto) return salida;
        double[] limites = GraficaHistorica.limites(serie, magnitud);
        if (limites != null) {
            List<SeleccionGrafica> puntos = new ArrayList<>();
            for (GraficaHistorica.Pico p : GraficaHistorica.picos(serie, ventana)) {
                puntos.add(pico(serie, Integer.parseInt(p.etiqueta.substring(1)) - 1));
            }
            for (int i = 0; i < serie.valores.length; i++) {
                SeleccionGrafica punto = intervalo(serie, magnitud, i);
                if (punto.valor != null && ventana.contiene(serie.instanteDelTramo(i))) puntos.add(punto);
            }
            puntos.removeIf(p -> distancia(p, serie, ventana, x, y, ancho, alto, limites) > radio);
            puntos.sort(Comparator.comparingDouble(p -> distancia(p, serie, ventana, x, y, ancho, alto, limites)));
            salida.addAll(puntos);
        }
        // Solo las franjas Alto están pintadas. Los demás eventos se consultan desde sus referencias.
        long instante = ventana.instanteEnX(x, 0, ancho);
        for (int i = 0; i < serie.alertas.size(); i++) {
            SeleccionGrafica alerta = alerta(serie, i);
            if (alerta != null && ventana.intersecta(alerta.desde, alerta.hasta) && "alto".equals(alerta.nivel)
                    && instante >= alerta.desde && instante <= alerta.hasta) agregar(salida, alerta);
        }
        // Permite consultar también el hueco o el intervalo bajo el dedo, sin inventar puntos.
        // El borde derecho consulta el tramo visible a su izquierda, no uno completamente exterior.
        long instanteDelIntervalo = Math.min(instante, ventana.visibleHasta() - 1);
        int indice = Math.min(serie.valores.length - 1, (int) ((instanteDelIntervalo - serie.desde) / serie.pasoMs));
        agregar(salida, intervalo(serie, magnitud, indice));
        return salida;
    }

    /** Resolución UX. candidatos() sigue disponible para consultar todas las alternativas. */
    public static List<SeleccionGrafica> resolver(Serie serie, Magnitud m, VentanaGrafica ventana,
            double x, double y, double ancho, double alto, double radio) {
        List<SeleccionGrafica> todos = candidatos(serie, m, ventana, x, y, ancho, alto, radio);
        List<SeleccionGrafica> puntos = new ArrayList<>();
        double[] limites = serie == null ? null : GraficaHistorica.limites(serie, m);
        if (limites != null) {
            for (SeleccionGrafica s : todos) {
                if (s.tipo != Tipo.ALERTA && s.valor != null
                        && distancia(s, serie, ventana, x, y, ancho, alto, limites) <= radio) puntos.add(s);
            }
            // Un marcador tocado claramente tiene prioridad, pero no oculta picos coincidentes.
            boolean picoDirecto = puntos.stream().anyMatch(s -> s.tipo == Tipo.PICO
                    && distancia(s, serie, ventana, x, y, ancho, alto, limites) <= radio * .35);
            if (picoDirecto) puntos.removeIf(s -> s.tipo != Tipo.PICO);
            puntos.sort(Comparator.comparingDouble(s -> distancia(s, serie, ventana, x, y, ancho, alto, limites)));
            if (!puntos.isEmpty()) {
                double mejor = distancia(puntos.get(0), serie, ventana, x, y, ancho, alto, limites);
                // Empate visual de hasta 2 dp con radio habitual de 16 dp.
                puntos.removeIf(s -> distancia(s, serie, ventana, x, y, ancho, alto, limites) > mejor + radio / 8);
                return puntos;
            }
        }
        // El fondo solo consulta alertas o ausencia, nunca una media lejana al dedo.
        todos.removeIf(s -> s.tipo != Tipo.ALERTA && s.tipo != Tipo.AUSENTE);
        return todos;
    }

    private static double distancia(SeleccionGrafica p, Serie serie, VentanaGrafica ventana, double x, double y,
                                   double ancho, double alto, double[] limites) {
        long instante = p.tipo == Tipo.PICO ? p.desde : serie.instanteDelTramo(p.indice);
        double px = ventana.x(instante, 0, ancho);
        double py = (limites[1] - p.valor) / (limites[1] - limites[0]) * alto;
        return Math.hypot(px - x, py - y);
    }

    public static void agregar(List<SeleccionGrafica> lista, SeleccionGrafica seleccion) {
        if (seleccion != null && lista.stream().noneMatch(s -> s.id().equals(seleccion.id()))) lista.add(seleccion);
    }
}
