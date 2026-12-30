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
    public long inicioMs;            // 0 en recorridos guardados antes del resumen detallado
    public long finMs;
    public String estado;
    public int enviadas;
    public int pendientes;
    public int rechazadas;
    public String ultima;            // hora de la última medición
    public long ultimaMs;
    // Ruta privada de hoy: [lat, lng, temperatura] (NaN = sin dato aún).
    public final List<double[]> ruta = new ArrayList<>();
    private double ultimaTemperatura = Double.NaN;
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
        ruta.add(new double[]{lat, lng, ultimaTemperatura});
        return true;
    }

    public void medir(double valor) {
        if (!Double.isFinite(valor)) return;
        ultimaTemperatura = valor;
        if (!ruta.isEmpty()) ruta.get(ruta.size() - 1)[2] = valor;
    }

    public Double ultimaTemperatura() {
        return Double.isNaN(ultimaTemperatura) ? null : ultimaTemperatura;
    }

    public boolean enCurso() {
        return !TERMINADO.equals(estado);
    }
}
