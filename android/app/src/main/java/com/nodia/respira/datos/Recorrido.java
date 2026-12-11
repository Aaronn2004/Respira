package com.nodia.respira.datos;

import java.util.ArrayList;
import java.util.List;

// # Estado del recorrido y del envío de mediciones del sensor que lleva esta cuenta.

// Recorrido con sensor de hoy (uno a la vez).
public class Recorrido {

    public static final String BUSCANDO = "buscando";
    public static final String ACTIVO = "activo";
    public static final String BLUETOOTH = "bluetooth";
    public static final String UBICACION = "ubicacion";
    public static final String LOCALIZANDO = "localizando";
    public static final String SIN_ALCANCE = "alcance";
    public static final String PAUSA = "pausa";
    public static final String TERMINADO = "fin";

    public final String codigo;
    public final String inicio;      // "10:42"
    public String estado;
    public int enviadas;
    public int pendientes;
    public int rechazadas;
    public String ultima;            // hora de la última medición
    public long ultimaMs;
    // Ruta de hoy: [lat, lng, o3, temp, ruido] de cada medición enviada (NaN = sin dato aún).
    // Solo se guarda en este móvil y nunca se publica. El mapa la pinta con el color de cada valor.
    public final List<double[]> ruta = new ArrayList<>();
    public static final String[] MAGNITUDES = {"o3", "temp", "ruido"};   // posiciones 2, 3 y 4 de cada punto
    private final double[] ultimos = {Double.NaN, Double.NaN, Double.NaN};
    static final int MAX_PUNTOS = 2000;
    static final double PASO_MIN_M = 5;

    // --------------------------------------------------------------
    // + codigo: Text, inicio: Text
    //       -->
    //     Recorrido() -->
    // --------------------------------------------------------------
    public Recorrido(String codigo, String inicio) {
        this.codigo = codigo;
        this.inicio = inicio;
        this.estado = BUSCANDO;
    }

    // --------------------------------------------------------------
    // +
    //     enCurso() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    // --------------------------------------------------------------
    // # Solo añade el punto si el móvil se ha movido al menos PASO_MIN_M desde el último.
    // # ponytail: tope de MAX_PUNTOS (unas horas andando); si se llena, deja de alargarse.
    // lat: R, lng: R --> anotar() --> B
    // --------------------------------------------------------------
    public boolean anotar(double lat, double lng) {
        if (!Double.isFinite(lat) || !Double.isFinite(lng) || ruta.size() >= MAX_PUNTOS) return false;
        if (!ruta.isEmpty()) {
            double[] u = ruta.get(ruta.size() - 1);
            double k = Math.cos(Math.toRadians(lat));
            if (Math.hypot((lat - u[0]) * 111320, (lng - u[1]) * 111320 * k) < PASO_MIN_M) return false;
        }
        ruta.add(new double[]{lat, lng, ultimos[0], ultimos[1], ultimos[2]});
        return true;
    }

    // --------------------------------------------------------------
    // # Guarda la última lectura de cada magnitud: la llevan los puntos siguientes y,
    // # si ya hay ruta, también el último punto (así el tramo se colorea en el momento).
    // magnitud: Text, valor: R --> medir()
    // --------------------------------------------------------------
    public void medir(String magnitud, double valor) {
        int i = java.util.Arrays.asList(MAGNITUDES).indexOf(magnitud);
        if (i < 0 || !Double.isFinite(valor)) return;
        ultimos[i] = valor;
        if (!ruta.isEmpty()) ruta.get(ruta.size() - 1)[2 + i] = valor;
    }

    // --------------------------------------------------------------
    // # Valor de una magnitud en un punto de la ruta (null si aún no había lectura).
    // punto: [R], magnitud: Text --> valor() --> R | Ausente
    // --------------------------------------------------------------
    public static Double valor(double[] punto, String magnitud) {
        int i = java.util.Arrays.asList(MAGNITUDES).indexOf(magnitud);
        if (i < 0 || punto.length <= 2 + i || Double.isNaN(punto[2 + i])) return null;
        return punto[2 + i];
    }

    public boolean enCurso() {
        return !TERMINADO.equals(estado);
    }
}
