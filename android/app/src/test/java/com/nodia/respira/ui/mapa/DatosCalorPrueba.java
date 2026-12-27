package com.nodia.respira.ui.mapa;

import com.nodia.respira.ui.mapa.InterpoladorCalor.Muestra;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Escenarios sintéticos sin dependencias de la API ni de la base de datos. */
final class DatosCalorPrueba {
    private static final double RADIO_TIERRA_M = 6_371_008.8;
    private static final double LATITUD = 39;
    private static final double LONGITUD = -0.16;

    static double latitud(double norteM) {
        return LATITUD + Math.toDegrees(norteM / RADIO_TIERRA_M);
    }

    static double longitud(double esteM) {
        return LONGITUD + Math.toDegrees(esteM / (RADIO_TIERRA_M * Math.cos(Math.toRadians(LATITUD))));
    }

    static Muestra muestra(double esteM, double norteM, double temperatura) {
        return new Muestra(latitud(norteM), longitud(esteM), temperatura);
    }

    static List<Muestra> campoConstante() {
        List<Muestra> muestras = new ArrayList<>();
        for (int norte = -90; norte <= 90; norte += 18) {
            for (int este = -90; este <= 90; este += 18) {
                muestras.add(muestra(este, norte, 22));
            }
        }
        return muestras;
    }

    static List<Muestra> transicion() {
        List<Muestra> muestras = new ArrayList<>();
        for (int norte = -54; norte <= 54; norte += 18) {
            for (int este = -99; este <= 99; este += 18) {
                muestras.add(muestra(este, norte, este < 0 ? 19 : 31));
            }
        }
        return muestras;
    }

    static List<Muestra> focoCentral() {
        List<Muestra> muestras = new ArrayList<>();
        for (int norte = -102; norte <= 102; norte += 17) {
            for (int este = -102; este <= 102; este += 17) {
                muestras.add(muestra(este, norte, 18 + foco(este, norte, 19, 30)));
            }
        }
        return muestras;
    }

    static List<Muestra> variosFocos() {
        List<Muestra> muestras = new ArrayList<>();
        for (int norte = 18; norte <= 270; norte += 18) {
            for (int este = 0; este <= 612; este += 18) {
                if (Math.hypot((este - 155) / 158.0, (norte - 140) / 118.0) <= 1) {
                    muestras.add(muestra(este, norte, 14.5 + norte / 100.0
                            + foco(este - 95, norte - 156, 23, 28)
                            + foco(este - 223, norte - 111, 21, 32)));
                }
                if (Math.hypot((este - 516) / 90.0, (norte - 171) / 89.0) <= 1) {
                    muestras.add(muestra(este, norte, 15 + foco(este - 532, norte - 182, 22, 25)));
                }
            }
        }
        return muestras;
    }

    static List<Muestra> parquesSeparados() {
        return Arrays.asList(muestra(-18, 0, 20), muestra(18, 0, 20),
                muestra(532, 0, 35), muestra(568, 0, 35));
    }

    static List<Muestra> parqueConGradiente() {
        List<Muestra> muestras = new ArrayList<>();
        List<Double> temperaturas = temperaturasParque();
        for (int fila = 0; fila < 9; fila++) {
            for (int columna = 0; columna < 6; columna++) {
                muestras.add(muestra(columna * 18, fila * 18, temperaturas.get(fila * 6 + columna)));
            }
        }
        return muestras;
    }

    static List<Double> temperaturasParque() {
        List<Double> temperaturas = new ArrayList<>(54);
        for (double temperatura : new double[]{35, 25, 20}) {
            for (int muestra = 0; muestra < 18; muestra++) temperaturas.add(temperatura);
        }
        return temperaturas;
    }

    static List<Muestra> mismaPosicionEnTresMomentos() {
        return Arrays.asList(muestra(0, 0, 20), muestra(0, 0, 20), muestra(0, 0, 35));
    }

    static List<Muestra> minutos6000() {
        List<Muestra> muestras = new ArrayList<>(6000);
        for (int fila = 0; fila < 60; fila++) {
            for (int columna = 0; columna < 100; columna++) {
                double valor = 22 + 4 * Math.sin(columna / 8.0) + 2 * Math.cos(fila / 5.0);
                muestras.add(muestra(columna * 19.5, fila * 19.5, valor));
            }
        }
        return muestras;
    }

    private static double foco(double este, double norte, double amplitud, double sigma) {
        return amplitud * Math.exp(-(este * este + norte * norte) / (2 * sigma * sigma));
    }

    private DatosCalorPrueba() {}
}
