package com.nodia.respira.datos;

import java.util.Locale;

// # Magnitud = { O3 | TEMP | RUIDO | NO2 | SO2 | CO }.
// # Ausente representa la ausencia lógica (null en el código).

// ==============================================================
// Magnitud: lo que mide el sensor (ozono, temperatura y ruido).
// Los umbrales son orientativos (mismos que el prototipo).
// ==============================================================
public enum Magnitud {

    O3("o3", "Ozono", "O₃", "ppm", 0.060, 0.090, 0.001, 0.5),
    TEMP("temp", "Temperatura", "T", "°C", 25, 32, -20, 50),
    RUIDO("ruido", "Ruido", "dB", "dB", 55, 65, 30, 120),
    // Gases SIMULADOS (GAS-01..05): el nodo no los mide; solo los genera el servidor.
    // Cortes propuestos (pendientes del product owner), los mismos que la web y Logica::LIMITES.
    NO2("no2", "NO₂", "NO₂", "µg/m³", 40, 200, 1, 1000, "Dióxido de nitrógeno"),
    SO2("so2", "SO₂", "SO₂", "µg/m³", 125, 350, 1, 1000, "Dióxido de azufre"),
    CO("co", "CO", "CO", "mg/m³", 4, 10, 0.01, 50, "Monóxido de carbono");

    // Las que mide el nodo: estado general, alertas, puntos y «Mi sensor»
    private static final Magnitud[] DEL_NODO = {O3, TEMP, RUIDO};

    public static Magnitud[] delNodo() {
        return DEL_NODO.clone();
    }

    public final boolean simulada;     // true: gas sin sensor, siempre simulado
    public final String nombreLargo;

    public final String id;
    public final String nombre;
    public final String abreviatura;
    public final String unidad;
    public final double limiteMedio;   // a partir de aquí: nivel medio
    public final double limiteAlto;    // a partir de aquí: nivel alto
    public final double rangoMin;      // rango aceptado en alertas personalizadas
    public final double rangoMax;

    // --------------------------------------------------------------
    // - id: Text
    //   nombre: Text
    //   abreviatura: Text
    //   unidad: Text
    //   limite_medio: R
    //   limite_alto: R
    //   rango_min: R
    //   rango_max: R
    //       -->
    //     Magnitud() -->
    // --------------------------------------------------------------
    Magnitud(String id, String nombre, String abreviatura, String unidad,
             double limiteMedio, double limiteAlto, double rangoMin, double rangoMax) {
        this(id, nombre, abreviatura, unidad, limiteMedio, limiteAlto, rangoMin, rangoMax, null);
    }

    Magnitud(String id, String nombre, String abreviatura, String unidad,
             double limiteMedio, double limiteAlto, double rangoMin, double rangoMax, String gasLargo) {
        this.simulada = gasLargo != null;
        this.nombreLargo = gasLargo != null ? gasLargo : nombre;
        this.id = id;
        this.nombre = nombre;
        this.abreviatura = abreviatura;
        this.unidad = unidad;
        this.limiteMedio = limiteMedio;
        this.limiteAlto = limiteAlto;
        this.rangoMin = rangoMin;
        this.rangoMax = rangoMax;
    }

    // --------------------------------------------------------------
    // + valor: R | Ausente
    //       -->
    //     nivel() <--
    //       <--
    //   Nivel
    // --------------------------------------------------------------
    public Nivel nivel(Double valor) {
        if (valor == null) {
            return Nivel.NINGUNO;
        }
        if (valor < limiteMedio) {
            return Nivel.BAJO;
        }
        return valor < limiteAlto ? Nivel.MEDIO : Nivel.ALTO;
    }

    // --------------------------------------------------------------
    // + valor: R | Ausente
    //       -->
    //     formatear() <--
    //       <--
    //   Text
    // --------------------------------------------------------------
    public String formatear(Double valor) {
        if (valor == null) {
            return "—";
        }
        switch (this) {
            case O3:
                return String.format(Locale.US, "%.3f", valor);
            case TEMP:
                return String.format(Locale.US, "%.1f", valor);
            case CO:
                return String.format(Locale.US, "%.2f", valor);
            default:
                return String.valueOf(Math.round(valor));
        }
    }

    // --------------------------------------------------------------
    // + id: Text
    //       -->
    //     desdeId() --x
    //       <--
    //   Magnitud
    // --------------------------------------------------------------
    public static Magnitud desdeId(String id) {
        for (Magnitud m : values()) {
            if (m.id.equals(id)) {
                return m;
            }
        }
        return O3;
    }
}
