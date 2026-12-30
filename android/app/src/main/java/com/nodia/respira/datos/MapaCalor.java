package com.nodia.respira.datos;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// ==============================================================
// MapaCalor: un punto por minuto de los recorridos terminados de las
// últimas horas, con un círculo de unos 20 m (GET /mapa-calor). Es la misma respuesta que pinta la web, con la
// misma escala de color, para que app y web enseñen lo mismo.
// ==============================================================
public final class MapaCalor {
    public static final int RADIO_M = 20;
    public static final MapaCalor VACIO = new MapaCalor(24, false, Collections.emptyList());

    public static final class Celda {
        public final double lat, lng;
        public final Double o3, temp, ruido, no2, so2, co;
        public final int n;

        public Celda(double lat, double lng, Double o3, Double temp, Double ruido, int n) {
            this(lat, lng, o3, temp, ruido, null, null, null, n);
        }

        public Celda(double lat, double lng, Double o3, Double temp, Double ruido,
                     Double no2, Double so2, Double co, int n) {
            this.lat = lat;
            this.lng = lng;
            this.o3 = o3;
            this.temp = temp;
            this.ruido = ruido;
            this.no2 = no2;
            this.so2 = so2;
            this.co = co;
            this.n = n;
        }

        public Double valor(Magnitud m) {
            switch (m) {
                case O3: return o3;
                case TEMP: return temp;
                case RUIDO: return ruido;
                case NO2: return no2;
                case SO2: return so2;
                default: return co;
            }
        }
    }

    public final int horas;
    public final boolean simulado;
    public final List<Celda> celdas;

    public MapaCalor(int horas, boolean simulado, List<Celda> celdas) {
        this.horas = horas;
        this.simulado = simulado;
        this.celdas = Collections.unmodifiableList(celdas);
    }

    // La API puede repetir el mismo lote en varios refrescos consecutivos.
    boolean mismosDatos(MapaCalor otro) {
        if (horas != otro.horas || simulado != otro.simulado || celdas.size() != otro.celdas.size()) return false;
        for (int i = 0; i < celdas.size(); i++) {
            Celda a = celdas.get(i);
            Celda b = otro.celdas.get(i);
            if (a.lat != b.lat || a.lng != b.lng || a.n != b.n
                    || !java.util.Objects.equals(a.temp, b.temp) || !java.util.Objects.equals(a.o3, b.o3)
                    || !java.util.Objects.equals(a.ruido, b.ruido) || !java.util.Objects.equals(a.no2, b.no2)
                    || !java.util.Objects.equals(a.so2, b.so2) || !java.util.Objects.equals(a.co, b.co)) return false;
        }
        return true;
    }

    // --------------------------------------------------------------
    // json: Text --> deJSON() --> MapaCalor | ErrorDatos
    // --------------------------------------------------------------
    public static MapaCalor deJSON(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        JSONArray a = o.getJSONArray("celdas");
        List<Celda> celdas = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.getJSONObject(i);
            celdas.add(new Celda(c.getDouble("lat"), c.getDouble("lng"), numero(c, "o3"), numero(c, "temp"),
                    numero(c, "ruido"), numero(c, "no2"), numero(c, "so2"), numero(c, "co"), c.optInt("n")));
        }
        return new MapaCalor(o.optInt("horas", 24), o.optBoolean("simulado"), celdas);
    }

    private static Double numero(JSONObject o, String k) {
        return !o.has(k) || o.isNull(k) ? null : o.optDouble(k);
    }

    // --------------------------------------------------------------
    // # Igual que posEscala() de web/js/mapa-google.js:
    // # Bajo 0–0,35 (verde) · Medio 0,7–1,3 (ámbar) · Alto 1,6–2 (rojo).
    // # Sin magnitud (null) = «General»: media de las tres del nodo (los gases simulados no cuentan).
    // celda: Celda, m: Magnitud | Ausente --> posicion() --> R | Ausente
    // --------------------------------------------------------------
    public static Double posicion(Celda celda, Magnitud m) {
        if (m != null) return posicion(m, celda.valor(m));
        double suma = 0;
        int n = 0;
        for (Magnitud x : Magnitud.delNodo()) {
            Double p = posicion(x, celda.valor(x));
            if (p != null) {
                suma += p;
                n++;
            }
        }
        return n == 0 ? null : suma / n;
    }

    static Double posicion(Magnitud m, Double v) {
        if (v == null) return null;
        double lo = m.limiteMedio, hi = m.limiteAlto;
        if (v < lo) return 0.35 * limitar((v - lo / 2) / (lo / 2));
        if (v < hi) return 0.7 + 0.6 * (v - lo) / (hi - lo);
        return 1.6 + 0.4 * limitar((v - hi) / (hi - lo));
    }

    private static double limitar(double x) {
        return Math.max(0, Math.min(1, x));
    }

    // --------------------------------------------------------------
    // # Mezcla bajo→medio (0–1) y medio→alto (1–2), en ARGB sin alfa.
    // t: R, bajo: Z, medio: Z, alto: Z --> color() --> Z
    // --------------------------------------------------------------
    public static int color(double t, int bajo, int medio, int alto) {
        int a = t <= 1 ? bajo : medio, b = t <= 1 ? medio : alto;
        double f = t <= 1 ? t : t - 1;
        int r = mezcla(a >> 16, b >> 16, f), g = mezcla(a >> 8, b >> 8, f), bl = mezcla(a, b, f);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private static int mezcla(int a, int b, double f) {
        a &= 255;
        b &= 255;
        return (int) Math.round(a + (b - a) * f);
    }

    // --------------------------------------------------------------
    // # La celda más cercana al punto, si está dentro de su círculo (como en la web).
    // lat: R, lng: R, m: Magnitud | Ausente --> cercana() --> Celda | Ausente
    // --------------------------------------------------------------
    public Celda cercana(double lat, double lng, Magnitud m) {
        double k = Math.cos(Math.toRadians(lat)), dMin = RADIO_M * 1.3;
        Celda mejor = null;
        for (Celda c : celdas) {
            double d = Math.hypot((c.lat - lat) * 111320, (c.lng - lng) * 111320 * k);
            if (d < dMin && posicion(c, m) != null) {
                dMin = d;
                mejor = c;
            }
        }
        return mejor;
    }
}
