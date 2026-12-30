package com.nodia.respira.ui.mapa;

import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.MapaCalor;

import java.util.ArrayList;
import java.util.List;

/** Solo recibe minutos públicos. Las coordenadas de las teselas son globales (Web Mercator). */
final class CampoCalor {
    private final InterpoladorCalor interpolador;
    private final EscalaCalor escala;
    private double sur = 90, norte = -90, oeste = 180, este = -180;

    CampoCalor(MapaCalor mapa, EscalaCalor escala) {
        this.escala = escala;
        List<InterpoladorCalor.Muestra> muestras = new ArrayList<>();
        for (MapaCalor.Celda punto : mapa.celdas) {
            Double valor = valorPublico(punto, escala.magnitud, mapa.simulado);
            if (valor == null || !Double.isFinite(valor) || !Double.isFinite(punto.lat)
                    || !Double.isFinite(punto.lng)) continue;
            muestras.add(new InterpoladorCalor.Muestra(punto.lat, punto.lng, valor));
            sur = Math.min(sur, punto.lat);
            norte = Math.max(norte, punto.lat);
            oeste = Math.min(oeste, punto.lng);
            este = Math.max(este, punto.lng);
        }
        interpolador = new InterpoladorCalor(muestras);
    }

    static Double valorPublico(MapaCalor.Celda punto, Magnitud magnitud, boolean incluyeSimulados) {
        if (magnitud == null) return null;
        // Logica::mapaCalor separa los minutos simulados. Solo esos pueden contener estos gases.
        if (magnitud == Magnitud.RUIDO && (!incluyeSimulados ||
                (punto.no2 == null && punto.so2 == null && punto.co == null))) return null;
        return punto.valor(magnitud);
    }

    boolean intersecta(int x, int y, int zoom) {
        double mundo = Math.scalb(1.0, zoom);
        double margen = (InterpoladorCalor.PARAMETROS_INICIALES.radioM
                + 2 * InterpoladorCalor.PARAMETROS_INICIALES.ladoCeldaM) / 110000;
        double margenLng = margen / Math.cos(Math.toRadians(Math.max(Math.abs(sur), Math.abs(norte)) + margen));
        return latitud(y / mundo) >= sur - margen && latitud((y + 1) / mundo) <= norte + margen
                && longitud(x / mundo) <= este + margenLng && longitud((x + 1) / mundo) >= oeste - margenLng;
    }

    static double latitud(double y) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y))));
    }

    static double longitud(double x) {
        return x * 360 - 180;
    }

    int pixel(double latitud, double longitud) {
        InterpoladorCalor.Resultado r = interpolador.consultar(latitud, longitud);
        if (!r.tieneDatos()) return 0;
        return (int) Math.round(160 * r.opacidad) << 24 | (escala.color(r.valor) & 0xffffff);
    }
}
