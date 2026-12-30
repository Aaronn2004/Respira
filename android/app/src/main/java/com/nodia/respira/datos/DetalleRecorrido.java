package com.nodia.respira.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

// Las lecturas se conservan sin agrupar para no perder un máximo entre dos puntos del mapa.
public final class DetalleRecorrido {
    public final ResumenRecorrido resumen;
    public final SerieMedida temperatura = new SerieMedida();
    public boolean simulada;

    public static final class Lectura {
        public final long momento;
        public final double valor;
        public final String zona;
        public final double lat, lng;
        public final boolean simulada;

        private Lectura(JSONObject o) throws JSONException {
            momento = o.getLong("momento");
            valor = o.getDouble("valor");
            zona = o.optString("zona", "");
            lat = o.optDouble("lat");
            lng = o.optDouble("lng");
            simulada = "simulado".equals(o.optString("origen"));
        }
    }

    public static final class SerieMedida {
        private static final long VECINDAD_MS = 2 * 60_000L;
        private static final double SALTO_MINIMO = 8;
        private static final double DIFERENCIA_MAXIMA_VECINAS = 2;

        public final Magnitud magnitud = Magnitud.TEMP;
        public final List<Lectura> lecturas = new ArrayList<>();
        public final List<Lectura> picos = new ArrayList<>();
        public double media;
        public int bajas, medias, altas;
        private double suma;
        public double maximo = Double.NEGATIVE_INFINITY;
        public double minimo = Double.POSITIVE_INFINITY;
        private boolean enAlto;

        public boolean hayHueco(Lectura siguiente, Lectura anterior) {
            return siguiente.momento - anterior.momento > 15 * 60_000L;
        }

        // Solo modula el aviso. La lectura sigue contando en la media, el máximo y la gráfica.
        public boolean picoAislado() {
            if (altas != 1 || lecturas.size() < 3) return false;
            Lectura pico = picos.get(0);
            int i = lecturas.indexOf(pico);
            if (i <= 0 || i == lecturas.size() - 1) return false;
            Lectura antes = lecturas.get(i - 1);
            Lectura despues = lecturas.get(i + 1);
            long subida = pico.momento - antes.momento;
            long bajada = despues.momento - pico.momento;
            return subida > 0 && subida <= VECINDAD_MS && bajada > 0 && bajada <= VECINDAD_MS
                    && Math.abs(antes.valor - despues.valor) <= DIFERENCIA_MAXIMA_VECINAS
                    && pico.valor - Math.max(antes.valor, despues.valor) >= SALTO_MINIMO;
        }

        private void agregar(Lectura lectura) {
            int n = lecturas.size();
            if (n > 0 && hayHueco(lectura, lecturas.get(n - 1))) enAlto = false;
            lecturas.add(lectura);
            suma += lectura.valor;
            media = suma / lecturas.size();
            maximo = Math.max(maximo, lectura.valor);
            minimo = Math.min(minimo, lectura.valor);

            // Un pico por episodio de nivel alto, con la ubicación de su máximo.
            Nivel nivel = magnitud.nivel(lectura.valor);
            if (nivel != Nivel.ALTO) {
                if (nivel == Nivel.BAJO) bajas++;
                else medias++;
                enAlto = false;
                return;
            }
            altas++;
            if (!enAlto) {
                picos.add(lectura);
                enAlto = true;
            } else if (lectura.valor > picos.get(picos.size() - 1).valor) {
                picos.set(picos.size() - 1, lectura);
            }
        }
    }

    private DetalleRecorrido(ResumenRecorrido resumen) {
        this.resumen = resumen;
    }

    public static DetalleRecorrido deJSON(JSONObject o) throws JSONException {
        DetalleRecorrido detalle = new DetalleRecorrido(ResumenRecorrido.deJSON(o));
        JSONArray datos = o.getJSONArray("mediciones");
        for (int i = 0; i < datos.length(); i++) {
            JSONObject dato = datos.getJSONObject(i);
            if (!Magnitud.TEMP.id.equals(dato.getString("tipo"))) continue;
            Lectura lectura = new Lectura(dato);
            if (!Double.isFinite(lectura.valor)) continue;
            detalle.simulada |= lectura.simulada;
            detalle.temperatura.agregar(lectura);
        }
        return detalle;
    }
}
