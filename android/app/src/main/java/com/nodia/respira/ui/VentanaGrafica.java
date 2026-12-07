package com.nodia.respira.ui;

import com.nodia.respira.datos.Serie;

/** Ventana temporal inmutable. Solo transforma coordenadas; nunca altera ni solicita datos. */
public final class VentanaGrafica {
    private final long desde, hasta, visibleDesde, visibleHasta, duracionMinima;

    public VentanaGrafica(long desde, long hasta, long duracionMinima) {
        this(desde, hasta, desde, hasta, duracionMinima);
    }

    private VentanaGrafica(long desde, long hasta, long visibleDesde, long visibleHasta, long minima) {
        long duracion = Math.subtractExact(hasta, desde);
        if (duracion <= 0 || minima <= 0 || minima > duracion
                || visibleDesde < desde || visibleHasta > hasta || visibleHasta - visibleDesde < minima)
            throw new IllegalArgumentException("Ventana temporal no válida");
        this.desde = desde;
        this.hasta = hasta;
        this.visibleDesde = visibleDesde;
        this.visibleHasta = visibleHasta;
        this.duracionMinima = minima;
    }

    /** Sin metadatos no se inventa un intervalo temporal. El límite interno es un tramo de la serie. */
    public static VentanaGrafica completa(Serie serie) {
        return serie == null || !serie.tieneIntervalo() ? null
                : new VentanaGrafica(serie.desde, serie.hasta, Math.min(serie.pasoMs, serie.hasta - serie.desde));
    }

    /** Política de navegación: al menos seis tramos, o toda la serie si tiene menos. */
    public static VentanaGrafica interactiva(Serie serie) {
        if (serie == null || !serie.tieneIntervalo()) return null;
        long duracion = serie.hasta - serie.desde;
        long minimo = serie.pasoMs > duracion / 6 ? duracion : serie.pasoMs * 6;
        return new VentanaGrafica(serie.desde, serie.hasta, minimo);
    }

    public double aumento() { return (hasta - desde) / (double) duracionVisible(); }

    /** El contenido sigue al dedo: arrastrar a la derecha consulta instantes anteriores. */
    public VentanaGrafica desplazarPixeles(double deltaX, double ancho) {
        comprobarAncho(ancho);
        if (!Double.isFinite(deltaX)) throw new IllegalArgumentException("Desplazamiento no finito");
        return desplazar(Math.round(-deltaX / ancho * duracionVisible()));
    }

    /** Conserva el instante bajo el foco aunque el centro de los dedos se desplace. */
    public VentanaGrafica zoom(double factor, double anclaAnterior, double anclaActual) {
        if (!Double.isFinite(anclaActual) || anclaActual < 0 || anclaActual > 1)
            throw new IllegalArgumentException("Ancla no válida");
        VentanaGrafica ampliada = zoom(factor, anclaAnterior);
        return ampliada.desplazar(instante(anclaAnterior) - ampliada.instante(anclaActual));
    }

    public long desde() { return desde; }
    public long hasta() { return hasta; }
    public long visibleDesde() { return visibleDesde; }
    public long visibleHasta() { return visibleHasta; }
    public long duracionVisible() { return visibleHasta - visibleDesde; }
    public long duracionMinima() { return duracionMinima; }
    public boolean esCompleta() { return visibleDesde == desde && visibleHasta == hasta; }
    public boolean contiene(long instante) { return instante >= visibleDesde && instante <= visibleHasta; }
    public boolean intersecta(long inicio, long fin) {
        return inicio < fin && inicio < visibleHasta && fin > visibleDesde;
    }

    // No limita a [0, 1]: Canvas necesita los extremos exteriores de los segmentos para recortarlos.
    public double posicion(long instante) {
        return (instante - (double) visibleDesde) / duracionVisible();
    }

    /** Inversa redondeada al milisegundo; las coordenadas exteriores siguen siendo exteriores. */
    public long instante(double posicion) {
        if (!Double.isFinite(posicion)) throw new IllegalArgumentException("Posición no finita");
        return Math.addExact(visibleDesde, Math.round(posicion * duracionVisible()));
    }

    public double x(long instante, double izquierda, double ancho) {
        comprobarAncho(ancho);
        return izquierda + posicion(instante) * ancho;
    }

    public long instanteEnX(double x, double izquierda, double ancho) {
        comprobarAncho(ancho);
        return instante((x - izquierda) / ancho);
    }

    private static void comprobarAncho(double ancho) {
        if (!Double.isFinite(ancho) || ancho <= 0) throw new IllegalArgumentException("Ancho no válido");
    }

    /** Ajusta duración y posición al dominio, conservando la duración cuando se alcanza un borde. */
    public VentanaGrafica conIntervaloVisible(long inicio, long fin) {
        long duracion = Math.subtractExact(fin, inicio);
        if (duracion <= 0) throw new IllegalArgumentException("Intervalo visible vacío");
        return ajustar(inicio, Math.max(duracionMinima, Math.min(hasta - desde, duracion)));
    }

    private VentanaGrafica ajustar(long inicio, long duracion) {
        long limitado = Math.max(desde, Math.min(hasta - duracion, inicio));
        return new VentanaGrafica(desde, hasta, limitado, limitado + duracion, duracionMinima);
    }

    /** Factor > 1 amplía. Mantiene el instante bajo el ancla salvo al limitar contra un borde. */
    public VentanaGrafica zoom(double factor, double ancla) {
        if (!Double.isFinite(factor) || factor <= 0 || !Double.isFinite(ancla) || ancla < 0 || ancla > 1)
            throw new IllegalArgumentException("Zoom no válido");
        long duracion = Math.max(duracionMinima, Math.min(hasta - desde, Math.round(duracionVisible() / factor)));
        long inicio = instante(ancla) - Math.round(ancla * duracion);
        return ajustar(inicio, duracion);
    }

    /** Delta positivo avanza en el tiempo. Satura sin desbordar incluso con deltas extremos. */
    public VentanaGrafica desplazar(long deltaMs) {
        long limitado = Math.max(desde - visibleDesde, Math.min(hasta - visibleHasta, deltaMs));
        return ajustar(visibleDesde + limitado, duracionVisible());
    }

    public VentanaGrafica restaurar() { return new VentanaGrafica(desde, hasta, duracionMinima); }
}
