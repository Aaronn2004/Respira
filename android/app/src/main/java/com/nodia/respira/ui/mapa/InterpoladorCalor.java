package com.nodia.respira.ui.mapa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Instantánea de una magnitud, consultable en paralelo en coordenadas geográficas. */
public final class InterpoladorCalor {
    private static final double RADIO_TIERRA_M = 6_371_008.8;
    public static final Parametros PARAMETROS_INICIALES = new Parametros(15, 15, 45, 2, 15);

    public static final class Parametros {
        public final double ladoCeldaM;
        public final double sigmaM;
        public final double radioM;
        public final int minCeldas;
        public final double anchoBordeM;

        public Parametros(double ladoCeldaM, double sigmaM, double radioM, int minCeldas,
                          double anchoBordeM) {
            double precisionM = Math.ulp(RADIO_TIERRA_M);
            if (!Double.isFinite(ladoCeldaM) || ladoCeldaM < precisionM
                    || !Double.isFinite(sigmaM) || sigmaM <= 0
                    || !Double.isFinite(radioM) || radioM < precisionM || radioM > Math.PI * RADIO_TIERRA_M
                    || minCeldas < 1 || !Double.isFinite(anchoBordeM) || anchoBordeM <= 0
                    || anchoBordeM > radioM) {
                throw new IllegalArgumentException("Parámetros de interpolación fuera de rango");
            }
            this.ladoCeldaM = ladoCeldaM;
            this.sigmaM = sigmaM;
            this.radioM = radioM;
            this.minCeldas = minCeldas;
            this.anchoBordeM = anchoBordeM;
        }
    }

    public static final class Muestra {
        private final Double latitud;
        private final Double longitud;
        private final Double valor;

        public Muestra(Double latitud, Double longitud, Double valor) {
            this.latitud = latitud;
            this.longitud = longitud;
            this.valor = valor;
        }
    }

    public static final class Resultado {
        private static final Resultado SIN_DATOS = new Resultado(null, 0);
        public final Double valor;
        public final double opacidad;

        private Resultado(Double valor, double opacidad) {
            this.valor = valor;
            this.opacidad = opacidad;
        }

        public boolean tieneDatos() {
            return valor != null;
        }
    }

    private final Parametros parametros;
    private final double radioCuerdaM;
    private final double ladoIndiceM;
    private final int cantidadCeldas;
    private final Map<Clave, List<Celda>> indice;

    public InterpoladorCalor(List<Muestra> muestras) {
        this(muestras, PARAMETROS_INICIALES);
    }

    public InterpoladorCalor(List<Muestra> muestras, Parametros parametros) {
        this.parametros = Objects.requireNonNull(parametros, "parametros");
        radioCuerdaM = 2 * RADIO_TIERRA_M * Math.sin(parametros.radioM / (2 * RADIO_TIERRA_M));
        ladoIndiceM = Math.max(parametros.radioM, parametros.ladoCeldaM);

        Map<Clave, Acumulador> grupos = agrupar(muestras, parametros.ladoCeldaM);
        cantidadCeldas = grupos.size();
        Map<Clave, List<Celda>> porBloque = new HashMap<>();
        for (Acumulador grupo : grupos.values()) {
            Celda celda = grupo.representante();
            Clave bloque = Clave.en(celda.posicion, ladoIndiceM);
            porBloque.computeIfAbsent(bloque, clave -> new ArrayList<>()).add(celda);
        }
        porBloque.replaceAll((clave, celdas) -> Collections.unmodifiableList(celdas));
        indice = Collections.unmodifiableMap(porBloque);
    }

    public Resultado consultar(double latitud, double longitud) {
        if (cantidadCeldas < parametros.minCeldas || !coordenadasValidas(latitud, longitud)) {
            return Resultado.SIN_DATOS;
        }
        Posicion posicion = Posicion.desde(latitud, normalizarLongitud(latitud, longitud));
        Clave minimo = Clave.en(posicion.desplazar(-radioCuerdaM), ladoIndiceM);
        Clave maximo = Clave.en(posicion.desplazar(radioCuerdaM), ladoIndiceM);
        Consulta consulta = new Consulta(parametros.minCeldas);
        double radioCuerdaCuadrado = radioCuerdaM * radioCuerdaM;
        for (long x = minimo.x; x <= maximo.x; x++) {
            for (long y = minimo.y; y <= maximo.y; y++) {
                for (long z = minimo.z; z <= maximo.z; z++) {
                    List<Celda> celdas = indice.get(new Clave(x, y, z));
                    if (celdas == null) continue;
                    for (int i = 0; i < celdas.size(); i++) {
                        Celda celda = celdas.get(i);
                        double cuerdaCuadrada = posicion.distanciaCuadrada(celda.posicion);
                        if (cuerdaCuadrada >= radioCuerdaCuadrado) continue;
                        double distancia = 2 * RADIO_TIERRA_M * Math.asin(
                                Math.min(1, Math.sqrt(cuerdaCuadrada) / (2 * RADIO_TIERRA_M)));
                        if (distancia < parametros.radioM) consulta.incluir(distancia, celda.valor);
                    }
                }
            }
        }
        return consulta.resultado();
    }

    private static Map<Clave, Acumulador> agrupar(List<Muestra> muestras, double ladoCeldaM) {
        List<Muestra> validas = new ArrayList<>();
        if (muestras != null) {
            for (Muestra muestra : muestras) {
                if (muestra == null || muestra.latitud == null || muestra.longitud == null
                        || muestra.valor == null || !Double.isFinite(muestra.valor)
                        || !coordenadasValidas(muestra.latitud, muestra.longitud)) continue;
                double latitud = muestra.latitud == 0 ? 0 : muestra.latitud;
                validas.add(new Muestra(latitud, normalizarLongitud(latitud, muestra.longitud), muestra.valor));
            }
        }
        validas.sort(Comparator.comparingDouble((Muestra muestra) -> muestra.latitud)
                .thenComparingDouble(muestra -> muestra.longitud)
                .thenComparingDouble(muestra -> muestra.valor));

        // Cada muestra cuenta en la media de su posición. La API no permite identificar reenvíos.
        // Cada posición cuenta una vez en la celda, y cada celda aporta un solo representante.
        Map<Clave, Acumulador> celdas = new LinkedHashMap<>();
        int i = 0;
        while (i < validas.size()) {
            Muestra primera = validas.get(i++);
            double latitud = primera.latitud;
            double longitud = primera.longitud;
            double media = primera.valor;
            int cantidad = 1;
            while (i < validas.size()) {
                Muestra siguiente = validas.get(i);
                if (siguiente.latitud != latitud || siguiente.longitud != longitud) break;
                media = mezclar(media, siguiente.valor, 1.0 / ++cantidad);
                i++;
            }
            Posicion posicion = Posicion.desde(latitud, longitud);
            celdas.computeIfAbsent(Clave.en(posicion, ladoCeldaM), clave -> new Acumulador())
                    .incluir(posicion, media);
        }
        return celdas;
    }

    private static boolean coordenadasValidas(double latitud, double longitud) {
        return latitud >= -90 && latitud <= 90 && longitud >= -180 && longitud <= 180;
    }

    private static double normalizarLongitud(double latitud, double longitud) {
        if (Math.abs(latitud) == 90 || longitud == 0) return 0;
        return longitud == 180 ? -180 : longitud;
    }

    private static double mezclar(double primero, double segundo, double fraccion) {
        if (fraccion == 1) return segundo;
        double diferencia = segundo - primero;
        double media = Double.isFinite(diferencia)
                ? primero + diferencia * fraccion
                : primero * (1 - fraccion) + segundo * fraccion;
        return Math.max(Math.min(primero, segundo), Math.min(Math.max(primero, segundo), media));
    }

    private final class Consulta {
        private final double[] cercanas;
        private double pesoTotal;
        private double media;

        Consulta(int minCeldas) {
            cercanas = new double[minCeldas];
            Arrays.fill(cercanas, Double.POSITIVE_INFINITY);
        }

        void incluir(double distancia, double valor) {
            double referencia = cercanas[0];
            for (int i = 0; i < cercanas.length; i++) {
                if (distancia < cercanas[i]) {
                    System.arraycopy(cercanas, i, cercanas, i + 1, cercanas.length - i - 1);
                    cercanas[i] = distancia;
                    break;
                }
            }
            // Normalizar respecto de la celda más cercana evita perder todos los pesos con sigma pequeño.
            if (distancia < referencia && pesoTotal > 0) {
                pesoTotal *= gaussRelativa(referencia, distancia);
            }
            double peso = gaussRelativa(distancia, cercanas[0]) * atenuacion(distancia);
            if (peso > 0) {
                pesoTotal += peso;
                media = mezclar(media, valor, peso / pesoTotal);
            }
        }

        private double gaussRelativa(double distancia, double referencia) {
            double sigma = parametros.sigmaM;
            return distancia == referencia ? 1
                    : Math.exp(-0.5 * ((distancia - referencia) / sigma) * ((distancia + referencia) / sigma));
        }

        private double atenuacion(double distancia) {
            double t = Math.max(0, Math.min(1, (parametros.radioM - distancia) / parametros.anchoBordeM));
            return t * t * (3 - 2 * t);
        }

        Resultado resultado() {
            double opacidad = atenuacion(cercanas[cercanas.length - 1]);
            return opacidad > 0 ? new Resultado(media, opacidad) : Resultado.SIN_DATOS;
        }
    }

    // Cuadrícula cartesiana geocéntrica en metros, fija para todas las instantáneas y niveles de zoom.
    private static final class Posicion {
        final double x;
        final double y;
        final double z;

        Posicion(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        static Posicion desde(double latitud, double longitud) {
            double phi = Math.toRadians(latitud);
            double lambda = Math.toRadians(longitud);
            double proyeccion = RADIO_TIERRA_M * Math.cos(phi);
            return new Posicion(proyeccion * Math.cos(lambda), proyeccion * Math.sin(lambda),
                    RADIO_TIERRA_M * Math.sin(phi));
        }

        Posicion desplazar(double metros) {
            return new Posicion(x + metros, y + metros, z + metros);
        }

        double distanciaCuadrada(Posicion otra) {
            double dx = x - otra.x;
            double dy = y - otra.y;
            double dz = z - otra.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private static final class Clave {
        final long x;
        final long y;
        final long z;

        Clave(long x, long y, long z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        static Clave en(Posicion posicion, double ladoM) {
            return new Clave((long) Math.floor(posicion.x / ladoM),
                    (long) Math.floor(posicion.y / ladoM), (long) Math.floor(posicion.z / ladoM));
        }

        @Override public boolean equals(Object otro) {
            if (!(otro instanceof Clave)) return false;
            Clave clave = (Clave) otro;
            return x == clave.x && y == clave.y && z == clave.z;
        }

        @Override public int hashCode() {
            int hash = Long.hashCode(x);
            hash = 31 * hash + Long.hashCode(y);
            return 31 * hash + Long.hashCode(z);
        }
    }

    private static final class Acumulador {
        private double x;
        private double y;
        private double z;
        private double valor;
        private int posiciones;

        void incluir(Posicion posicion, double media) {
            x += posicion.x;
            y += posicion.y;
            z += posicion.z;
            valor = mezclar(valor, media, 1.0 / ++posiciones);
        }

        Celda representante() {
            double escala = RADIO_TIERRA_M / Math.sqrt(x * x + y * y + z * z);
            return new Celda(new Posicion(x * escala, y * escala, z * escala), valor);
        }
    }

    private static final class Celda {
        final Posicion posicion;
        final double valor;

        Celda(Posicion posicion, double valor) {
            this.posicion = posicion;
            this.valor = valor;
        }
    }
}
