package com.nodia.respira.datos;

import java.util.List;

// # Ausente representa la ausencia lógica (null en el código).

// ==============================================================
// DatosDemo: acceso al catálogo costero real. Las series de las gráficas
// vienen siempre del servidor (GET /zonas/{id}/serie), como en la web.
// Las zonas sin lecturas de la API conservan sus contornos y no inventan valores.
// ==============================================================
public final class DatosDemo {

    // Ámbito del Grau i Platja (el mismo que usa la web).
    private static final double LAT_NORTE = 39.026, LAT_SUR = 38.981;
    private static final double LNG_OESTE = -0.187, LNG_ESTE = -0.139;

    public static final double LAT_CENTRO = 39.002;
    public static final double LNG_CENTRO = -0.165;

    // --------------------------------------------------------------
    // -
    //     DatosDemo() -->
    // --------------------------------------------------------------
    private DatosDemo() { }

    // x, y del prototipo --> [lat, lng]
    // --------------------------------------------------------------
    // + x: R, y: R
    //       -->
    //     geo() --x
    //       <--
    //   [R]
    // --------------------------------------------------------------
    public static double[] geo(double x, double y) {
        return new double[]{
                LAT_NORTE - y / 560.0 * (LAT_NORTE - LAT_SUR),
                LNG_OESTE + x / 390.0 * (LNG_ESTE - LNG_OESTE)};
    }

    // --------------------------------------------------------------
    // +
    //     zonas() --x
    //       <--
    //   [Zona]
    // --------------------------------------------------------------
    public static List<Zona> zonas() {
        return ZonasCosta.zonas();
    }
}
