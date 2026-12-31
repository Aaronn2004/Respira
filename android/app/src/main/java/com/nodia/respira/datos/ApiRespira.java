package com.nodia.respira.datos;

import com.nodia.respira.BuildConfig;
import com.nodia.respira.ble.PeticionarioREST;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.net.URI;

// # Ausente representa la ausencia lógica (null en el código).
// # ValorJson = Ausente | B | R | Text | [ValorJson] | Map[Text, ValorJson].
// # ObjetoJson = Map[Text, ValorJson].
// # ErrorApi = { codigo: Z, codigoNegocio: Text | Ausente, mensaje: Text, campos: Map[Text, Text] }.
// # T representa el tipo lógico de resultado acordado por quien llama.
// # ErrorDatos = { detalle: Text }; fallo al leer o interpretar datos.

// ==============================================================
// ApiRespira: cliente de la API de Respira (servidor/api/index.php).
//   - Zonas y series de las gráficas (públicas).
//   - Todo lo de la cuenta (sesión, puntos, canjes, percepciones,
//     sensor prestado), con el token de la sesión.
// Las respuestas llegan en un hilo aparte: quien llama las pasa al
// hilo principal (Repositorio lo hace).
// ==============================================================
public class ApiRespira {

    public interface Listo<T> {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + datos: T
        //       -->
        //     ok() -->
        // --------------------------------------------------------------
        void ok(T datos);
    }

    public interface Fallo {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + detalle: Text
        //       -->
        //     error() -->
        // --------------------------------------------------------------
        void error(String detalle);
    }

    // Error de la API ya traducido: mensaje para enseñar y, si los hay,
    // los errores de cada campo del formulario
    public static class Error {
        public final int codigo;            // HTTP; -1 = sin conexión
        public final String codigoNegocio;
        public final String mensaje;
        public final Map<String, String> campos;
        public final Integer quedan;        // intentos de inicio de sesión que quedan
        public final long hasta;

        // --------------------------------------------------------------
        // - codigo: Z, mensaje: Text, campos: Map[Text, Text], quedan: Z | Ausente, hasta: Z, codigoNegocio: Text | Ausente
        //       -->
        //     Error() -->
        // --------------------------------------------------------------
        Error(int codigo, String mensaje, Map<String, String> campos, Integer quedan, long hasta, String codigoNegocio) {
            this.hasta = hasta;
            this.codigo = codigo;
            this.codigoNegocio = codigoNegocio;
            this.mensaje = mensaje;
            this.campos = campos;
            this.quedan = quedan;
        }

        public boolean correoPendiente() {
            return codigo == 403 && "CORREO_PENDIENTE".equals(codigoNegocio);
        }
    }

    public interface Respuesta {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + cuerpo: Text
        //       -->
        //     ok() -->
        // --------------------------------------------------------------
        void ok(String cuerpo);

        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + e: ErrorApi
        //       -->
        //     error() -->
        // --------------------------------------------------------------
        void error(Error e);
    }

    public static final String SIN_CONEXION = "Sin conexión con el servidor. Comprueba que tienes internet e inténtalo de nuevo.";

    private final String base;
    private final PeticionarioREST peticionario = new PeticionarioREST();

    // --------------------------------------------------------------
    // +
    //     ApiRespira() -->
    // --------------------------------------------------------------
    public ApiRespira() {
        this(BuildConfig.URL_SERVIDOR);
    }

    ApiRespira(String u) {
        base = u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    /** El servidor recibe únicamente el correo y responde sin identificar la cuenta. */
    public void solicitarRecuperacion(String email, Listo<ResultadoRecuperacion> hecho) {
        if (!destinoRecuperacionValido(base, BuildConfig.DEBUG)) {
            hecho.ok(ResultadoRecuperacion.deHttp(503, false, null, 0));
            return;
        }
        String cuerpo = "{\"email\":" + JSONObject.quote(email) + "}";
        peticionario.postPublico(base + "/recuperaciones", cuerpo, (codigo, texto, retryAfter) -> {
            boolean errorCorreo = codigo == 400 && error(codigo, texto).campos.containsKey("email");
            hecho.ok(ResultadoRecuperacion.deHttp(codigo, errorCorreo, retryAfter, System.currentTimeMillis()));
        });
    }

    static boolean destinoRecuperacionValido(String destino, boolean debug) {
        try {
            URI uri = URI.create(destino);
            String host = uri.getHost();
            if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return false;
            }
            return "https".equalsIgnoreCase(uri.getScheme())
                    || (debug && "http".equalsIgnoreCase(uri.getScheme()) && "127.0.0.1".equals(host));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // --------------------------------------------------------------
    // # El resultado lógico llega de forma asíncrona en el hilo de red.
    // # effects: accede a la red; entrega el resultado de forma asíncrona.
    // + metodo: Text, ruta: Text, cuerpo: ObjetoJson | Ausente, token: Text | Ausente
    //       -->
    //     pedir() <--
    //       <--
    //   Text | ErrorApi
    // --------------------------------------------------------------
    public void pedir(String metodo, String ruta, JSONObject cuerpo, String token, Respuesta r) {
        peticionario.hacerPeticionREST(metodo, base + ruta, cuerpo == null ? null : cuerpo.toString(), token,
                (codigo, texto) -> {
                    if (codigo >= 200 && codigo < 300) {
                        r.ok(texto);
                    } else {
                        r.error(error(codigo, texto));
                    }
                });
    }

    /** Operaciones públicas que llevan credenciales, sin redirecciones ni sesión previa. */
    void postAcceso(String ruta, JSONObject cuerpo, int esperado, Respuesta respuesta) {
        if (!destinoRecuperacionValido(base, BuildConfig.DEBUG)) {
            respuesta.error(error(503, ""));
            return;
        }
        peticionario.postPublico(base + ruta, cuerpo.toString(), (codigo, texto, retryAfter) -> {
            if (codigo == esperado) respuesta.ok(texto);
            else if (codigo >= 200 && codigo < 300) respuesta.error(errorContrato());
            else respuesta.error(error(codigo, texto));
        });
    }

    static Error errorContrato() {
        return new Error(500, "El servidor no es compatible con esta versión de Respira. "
                + "Contacta con el equipo de Respira antes de repetir la solicitud.",
                java.util.Collections.emptyMap(), null, 0, null);
    }

    // --------------------------------------------------------------
    // - codigo: Z, cuerpo: Text
    //       -->
    //     error() --x
    //       <--
    //   ErrorApi
    // --------------------------------------------------------------
    static Error error(int codigo, String cuerpo) {
        if (codigo == -1 || codigo == -2) {
            String mensaje = codigo == -1 ? SIN_CONEXION
                    : "La respuesta ha tardado demasiado. Comprueba el correo antes de volver a intentarlo.";
            return new Error(codigo, mensaje, new HashMap<>(), null, 0, null);
        }
        Map<String, String> campos = new HashMap<>();
        String mensaje = "El servidor ha respondido con un error (" + codigo + "). Inténtalo más tarde.";
        Integer quedan = null;
        String codigoNegocio = null;
        long hasta = 0;
        try {
            JSONObject o = new JSONObject(cuerpo);
            Object negocio = o.opt("codigo");
            if (negocio instanceof String) codigoNegocio = (String) negocio;
            hasta = momento(o, "hasta");
            if (o.has("error")) {
                mensaje = o.getString("error");
            }
            JSONObject e = o.optJSONObject("errores");
            if (e != null) {
                Iterator<String> k = e.keys();
                while (k.hasNext()) {
                    String c = k.next();
                    campos.put(c, e.getString(c));
                }
            }
            if (o.has("campo") && !o.isNull("campo")) {
                campos.put(o.getString("campo"), mensaje);
            }
            if (o.has("quedan") && !o.isNull("quedan")) {
                quedan = o.getInt("quedan");
            }
        } catch (Exception ignorada) {
            // respuesta que no es JSON (p. ej. una página de error del hosting)
        }
        return new Error(codigo, mensaje, campos, quedan, hasta, codigoNegocio);
    }

    // --------------------------------------------------------------
    // # El resultado lógico llega de forma asíncrona en el hilo de red.
    // # effects: accede a la red; entrega el resultado de forma asíncrona.
    // +
    //     obtenerZonas() <--
    //       <--
    //   [Zona] | ErrorDatos
    // --------------------------------------------------------------
    public void obtenerZonas(Listo<List<Zona>> listo, Fallo fallo) {
        peticionario.hacerPeticionREST("GET", base + "/zonas", null, (codigo, cuerpo) -> {
            if (codigo != 200) {
                fallo.error(codigo + " " + cuerpo);
                return;
            }
            try {
                listo.ok(zonasDeJSON(cuerpo));
            } catch (Exception e) {
                fallo.error("Respuesta no válida: " + e);
            }
        });
    }

    // --------------------------------------------------------------
    // # Los barrios preceden a los parques para que estos se dibujen encima.
    // - json: Text
    //       -->
    //     zonasDeJSON() --x
    //       <--
    //   [Zona] | ErrorDatos
    // --------------------------------------------------------------
    static List<Zona> zonasDeJSON(String json) throws Exception {
        JSONArray a = new JSONArray(json);
        List<Zona> barrios = new ArrayList<>(), parques = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            List<double[]> contorno = anilloDeJSON(o.getJSONArray("poligono"));
            Zona z = new Zona(o.getString("id"), o.getString("tipo"), o.getString("nombre"), contorno,
                    o.isNull("hace_min") ? null : o.getInt("hace_min"), o.optInt("n", 0),
                    numero(o, "o3"), numero(o, "temp"), numero(o, "ruido"));
            z.conSimulado(o.optBoolean("simulado"));
            JSONArray poligonos = o.optJSONArray("poligonos");
            if (poligonos != null) {
                List<List<List<double[]>>> contornos = new ArrayList<>();
                for (int j = 0; j < poligonos.length(); j++) {
                    JSONArray poligono = poligonos.getJSONArray(j);
                    List<List<double[]>> anillos = new ArrayList<>();
                    for (int k = 0; k < poligono.length(); k++) {
                        anillos.add(anilloDeJSON(poligono.getJSONArray(k)));
                    }
                    if (!anillos.isEmpty()) contornos.add(anillos);
                }
                z.conContornos(contornos);
            }
            JSONObject detalle = o.optJSONObject("detalle");
            if (detalle != null) {
                for (Magnitud m : Magnitud.values()) {
                    JSONObject d = detalle.optJSONObject(m.id);
                    if (d == null) continue;
                    String estado = d.optString("estado", Reglas.ESTADO_SIN_DATOS);
                    if ("reciente".equals(estado)) estado = Reglas.ESTADO_OK;
                    z.conDato(m, new Zona.Dato(numero(d, "valor"), estado, momento(d, "momento"),
                            d.isNull("origen") ? "" : d.optString("origen")));
                }
            }
            JSONObject m24 = o.optJSONObject("media_24h");
            if (m24 != null) {
                for (Magnitud m : Magnitud.values()) {
                    z.conMedia24h(m, numero(m24, m.id));
                }
            }
            JSONArray e = o.optJSONArray("etiqueta");
            if (e != null && e.length() == 2) {
                z.conEtiquetaEn(new double[]{e.getDouble(0), e.getDouble(1)});
            }
            (z.esParque() ? parques : barrios).add(z);
        }
        barrios.addAll(parques);
        return barrios;
    }

    // --------------------------------------------------------------
    // # Cada posición mantiene el orden de Android [latitud, longitud].
    // - p: [ValorJson]
    //       -->
    //     anilloDeJSON() --x
    //       <--
    //   [[R]] | ErrorDatos
    // --------------------------------------------------------------
    private static List<double[]> anilloDeJSON(JSONArray p) throws Exception {
        List<double[]> anillo = new ArrayList<>();
        for (int i = 0; i < p.length(); i++) {
            JSONArray punto = p.getJSONArray(i);
            anillo.add(new double[]{punto.getDouble(0), punto.getDouble(1)});
        }
        return anillo;
    }

    // --------------------------------------------------------------
    // # Una fecha inválida se representa con 0.
    // - o: ObjetoJson, k: Text
    //       -->
    //     momento() --x
    //       <--
    //   Z
    // --------------------------------------------------------------
    private static long momento(JSONObject o, String k) {
        try {
            return java.time.Instant.parse(o.optString(k)).toEpochMilli();
        } catch (java.time.format.DateTimeParseException e) {
            return 0;
        }
    }

    // --------------------------------------------------------------
    // - o: ObjetoJson, k: Text
    //       -->
    //     numero() --x
    //       <--
    //   R | Ausente
    // --------------------------------------------------------------
    private static Double numero(JSONObject o, String k) {
        double valor = o.optDouble(k);
        return Double.isFinite(valor) ? valor : null;
    }

    // --------------------------------------------------------------
    // - v: [ValorJson]
    //       -->
    //     numeros() --x
    //       <--
    //   [R | Ausente] | ErrorDatos
    // --------------------------------------------------------------
    private static Double[] numeros(JSONArray v) throws Exception {
        Double[] out = new Double[v.length()];
        for (int i = 0; i < v.length(); i++) {
            out[i] = v.isNull(i) ? null : v.getDouble(i);
        }
        return out;
    }

    // {valores, aprox, eventos: {alertas: [{desde, hasta, max, nivel}], picos: [{momento, valor}]}} --> Serie
    // --------------------------------------------------------------
    // - o: ObjetoJson
    //       -->
    //     serieDeJSON() --x
    //       <--
    //   Serie | ErrorDatos
    // --------------------------------------------------------------
    static Serie serieDeJSON(JSONObject o) throws Exception {
        JSONArray a = o.optJSONArray("aprox");
        Double[] valores = numeros(o.getJSONArray("valores"));
        Double[] aprox = a == null ? null : numeros(a);
        boolean conIntervalo = o.has("desde") || o.has("hasta") || o.has("paso_ms");
        Serie s = conIntervalo
                ? new Serie(valores, aprox,
                        java.time.Instant.parse(o.getString("desde")).toEpochMilli(),
                        java.time.Instant.parse(o.getString("hasta")).toEpochMilli(), o.getLong("paso_ms"))
                : new Serie(valores, aprox);
        JSONArray origen = o.optJSONArray("origen");
        if (origen != null) {
            s.origen = new String[origen.length()];
            for (int i = 0; i < origen.length(); i++) s.origen[i] = origen.isNull(i) ? null : origen.getString(i);
        }
        JSONObject resumen = o.optJSONObject("resumen");
        if (resumen != null) {
            s.conResumen = true;
            s.minimo = numero(resumen, "minimo");
            s.media = numero(resumen, "media");
            s.maximo = numero(resumen, "maximo");
        }
        JSONObject ev = o.optJSONObject("eventos");
        if (ev != null) {
            JSONArray al = ev.getJSONArray("alertas");
            for (int i = 0; i < al.length(); i++) {
                JSONObject x = al.getJSONObject(i);
                s.alertas.add(new Serie.Evento(java.time.Instant.parse(x.getString("desde")).toEpochMilli(),
                        java.time.Instant.parse(x.getString("hasta")).toEpochMilli(), x.getDouble("max"), x.getString("nivel"), x.optString("origen")));
            }
            JSONArray pi = ev.getJSONArray("picos");
            for (int i = 0; i < pi.length(); i++) {
                JSONObject x = pi.getJSONObject(i);
                long t = java.time.Instant.parse(x.getString("momento")).toEpochMilli();
                // el pico es un tramo de la gráfica: de «momento» a «hasta» (servidores antiguos: solo «momento»)
                long fin = x.has("hasta") && !x.isNull("hasta") ? java.time.Instant.parse(x.getString("hasta")).toEpochMilli() : t;
                s.picos.add(new Serie.Evento(t, fin, x.getDouble("valor"), x.optString("nivel"), x.optString("origen")));
            }
            JSONArray av = ev.optJSONArray("avisos");
            for (int i = 0; av != null && i < av.length(); i++) {
                JSONObject x = av.getJSONObject(i);
                long t = momento(x, "momento");
                s.avisos.add(new Serie.Evento(t, t, x.getDouble("valor"), x.optString("nivel"), x.optString("origen")));
            }
        }
        return s;
    }

    // --------------------------------------------------------------
    // # Mismo GET /mapa-calor que usa la web (medias de 24 h en celdas de 22 m).
    // + listo: Listo, fallo: Fallo
    //       -->
    //     obtenerMapaCalor() <--
    //       <--
    //   MapaCalor | ErrorDatos
    // --------------------------------------------------------------
    public void obtenerMapaCalor(Listo<MapaCalor> listo, Fallo fallo) {
        peticionario.hacerPeticionREST("GET", base + "/mapa-calor?horas=24", null, (codigo, cuerpo) -> {
            if (codigo != 200) {
                fallo.error(codigo + " " + cuerpo);
                return;
            }
            try {
                listo.ok(MapaCalor.deJSON(cuerpo));
            } catch (Exception e) {
                fallo.error("Respuesta no válida: " + e);
            }
        });
    }

    // --------------------------------------------------------------
    // # El resultado lógico llega de forma asíncrona en el hilo de red.
    // # effects: accede a la red; entrega el resultado de forma asíncrona.
    // + zona_id: Text, magnitud: Magnitud, periodo: Text
    //       -->
    //     obtenerSerie() <--
    //       <--
    //   Serie | ErrorDatos
    // --------------------------------------------------------------
    public void obtenerSerie(String zonaId, Magnitud magnitud, String periodo, Listo<Serie> listo, Fallo fallo) {
        String url = base + "/zonas/" + zonaId + "/serie?magnitud=" + magnitud.id + "&periodo=" + periodo;
        peticionario.hacerPeticionREST("GET", url, null, (codigo, cuerpo) -> {
            if (codigo != 200) {
                fallo.error(codigo + " " + cuerpo);
                return;
            }
            try {
                listo.ok(serieDeJSON(new JSONObject(cuerpo)));
            } catch (Exception e) {
                fallo.error("Respuesta no válida: " + e);
            }
        });
    }
}
