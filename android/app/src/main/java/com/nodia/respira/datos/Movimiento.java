package com.nodia.respira.datos;

// # Entrada del historial de puntos, incluida la información del recorrido si existe.
// # Ausente representa la ausencia lógica (null en el código).

// Línea del historial de puntos: un día con sensor o un canje.
// Los calcula el servidor (Puntos.php) con las mediciones del día.
public class Movimiento {

    public final String fecha;
    public final String fechaIso;
    public final int minutos;
    public final int minutosParque;
    public final int descartados;
    public final int puntos;       // negativo si es un canje
    public final String canje;     // null si es un día con sensor
    public final String nota;      // «Caducado sin recoger…» | null
    public final ResumenRecorrido recorrido;  // estadísticas del día con sensor | null (canjes)

    // --------------------------------------------------------------
    // + fecha: Text, minutos: Z, minutos_parque: Z, descartados: Z, puntos: Z, canje: Text | Ausente
    //       -->
    //     Movimiento() -->
    // --------------------------------------------------------------
    public Movimiento(String fecha, int minutos, int minutosParque, int descartados, int puntos, String canje) {
        this(fecha, minutos, minutosParque, descartados, puntos, canje, null);
    }

    // --------------------------------------------------------------
    // + fecha: Text
    //   minutos: Z
    //   minutos_parque: Z
    //   descartados: Z
    //   puntos: Z
    //   canje: Text | Ausente
    //   nota: Text | Ausente
    //       -->
    //     Movimiento() -->
    // --------------------------------------------------------------
    public Movimiento(String fecha, int minutos, int minutosParque, int descartados, int puntos, String canje, String nota) {
        this(fecha, minutos, minutosParque, descartados, puntos, canje, nota, null);
    }

    // --------------------------------------------------------------
    // + fecha: Text
    //   minutos: Z
    //   minutos_parque: Z
    //   descartados: Z
    //   puntos: Z
    //   canje: Text | Ausente
    //   nota: Text | Ausente
    //   recorrido: ResumenRecorrido | Ausente
    //       -->
    //     Movimiento() -->
    // --------------------------------------------------------------
    public Movimiento(String fecha, int minutos, int minutosParque, int descartados, int puntos, String canje, String nota,
                      ResumenRecorrido recorrido) {
        this(fecha, null, minutos, minutosParque, descartados, puntos, canje, nota, recorrido);
    }

    public Movimiento(String fecha, String fechaIso, int minutos, int minutosParque, int descartados,
                      int puntos, String canje, String nota, ResumenRecorrido recorrido) {
        this.fecha = fecha;
        this.fechaIso = fechaIso;
        this.minutos = minutos;
        this.minutosParque = minutosParque;
        this.descartados = descartados;
        this.puntos = puntos;
        this.canje = canje;
        this.nota = nota;
        this.recorrido = recorrido;
    }
}
