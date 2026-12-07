package com.nodia.respira.ui;

/** Decisión de intención táctil, independiente de Android y de los datos de la gráfica. */
final class GestoGrafica {
    enum Modo { INACTIVO, PENDIENTE, HORIZONTAL, VERTICAL, MULTIPLE, TERMINANDO }
    private final double umbral;
    private Modo modo = Modo.INACTIVO;
    private double inicioX, inicioY;

    GestoGrafica(double umbral) { this.umbral = umbral; }
    Modo modo() { return modo; }
    void iniciar(double x, double y) { inicioX = x; inicioY = y; modo = Modo.PENDIENTE; }

    Modo mover(double x, double y, boolean ampliada) {
        if (modo != Modo.PENDIENTE) return modo;
        double dx = Math.abs(x - inicioX), dy = Math.abs(y - inicioY);
        if (Math.hypot(dx, dy) <= umbral) return modo;
        // Una vez elegido el eje no se cambia durante el mismo arrastre.
        modo = ampliada && dx > dy ? Modo.HORIZONTAL : Modo.VERTICAL;
        return modo;
    }

    void variosDedos() { if (modo != Modo.INACTIVO) modo = Modo.MULTIPLE; }
    void retirarDedo() { if (modo == Modo.MULTIPLE) modo = Modo.TERMINANDO; }
    boolean esToque(double x, double y) {
        return modo == Modo.PENDIENTE && Math.hypot(x - inicioX, y - inicioY) <= umbral;
    }
    void cancelar() { modo = Modo.INACTIVO; }
}
