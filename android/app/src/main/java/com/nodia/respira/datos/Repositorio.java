package com.nodia.respira.datos;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.nodia.respira.ble.EnvioMediciones;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

// # Ausente representa la ausencia lógica (null en el código).
// # ValorJson = Ausente | B | R | Text | [ValorJson] | Map[Text, ValorJson].
// # ObjetoJson = Map[Text, ValorJson].
// # ErrorApi = { codigo: Z, mensaje: Text, campos: Map[Text, Text] }.
// # EntornoAndroid = { aplicacion: Text }; identifica los recursos y servicios de la app.
// # Observador = { identificador: N }; suscripción que recibe cambios del repositorio.
// # Avisador = { identificador: N }; destino de las notificaciones de alerta.
// # T representa el tipo lógico de resultado acordado por quien llama.
// # ErrorDatos = { detalle: Text }; fallo al leer o interpretar datos.

// ==============================================================
// Repositorio: único punto de acceso a los datos de la app.
//
// Todo lo que se comparte vive en el SERVIDOR (API de Respira):
// cuentas y sesión, sensor prestado, puntos, regalos, canjes,
// percepciones y zonas. Aquí se guarda una copia (caché) para que
// la app se abra al momento y se vea algo sin conexión.
//
// Parques seguidos (favoritos) y sus alertas: con sesión se guardan en la
// CUENTA (PUT /yo/seguimiento) y se recuperan en cualquier móvil; sin
// sesión, solo en este móvil, y se suman a la cuenta al iniciar sesión.
// Solo en este móvil: la bienvenida y el recorrido en curso.
//
//   - Las lecturas (usuario(), cuenta(), regalos()…) devuelven la caché.
//   - refrescar() la pone al día y avisa a las pantallas (observar).
//   - Lo que cambia algo en el servidor (iniciar sesión, canjear,
//     publicar…) responde por callback (Hecho) en el hilo principal.
// ==============================================================
public final class Repositorio {

    // ---------- tipos auxiliares ----------
    public static class Cuenta {
        public int puntos;
        public final List<Movimiento> historial = new ArrayList<>();
        public final List<Canje> canjes = new ArrayList<>();
        public int hoyMin, hoyMinParque, hoyDescartados, hoyPuntos;
        public ResumenRecorrido hoyRecorrido;   // distancia, duración… de hoy (null si no hay)
        // reglas de hoy (para el texto «Cómo se ganan»)
        public int minPorPunto = 5, multParque = 2, maxDia = 100;
    }

    // Resultado de una operación con el servidor (llega en el hilo principal)
    public interface Hecho<T> {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + resultado: T
        //       -->
        //     ok() -->
        // --------------------------------------------------------------
        void ok(T resultado);

        // mensaje para enseñar; campos = errores de cada campo del formulario
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + mensaje: Text, campos: Map[Text, Text]
        //       -->
        //     error() -->
        // --------------------------------------------------------------
        void error(String mensaje, Map<String, String> campos);
    }

    // Lo usa RespiraApp para enseñar la notificación de una alerta
    public interface AvisoDeAlerta {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + alerta: Alerta, zona: Zona
        //       -->
        //     avisar() -->
        //       <--
        //   B
        // --------------------------------------------------------------
        boolean avisar(Alerta alerta, Zona zona);
    }

    public static final int MAX_PERCEPCIONES_HORA = 3;
    private static final String PREFS = "respira";
    private static final String CLAVE = "estado_v2";
    private static final String CLAVE_V1 = "estado_v1";
    private static final long REFRESCO_MIN_MS = 30_000;
    private static final java.time.format.DateTimeFormatter INSTANTE = new java.time.format.DateTimeFormatterBuilder().appendInstant(3).toFormatter();
    private static final long ALERTA_CADA_MS = 3_600_000;   // una misma alerta, como mucho cada hora
    private static Repositorio instancia;

    private final SharedPreferences prefs;
    private final Context contexto;
    private final List<JSONObject> avisosPendientes = new ArrayList<>();
    private boolean enviandoAvisos;
    private final Handler hiloPrincipal = new Handler(Looper.getMainLooper());
    private final Map<String, Long> esperaVerificacion = new HashMap<>();
    private final List<Runnable> observadores = new ArrayList<>();
    private final ApiRespira api = new ApiRespira();

    // Los contornos costeros permanecen estables; la API aporta sus mediciones por id.
    private final List<Zona> zonas = new ArrayList<>(DatosDemo.zonas());
    private MapaCalor calor = MapaCalor.VACIO;   // GET /mapa-calor, el mismo que pinta la web
    private boolean datosReales = false;

    // ---------- copia de lo del servidor ----------
    private String token;
    private Usuario usuario;
    private Cuenta cuenta;
    private String sensorPrestado;            // código del préstamo en curso (o null)
    private long prestamoHasta;               // fecha límite para devolverlo (ms; 0 = sin préstamo)
    private final List<Regalo> regalos = new ArrayList<>();
    private final List<Percepcion> percepciones = new ArrayList<>();
    private final List<Percepcion> mias = new ArrayList<>();
    private long ultimoRefresco;

    // ---------- seguimiento (en la cuenta si hay sesión) ----------
    private boolean seguimientoEnCurso;
    private long revisionSeguimiento;
    private Hecho<Boolean> resultadoAlerta;
    private boolean seguimientoPendiente;   // cambios aún sin subir a la cuenta
    private boolean fusionarSeguimiento;    // recién iniciada la sesión: sumar lo del móvil a la cuenta
    private final Set<String> favoritos = new LinkedHashSet<>();
    private final Map<String, Alerta> alertas = new LinkedHashMap<>();
    private final Map<String, Long> alertaAvisada = new HashMap<>();
    private boolean onboardingVisto;
    private boolean huellaActiva;           // pedir la huella al abrir la app (solo en este móvil)
    private boolean huellaPreguntada;       // ya se ofreció activarla con esta sesión
    private Recorrido recorrido;
    private AvisoDeAlerta avisoDeAlerta;

    // --------------------------------------------------------------
    // # effects: actualiza la caché persistente.
    // + contexto: EntornoAndroid
    //       -->
    //     obtener() --x
    //       <--
    //   Repositorio
    // --------------------------------------------------------------
    public static synchronized Repositorio obtener(Context contexto) {
        if (instancia == null) {
            instancia = new Repositorio(contexto.getApplicationContext());
        }
        return instancia;
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales.
    // - contexto: EntornoAndroid
    //       -->
    //     Repositorio() -->
    // --------------------------------------------------------------
    private Repositorio(Context contexto) {
        this.contexto = contexto.getApplicationContext();
        zonas.forEach(z -> z.conSimulado(true));
        prefs = contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = prefs.getString(CLAVE, null);
        try {
            if (json != null) {
                cargar(new JSONObject(json));
            } else if (prefs.getString(CLAVE_V1, null) != null) {
                cargarV1(new JSONObject(prefs.getString(CLAVE_V1, "{}")));
            }
        } catch (JSONException e) {
            Log.w("Respira", "Datos guardados no válidos: se empieza de cero", e);
        }
    }

    // ==============================================================
    // Observadores: las pantallas se refrescan cuando cambia algo
    // ==============================================================
    // --------------------------------------------------------------
    // # effects: registra o retira una suscripción.
    // + r: Observador
    //       -->
    //     observar() -->
    // --------------------------------------------------------------
    public synchronized void observar(Runnable r) {
        observadores.add(r);
    }

    // --------------------------------------------------------------
    // # effects: registra o retira una suscripción.
    // + r: Observador
    //       -->
    //     dejarDeObservar() -->
    // --------------------------------------------------------------
    public synchronized void dejarDeObservar(Runnable r) {
        observadores.remove(r);
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // -
    //     cambio() -->
    // --------------------------------------------------------------
    private void cambio() {
        guardar();
        TrabajoAlertas.programar(contexto, necesitaTrabajoAlertas());
        final List<Runnable> copia;
        synchronized (this) {
            copia = new ArrayList<>(observadores);
        }
        hiloPrincipal.post(() -> {
            for (Runnable r : copia) {
                r.run();
            }
        });
    }

    // --------------------------------------------------------------
    // # effects: registra o retira una suscripción.
    // + a: Avisador
    //       -->
    //     alAvisarDeAlerta() -->
    // --------------------------------------------------------------
    public void alAvisarDeAlerta(AvisoDeAlerta a) {
        avisoDeAlerta = a;
    }

    // ==============================================================
    // Zonas, favoritos y alertas
    // ==============================================================
    // --------------------------------------------------------------
    // +
    //     zonas() <--
    //       <--
    //   [Zona]
    // --------------------------------------------------------------
    public synchronized MapaCalor calor() {
        return calor;
    }

    // --------------------------------------------------------------
    // # Un fallo conserva el último mapa recibido (no se inventan datos).
    // # effects: consulta la API; notifica en el hilo principal.
    // --------------------------------------------------------------
    private long solicitudCalor;

    private void actualizarCalor() {
        // Las actualizaciones de zonas y estos callbacks se entregan en el hilo principal.
        long solicitud = ++solicitudCalor;
        api.obtenerMapaCalor(m -> hiloPrincipal.post(() -> {
            if (solicitud != solicitudCalor) return;
            synchronized (this) {
                if (calor.mismosDatos(m)) return;
                calor = m;
            }
            cambio();
        }), error -> Log.w("Respira", "No se pudo leer el mapa de calor: " + error));
    }

    public synchronized List<Zona> zonas() {
        return Collections.unmodifiableList(new ArrayList<>(zonas));
    }

    // --------------------------------------------------------------
    // +
    //     datosReales() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean datosReales() {
        return datosReales;
    }

    // --------------------------------------------------------------
    // # La API actualiza las lecturas sin sustituir el catálogo por zonas del prototipo.
    // # effects: consulta o actualiza la API.
    // +
    //     actualizarZonas() -->
    // --------------------------------------------------------------
    public void actualizarZonas() {
        actualizarZonas(ok -> { });
    }

    // --------------------------------------------------------------
    // # La API actualiza las lecturas sin sustituir el catálogo por zonas del prototipo.
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // +
    //     actualizarZonas() -->
    //       <--
    //   B
    // --------------------------------------------------------------
    public void actualizarZonas(ApiRespira.Listo<Boolean> hecho) {
        api.obtenerZonas(lista -> hiloPrincipal.post(() -> {
            synchronized (this) {
                zonas.clear();
                zonas.addAll(ZonasCosta.conMediciones(lista));
                datosReales = true;
            }
            comprobarAlertas();
            cambio();
            hecho.ok(true);
            actualizarCalor();
        }), error -> hiloPrincipal.post(() -> {
            Log.w("Respira", "No se pudieron leer las zonas de la API: " + error);
            hecho.ok(false);
        }));
    }

    // --------------------------------------------------------------
    // # La respuesta se entrega en el hilo principal; un fallo devuelve Ausente.
    // # effects: consulta o actualiza la API.
    // + zona_id: Text, m: Magnitud, periodo: Text
    //       -->
    //     serie() <--
    //       <--
    //   Serie | Ausente
    // --------------------------------------------------------------
    public void serie(String zonaId, Magnitud m, String periodo, ApiRespira.Listo<Serie> listo) {
        api.obtenerSerie(zonaId, m, periodo, d -> hiloPrincipal.post(() -> listo.ok(d)),
                e -> hiloPrincipal.post(() -> listo.ok(null)));
    }

    public void detalleRecorrido(String consulta, ApiRespira.Listo<DetalleRecorrido> listo) {
        String sesion = token();
        api.pedir("GET", "/yo/recorrido?" + consulta, null, sesion, new ApiRespira.Respuesta() {
            @Override public void ok(String cuerpo) {
                try {
                    DetalleRecorrido detalle = DetalleRecorrido.deJSON(new JSONObject(cuerpo));
                    hiloPrincipal.post(() -> listo.ok(sesion != null && sesion.equals(token()) ? detalle : null));
                } catch (JSONException e) {
                    hiloPrincipal.post(() -> listo.ok(null));
                }
            }

            @Override public void error(ApiRespira.Error e) {
                hiloPrincipal.post(() -> listo.ok(null));
            }
        });
    }

    // --------------------------------------------------------------
    // # Solo emite avisos con datos recientes y respeta una hora entre avisos de la misma alerta.
    // # effects: consulta o actualiza la API; registra avisos de alerta; consulta el reloj; actualiza la caché persistente.
    // -
    //     comprobarAlertas() -->
    // --------------------------------------------------------------
    private void comprobarAlertas() {
        final long ahora = System.currentTimeMillis();
        synchronized (this) {
            if (!datosReales || avisoDeAlerta == null || (token != null && seguimientoPendiente)) return;
            for (Alerta a : alertas.values()) {
                Zona z = zona(a.zonaId);
                if (z == null || !seCumple(a, z)) continue;
                String estado = z.estado(a.magnitud);
                if (!Reglas.ESTADO_OK.equals(estado)) continue;
                Long antes = alertaAvisada.get(a.clave());
                if (antes != null && ahora - antes < ALERTA_CADA_MS) continue;
                if (avisoDeAlerta.avisar(a, z)) {
                    alertaAvisada.put(a.clave(), ahora);
                    anotarAviso(a, z);
                }
            }
            guardar();
        }
        enviarAvisos();
    }

    // --------------------------------------------------------------
    // +
    //     necesitaTrabajoAlertas() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean necesitaTrabajoAlertas() {
        return !alertas.isEmpty() || !avisosPendientes.isEmpty() || seguimientoPendiente;
    }

    // --------------------------------------------------------------
    // # effects: registra avisos de alerta.
    // - alerta: Alerta, zona: Zona
    //       -->
    //     anotarAviso() -->
    // --------------------------------------------------------------
    private void anotarAviso(Alerta alerta, Zona zona) {
        Zona.Dato dato = zona.dato(alerta.magnitud);
        if (token == null || dato.momento == 0 || dato.origen.isEmpty()) return;
        try {
            avisosPendientes.add(new JSONObject().put("zona", zona.id).put("magnitud", alerta.magnitud.id)
                    .put("valor", dato.valor).put("momento", INSTANTE.format(Instant.ofEpochMilli(dato.momento)))
                    .put("origen", dato.origen));
        } catch (JSONException e) {
            Log.w("Respira", "No se pudo preparar el registro del aviso");
        }
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API.
    // +
    //     comprobacionEnSegundoPlano() -->
    //       <--
    //   B
    // --------------------------------------------------------------
    public void comprobacionEnSegundoPlano(ApiRespira.Listo<Boolean> hecho) {
        subirSeguimiento();
        enviarAvisos();
        actualizarZonas(hecho);
    }

    // --------------------------------------------------------------
    // # Un error definitivo retira el aviso; los errores temporales permiten reintentarlo.
    // # effects: consulta o actualiza la API; actualiza la caché persistente.
    // -
    //     enviarAvisos() -->
    // --------------------------------------------------------------
    private void enviarAvisos() {
        final String t;
        final JSONObject aviso;
        synchronized (this) {
            t = token;
            if (t == null || enviandoAvisos || avisosPendientes.isEmpty()) return;
            aviso = avisosPendientes.get(0);
            enviandoAvisos = true;
        }
        api.pedir("POST", "/yo/alertas/emitidas", aviso, t, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override public void ok(String cuerpo) { registrado(true); }

            // --------------------------------------------------------------
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override public void error(ApiRespira.Error e) {
                registrado(e.codigo == 400 || e.codigo == 404 || e.codigo == 409);
            }

            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; consulta o actualiza la API.
            // - retirar: B
            //       -->
            //     registrado() -->
            // --------------------------------------------------------------
            private void registrado(boolean retirar) {
                synchronized (Repositorio.this) {
                    if (!t.equals(token)) return;
                    enviandoAvisos = false;
                    if (retirar) avisosPendientes.remove(aviso);
                }
                guardar();
                if (retirar) enviarAvisos();
            }
        });
    }

    // --------------------------------------------------------------
    // # La condición media también incluye el nivel alto; el límite personalizado es estricto.
    // + a: Alerta, z: Zona
    //       -->
    //     seCumple() --x
    //       <--
    //   B
    // --------------------------------------------------------------
    public static boolean seCumple(Alerta a, Zona z) {
        Double v = z.valor(a.magnitud);
        if (v == null) {
            return false;
        }
        if ("custom".equals(a.condicion)) {
            try {
                return v > Double.parseDouble(a.valor.replace(',', '.'));
            } catch (Exception e) {
                return false;
            }
        }
        Nivel n = a.magnitud.nivel(v);
        if ("bajo".equals(a.condicion)) {
            return n == Nivel.BAJO;
        }
        if ("alto".equals(a.condicion)) {
            return n == Nivel.ALTO;
        }
        return n == Nivel.MEDIO || n == Nivel.ALTO;    // «medio»: medio o peor
    }

    public void anotarTemperatura(double valor) {
        synchronized (this) {
            if (recorrido == null || !recorrido.enCurso()) return;
            recorrido.medir(valor);
        }
        cambio();
    }

    // --------------------------------------------------------------
    // # Punto de la ruta de hoy (solo en este móvil; el mapa la dibuja para su dueño).
    // # effects: actualiza la caché persistente; notifica en el hilo principal.
    // + lat: R, lng: R
    //       -->
    //     anotarPunto() -->
    // --------------------------------------------------------------
    public void anotarPunto(double lat, double lng) {
        synchronized (this) {
            if (recorrido == null || !recorrido.enCurso() || !recorrido.anotar(lat, lng)) return;
        }
        cambio();
    }

    // --------------------------------------------------------------
    // # Copia de la ruta del recorrido de hoy (vacía si no hay).
    //     ruta() <--
    //       <--
    //   [[R]]
    // --------------------------------------------------------------
    public synchronized List<double[]> ruta() {
        List<double[]> copia = new ArrayList<>();
        if (recorrido != null) for (double[] p : recorrido.ruta) copia.add(p.clone());
        return copia;
    }

    // --------------------------------------------------------------
    // # effects: actualiza la caché persistente; notifica en el hilo principal.
    // + dueño: Text, enviadas: Z, pendientes: Z, rechazadas: Z, ultima: Z
    //       -->
    //     actualizarEnvios() -->
    // --------------------------------------------------------------
    public void actualizarEnvios(String dueño, int enviadas, int pendientes, int rechazadas, long ultima) {
        synchronized (this) {
            if (usuario == null || !dueño.equals(usuario.id) || recorrido == null) return;
            if (recorrido.enviadas == enviadas && recorrido.pendientes == pendientes
                    && recorrido.rechazadas == rechazadas && recorrido.ultimaMs == ultima) return;
            recorrido.enviadas = enviadas;
            recorrido.pendientes = pendientes;
            recorrido.rechazadas = rechazadas;
            recorrido.ultimaMs = ultima;
            recorrido.ultima = ultima > 0 ? ResumenRecorrido.hora(Instant.ofEpochMilli(ultima).toString()) : null;
        }
        cambio();
    }

    // --------------------------------------------------------------
    // +
    //     parques() <--
    //       <--
    //   [Zona]
    // --------------------------------------------------------------
    public synchronized List<Zona> parques() {
        List<Zona> p = new ArrayList<>();
        for (Zona z : zonas) {
            if (z.esParque()) {
                p.add(z);
            }
        }
        return p;
    }

    // --------------------------------------------------------------
    // + id: Text
    //       -->
    //     zona() <--
    //       <--
    //   Zona | Ausente
    // --------------------------------------------------------------
    public synchronized Zona zona(String id) {
        for (Zona z : zonas) {
            if (z.id.equals(id)) {
                return z;
            }
        }
        return null;
    }

    // Parque (no barrio) que contiene el punto, o null
    // --------------------------------------------------------------
    // + lat: R, lng: R
    //       -->
    //     parqueEn() <--
    //       <--
    //   Zona | Ausente
    // --------------------------------------------------------------
    public synchronized Zona parqueEn(double lat, double lng) {
        for (Zona z : zonas) {
            if (z.esParque() && z.contiene(lat, lng)) {
                return z;
            }
        }
        return null;
    }

    // --------------------------------------------------------------
    // +
    //     favoritos() <--
    //       <--
    //   [Zona]
    // --------------------------------------------------------------
    public synchronized List<Zona> favoritos() {
        List<Zona> f = new ArrayList<>();
        for (String id : favoritos) {
            Zona z = zona(id);
            if (z != null) {
                f.add(z);
            }
        }
        return f;
    }

    // --------------------------------------------------------------
    // + id: Text
    //       -->
    //     esFavorito() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean esFavorito(String id) {
        return favoritos.contains(id);
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // + id: Text
    //       -->
    //     alternarFavorito() -->
    // --------------------------------------------------------------
    public void alternarFavorito(String id) {
        synchronized (this) {
            if (!favoritos.remove(id)) {
                favoritos.add(id);
            } else {
                alertas.values().removeIf(a -> a.zonaId.equals(id));
                alertaAvisada.keySet().retainAll(alertas.keySet());
            }
            marcarSeguimiento();
        }
        cambio();
        subirSeguimiento();
    }

    // --------------------------------------------------------------
    // + zona_id: Text
    //       -->
    //     alerta() <--
    //       <--
    //   Alerta | Ausente
    // --------------------------------------------------------------
    public synchronized Alerta alerta(String zonaId) {
        for (Alerta a : alertas.values()) if (a.zonaId.equals(zonaId)) return a;
        return null;
    }

    // --------------------------------------------------------------
    // + zona_id: Text, magnitud: Magnitud
    //       -->
    //     alerta() <--
    //       <--
    //   Alerta | Ausente
    // --------------------------------------------------------------
    public synchronized Alerta alerta(String zonaId, Magnitud magnitud) {
        return alertas.get(Alerta.clave(zonaId, magnitud));
    }

    // --------------------------------------------------------------
    // +
    //     alertas() <--
    //       <--
    //   [Alerta]
    // --------------------------------------------------------------
    public synchronized List<Alerta> alertas() {
        return new ArrayList<>(alertas.values());
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // + alerta: Alerta
    //       -->
    //     guardarAlerta() -->
    //       <--
    //   B | ErrorApi
    // --------------------------------------------------------------
    public void guardarAlerta(Alerta alerta, Hecho<Boolean> hecho) {
        synchronized (this) {
            alertas.put(alerta.clave(), alerta);
            alertaAvisada.remove(alerta.clave());
            favoritos.add(alerta.zonaId);
            marcarSeguimiento();
            if (token == null) enPrincipal(hecho, false);
            else resultadoAlerta = hecho;
        }
        cambio();
        subirSeguimiento();
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // + zona_id: Text, magnitud: Magnitud
    //       -->
    //     borrarAlerta() -->
    //       <--
    //   B | ErrorApi
    // --------------------------------------------------------------
    public void borrarAlerta(String zonaId, Magnitud magnitud, Hecho<Boolean> hecho) {
        synchronized (this) {
            alertas.remove(Alerta.clave(zonaId, magnitud));
            alertaAvisada.remove(Alerta.clave(zonaId, magnitud));
            marcarSeguimiento();
            if (token == null) enPrincipal(hecho, false);
            else resultadoAlerta = hecho;
        }
        cambio();
        subirSeguimiento();
    }

    // --------------------------------------------------------------
    // -
    //     marcarSeguimiento() --x
    // --------------------------------------------------------------
    private void marcarSeguimiento() {
        revisionSeguimiento++;
        seguimientoPendiente = token != null;
    }

    // Envía una copia de la lista completa; solo una petición a la vez.
    // --------------------------------------------------------------
    // # La revisión evita sobrescribir cambios locales realizados durante la petición.
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // -
    //     subirSeguimiento() -->
    // --------------------------------------------------------------
    private void subirSeguimiento() {
        final String t;
        final long revision;
        final JSONObject cuerpo = new JSONObject();
        synchronized (this) {
            t = token;
            if (t == null || !seguimientoPendiente || seguimientoEnCurso) return;
            revision = revisionSeguimiento;
            try {
                JSONArray configuradas = new JSONArray();
                for (Alerta a : alertas.values()) {
                    JSONObject x = new JSONObject().put("zona", a.zonaId).put("magnitud", a.magnitud.id)
                            .put("condicion", a.condicion);
                    if ("custom".equals(a.condicion)) x.put("valor", Double.parseDouble(a.valor.replace(',', '.')));
                    configuradas.put(x);
                }
                cuerpo.put("favoritos", new JSONArray(favoritos)).put("alertas", configuradas);
                seguimientoEnCurso = true;
            } catch (JSONException | NumberFormatException e) {
                Log.w("Respira", "Seguimiento no válido", e);
                return;
            }
        }
        api.pedir("PUT", "/yo/seguimiento", cuerpo, t, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            // --------------------------------------------------------------
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override public void ok(String cuerpo) { terminar(null); }
            @Override public void error(ApiRespira.Error e) { terminar(e); }

            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal; consulta o actualiza la API.
            // - error: ErrorApi | Ausente
            //       -->
            //     terminar() -->
            // --------------------------------------------------------------
            private void terminar(ApiRespira.Error error) {
                hiloPrincipal.post(() -> {
                    final Hecho<Boolean> hecho;
                    final boolean actual;
                    synchronized (Repositorio.this) {
                        if (!t.equals(token)) return;
                        seguimientoEnCurso = false;
                        actual = revision == revisionSeguimiento;
                        hecho = actual ? resultadoAlerta : null;
                        if (actual) {
                            resultadoAlerta = null;
                            seguimientoPendiente = error != null && error.codigo != 400;
                        }
                    }
                    if (hecho != null) {
                        if (error == null) hecho.ok(true);
                        else hecho.error(error.mensaje, error.campos);
                    }
                    if (error == null && actual) comprobarAlertas();
                    if (error != null && error.codigo == 400 && actual) refrescar(true);
                    if (error != null && error.codigo == 401) sesionCaducada();
                    cambio();
                    if (!actual && (error == null || error.codigo == 400)) subirSeguimiento();
                });
            }
        });
    }

    // --------------------------------------------------------------
    // # Requiere el monitor de this; al fusionar prevalecen las alertas locales de cada pareja zona/magnitud.
    // - s: ObjetoJson
    //       -->
    //     aplicarSeguimiento() -->
    //       <--
    //   B | ErrorDatos
    // --------------------------------------------------------------
    private boolean aplicarSeguimiento(JSONObject s) throws JSONException {
        Set<String> fav = new LinkedHashSet<>();
        Map<String, Alerta> al = new LinkedHashMap<>();
        JSONArray f = s.optJSONArray("favoritos");
        for (int i = 0; f != null && i < f.length(); i++) {
            fav.add(f.getString(i));
        }
        JSONArray a = s.optJSONArray("alertas");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            String v = x.isNull("valor") ? "" : numero(x.getDouble("valor"));
            Alerta alerta = new Alerta(x.getString("zona"), Magnitud.desdeId(x.getString("magnitud")),
                    x.getString("condicion"), v);
            al.put(alerta.clave(), alerta);
        }
        boolean subir;
        if (fusionarSeguimiento) {
            Set<String> antes = new LinkedHashSet<>(fav);
            int alertasAntes = al.size();
            fav.addAll(favoritos);
            al.putAll(alertas);
            subir = !fav.equals(antes) || al.size() != alertasAntes || !alertas.isEmpty();
        } else if (seguimientoPendiente) {
            return true;                       // lo del móvil es lo último: se sube tal cual
        } else {
            subir = false;
        }
        favoritos.clear();
        favoritos.addAll(fav);
        alertas.clear();
        alertas.putAll(al);
        alertaAvisada.keySet().retainAll(alertas.keySet());
        fusionarSeguimiento = false;
        if (subir) marcarSeguimiento();
        else seguimientoPendiente = false;
        return subir;
    }

    // 60.0 --> "60"; 0.075 --> "0.075"
    // --------------------------------------------------------------
    // - v: R
    //       -->
    //     numero() --x
    //       <--
    //   Text
    // --------------------------------------------------------------
    static String numero(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    // Al cerrar sesión los parques seguidos se quedan en la cuenta, no en el móvil
    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales.
    // -
    //     olvidarSeguimiento() -->
    // --------------------------------------------------------------
    private void olvidarSeguimiento() {
        synchronized (this) {
            favoritos.clear();
            alertas.clear();
            alertaAvisada.clear();
            avisosPendientes.clear();
            enviandoAvisos = false;
            seguimientoEnCurso = false;
            resultadoAlerta = null;
            seguimientoPendiente = false;
            fusionarSeguimiento = false;
        }
    }

    // ==============================================================
    // Bienvenida
    // ==============================================================
    // --------------------------------------------------------------
    // +
    //     onboardingVisto() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean onboardingVisto() {
        return onboardingVisto;
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // +
    //     marcarOnboardingVisto() -->
    // --------------------------------------------------------------
    public void marcarOnboardingVisto() {
        synchronized (this) {
            onboardingVisto = true;
        }
        cambio();
    }

    // ==============================================================
    // Entrar con huella (solo en este móvil; la huella la guarda Android)
    // ==============================================================
    // --------------------------------------------------------------
    // +
    //     huellaActiva() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean huellaActiva() {
        return huellaActiva && haySesion();
    }

    // --------------------------------------------------------------
    // +
    //     huellaPreguntada() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean huellaPreguntada() {
        return huellaPreguntada;
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // + activa: B
    //       -->
    //     activarHuella() -->
    // --------------------------------------------------------------
    public void activarHuella(boolean activa) {
        synchronized (this) {
            huellaActiva = activa;
            huellaPreguntada = true;
        }
        cambio();
    }

    // ==============================================================
    // Sesión y cuenta (servidor)
    // ==============================================================
    // --------------------------------------------------------------
    // +
    //     usuario() <--
    //       <--
    //   Usuario | Ausente
    // --------------------------------------------------------------
    public synchronized Usuario usuario() {
        return usuario;
    }

    // --------------------------------------------------------------
    // +
    //     haySesion() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean haySesion() {
        return usuario != null && token != null;
    }

    /** Operación pública: no consulta ni actualiza la sesión actual. */
    public void solicitarRecuperacion(String email, ApiRespira.Listo<ResultadoRecuperacion> hecho) {
        api.solicitarRecuperacion(email, resultado -> hiloPrincipal.post(() -> hecho.ok(resultado)));
    }

    // token de la sesión (para mandar las mediciones a su nombre)
    // --------------------------------------------------------------
    // +
    //     token() <--
    //       <--
    //   Text | Ausente
    // --------------------------------------------------------------
    public synchronized String token() {
        return token;
    }

    // Pasa el resultado al hilo principal
    // --------------------------------------------------------------
    // # effects: notifica en el hilo principal.
    // - r: T
    //       -->
    //     enPrincipal() <--
    //       <--
    //   T
    // --------------------------------------------------------------
    private <T> void enPrincipal(Hecho<T> h, T r) {
        hiloPrincipal.post(() -> h.ok(r));
    }

    // --------------------------------------------------------------
    // # effects: notifica en el hilo principal; actualiza la caché persistente.
    // - e: ErrorApi
    //       -->
    //     errorEnPrincipal() -->
    //       <--
    //   ErrorApi
    // --------------------------------------------------------------
    private void errorEnPrincipal(Hecho<?> h, ApiRespira.Error e) {
        if (e.codigo == 401 && haySesion()) {
            sesionCaducada();
        }
        hiloPrincipal.post(() -> h.error(e.mensaje, e.campos));
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // -
    //     sesionCaducada() -->
    // --------------------------------------------------------------
    private void sesionCaducada() {
        synchronized (this) {
            if (token != null) olvidarSeguimiento();
            token = null;
            usuario = null;
            cuenta = null;
            sensorPrestado = null;
            prestamoHasta = 0;
            mias.clear();
            // La huella va unida a la sesión: con otra sesión se vuelve a ofrecer
            huellaActiva = false;
            huellaPreguntada = false;
        }
        cambio();
    }

    // --------------------------------------------------------------
    // - u: ObjetoJson
    //       -->
    //     usuarioDeJSON() --x
    //       <--
    //   Usuario | ErrorDatos
    // --------------------------------------------------------------
    private static Usuario usuarioDeJSON(JSONObject u) throws JSONException {
        return new Usuario(u.getString("id"), u.getString("nombre"), u.getString("email"),
                u.optString("rol", Usuario.VECINO));
    }

    // Respuesta de POST /sesiones: {token, usuario}
    // --------------------------------------------------------------
    // # Prepara la fusión de favoritos locales al abrir la sesión.
    // # effects: consulta o actualiza la API.
    // - cuerpo: Text
    //       -->
    //     abrirSesion() -->
    //       <--
    //   Usuario | ErrorDatos
    // --------------------------------------------------------------
    private Usuario abrirSesion(String cuerpo) throws JSONException {
        JSONObject o = new JSONObject(cuerpo);
        Usuario u = usuarioDeJSON(o.getJSONObject("usuario"));
        synchronized (this) {
            token = o.getString("token");
            usuario = u;
            cuenta = new Cuenta();
            recorrido = null;
            ultimoRefresco = 0;
            fusionarSeguimiento = true;
        }
        refrescar(true);
        EnvioMediciones.obtener(contexto).reanudar();
        return u;
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; consulta el reloj; actualiza la caché persistente; notifica en el hilo principal.
    // + email: Text, clave: Text
    //       -->
    //     iniciarSesion() -->
    //       <--
    //   Usuario | ErrorApi
    // --------------------------------------------------------------
    public void iniciarSesion(String email, String clave, BooleanSupplier vigente,
                              ApiRespira.Listo<Usuario> hecho, Consumer<ApiRespira.Error> fallo) {
        JSONObject c = new JSONObject();
        try {
            c.put("email", email.trim()).put("clave", clave).put("cliente", "app");
        } catch (JSONException ignorada) {
            // no pasa con textos
        }
        api.postAcceso("/sesiones", c, 201, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                hiloPrincipal.post(() -> {
                    if (!vigente.getAsBoolean()) return;
                    try {
                        Usuario u = abrirSesion(cuerpo);
                        cambio();
                        hecho.ok(u);
                    } catch (JSONException e) {
                        fallo.accept(ApiRespira.error(500, ""));
                    }
                });
            }

            // --------------------------------------------------------------
            // # effects: devuelve el error de acceso a la pantalla vigente.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                hiloPrincipal.post(() -> {
                    if (vigente.getAsBoolean()) fallo.accept(e);
                });
            }
        });
    }

    // --------------------------------------------------------------
    // # Errores por campo: nombre, email, clave, acepta
    // # effects: solicita el alta y notifica en el hilo principal sin abrir sesión.
    // + nombre: Text, email: Text, clave: Text, acepta: B
    //       -->
    //     registrar() -->
    //       <--
    //   ResultadoRegistro | ErrorApi
    // --------------------------------------------------------------
    public void registrar(String nombre, String email, String clave, boolean acepta, Hecho<ResultadoRegistro> hecho) {
        JSONObject c = new JSONObject();
        try {
            c.put("nombre", nombre.trim()).put("email", email.trim()).put("clave", clave).put("acepta", acepta);
        } catch (JSONException ignorada) {
            // no pasa con textos
        }
        api.postAcceso("/usuarios", c, 201, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: valida el contrato y notifica el alta en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    ResultadoRegistro alta = ResultadoRegistro.deJson(cuerpo);
                    hiloPrincipal.post(() -> {
                        iniciarEsperaVerificacion(email);
                        hecho.ok(alta);
                    });
                } catch (JSONException e) {
                    error(ApiRespira.errorContrato());
                }
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                hiloPrincipal.post(() -> hecho.error(e.mensaje, e.campos));
            }
        });
    }

    /** Enfriamiento local en memoria. Los límites definitivos se aplican en PHP. */
    public long esperaReenvioMs(String email) {
        return Math.max(0, esperaVerificacion.getOrDefault(email.trim().toLowerCase(Locale.ROOT), 0L)
                - SystemClock.elapsedRealtime());
    }

    private void iniciarEsperaVerificacion(String email) {
        long ahora = SystemClock.elapsedRealtime();
        esperaVerificacion.values().removeIf(fin -> fin <= ahora);
        esperaVerificacion.put(email.trim().toLowerCase(Locale.ROOT), ahora + 60_000L);
    }

    public void reenviarVerificacion(String email, String clave, Runnable recibido, Consumer<ApiRespira.Error> fallo) {
        JSONObject c = new JSONObject();
        try {
            c.put("email", email.trim()).put("clave", clave);
        } catch (JSONException imposible) {
            throw new IllegalStateException(imposible);
        }
        iniciarEsperaVerificacion(email);
        api.postAcceso("/verificaciones/reenviar", c, 202, new ApiRespira.Respuesta() {
            @Override
            public void ok(String cuerpo) {
                try {
                    if ("solicitud_recibida".equals(new JSONObject(cuerpo).opt("estado"))) {
                        hiloPrincipal.post(recibido);
                        return;
                    }
                } catch (JSONException ignorada) { }
                error(ApiRespira.errorContrato());
            }

            @Override
            public void error(ApiRespira.Error e) {
                hiloPrincipal.post(() -> fallo.accept(e));
            }
        });
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente.
    // +
    //     cerrarSesion() -->
    // --------------------------------------------------------------
    public void cerrarSesion() {
        String t;
        synchronized (this) {
            t = token;
            recorrido = null;
        }
        olvidarSeguimiento();
        if (t != null) {
            api.pedir("DELETE", "/sesiones", null, t, new ApiRespira.Respuesta() {
                // --------------------------------------------------------------
                // + cuerpo: Text
                //       -->
                //     ok() -->
                // --------------------------------------------------------------
                @Override
                public void ok(String cuerpo) {
                    // nada más que hacer
                }

                // --------------------------------------------------------------
                // + e: ErrorApi
                //       -->
                //     error() -->
                // --------------------------------------------------------------
                @Override
                public void error(ApiRespira.Error e) {
                    // sin red: la sesión caduca sola en el servidor
                }
            });
        }
        sesionCaducada();
    }

    // Borra la cuenta en el servidor (no se puede con un sensor prestado)
    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // +
    //     borrarCuenta() -->
    //       <--
    //   0 | ErrorApi
    // --------------------------------------------------------------
    public void borrarCuenta(Hecho<Void> hecho) {
        final Usuario borrar = usuario();
        api.pedir("DELETE", "/yo", null, token(), new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                if (borrar != null) EnvioMediciones.obtener(contexto).borrarCuenta(borrar.id);
                olvidarSeguimiento();
                sesionCaducada();
                enPrincipal(hecho, null);
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                errorEnPrincipal(hecho, e);
            }
        });
    }

    // --------------------------------------------------------------
    // # Se aplica la respuesta solo si sigue perteneciendo a la sesión que la solicitó.
    // # effects: consulta o actualiza la API.
    // +
    //     refrescar() -->
    // --------------------------------------------------------------
    public void refrescar() {
        refrescar(false);
    }

    // --------------------------------------------------------------
    // # Se aplica la respuesta solo si sigue perteneciendo a la sesión que la solicitó.
    // # effects: consulta o actualiza la API; consulta el reloj; actualiza la caché persistente; notifica en el hilo principal.
    // + forzar: B
    //       -->
    //     refrescar() -->
    // --------------------------------------------------------------
    public void refrescar(boolean forzar) {
        final String t;
        synchronized (this) {
            long ahora = System.currentTimeMillis();
            if (!forzar && ahora - ultimoRefresco < REFRESCO_MIN_MS) {
                return;
            }
            ultimoRefresco = ahora;
            t = token;
        }
        api.pedir("GET", "/percepciones", null, t, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    List<Percepcion> l;
                    synchronized (Repositorio.this) {
                        l = percepcionesDeJSON(new JSONArray(cuerpo));
                        percepciones.clear();
                        percepciones.addAll(l);
                    }
                    cambio();
                } catch (JSONException e) {
                    Log.w("Respira", "percepciones: " + e);
                }
            }

            // --------------------------------------------------------------
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                Log.w("Respira", "percepciones: " + e.mensaje);
            }
        });
        api.pedir("GET", "/regalos", null, null, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    JSONArray a = new JSONArray(cuerpo);
                    List<Regalo> l = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject g = a.getJSONObject(i);
                        l.add(new Regalo(g.getString("id"), g.getString("nombre"), g.getInt("coste"), g.getInt("stock")));
                    }
                    synchronized (Repositorio.this) {
                        regalos.clear();
                        regalos.addAll(l);
                    }
                    cambio();
                } catch (JSONException e) {
                    Log.w("Respira", "regalos: " + e);
                }
            }

            // --------------------------------------------------------------
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                Log.w("Respira", "regalos: " + e.mensaje);
            }
        });
        if (t == null) {
            return;
        }
        api.pedir("GET", "/yo", null, t, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal; consulta o actualiza la API.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    JSONObject o = new JSONObject(cuerpo);
                    Usuario u = usuarioDeJSON(o.getJSONObject("usuario"));
                    Cuenta c = o.has("cuenta") ? cuentaDeJSON(o.getJSONObject("cuenta")) : new Cuenta();
                    JSONObject p = o.optJSONObject("prestamo");
                    JSONObject seg = o.optJSONObject("seguimiento");
                    boolean subir = false;
                    synchronized (Repositorio.this) {
                        if (!t.equals(token)) {
                            return;           // mientras tanto se cerró la sesión
                        }
                        usuario = u;
                        cuenta = c;
                        sensorPrestado = p == null ? null : p.optString("codigo", null);
                        prestamoHasta = p == null || p.isNull("hasta") ? 0 : msDeISO(p.optString("hasta"));
                        if (seg != null) {
                            subir = aplicarSeguimiento(seg);
                        }
                    }
                    cambio();
                    if (subir) {
                        subirSeguimiento();
                    }
                } catch (JSONException e) {
                    Log.w("Respira", "yo: " + e);
                }
            }

            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                if (e.codigo == 401) {
                    sesionCaducada();
                }
            }
        });
        api.pedir("GET", "/yo/percepciones", null, t, new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    synchronized (Repositorio.this) {
                        List<Percepcion> l = percepcionesDeJSON(new JSONArray(cuerpo));
                        mias.clear();
                        mias.addAll(l);
                    }
                    cambio();
                } catch (JSONException e) {
                    Log.w("Respira", "mis percepciones: " + e);
                }
            }

            // --------------------------------------------------------------
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                Log.w("Respira", "mis percepciones: " + e.mensaje);
            }
        });
    }

    // ---------- JSON del servidor --> modelo de la app ----------

    // 'YYYY-MM-DD' --> '6 nov'
    // --------------------------------------------------------------
    // - iso: Text
    //       -->
    //     fechaCorta() --x
    //       <--
    //   Text
    // --------------------------------------------------------------
    static String fechaCorta(String iso) {
        try {
            LocalDate d = LocalDate.parse(iso.substring(0, 10));
            String[] m = {"ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"};
            return d.getDayOfMonth() + " " + m[d.getMonthValue() - 1];
        } catch (Exception e) {
            return iso;
        }
    }

    // --------------------------------------------------------------
    // - o: ObjetoJson
    //       -->
    //     cuentaDeJSON() --x
    //       <--
    //   Cuenta | ErrorDatos
    // --------------------------------------------------------------
    private static Cuenta cuentaDeJSON(JSONObject o) throws JSONException {
        Cuenta c = new Cuenta();
        c.puntos = o.getInt("puntos");
        JSONObject h = o.getJSONObject("hoy");
        c.hoyMin = h.getInt("minutos");
        c.hoyMinParque = h.getInt("minutos_parque");
        c.hoyDescartados = h.getInt("descartados");
        c.hoyPuntos = h.getInt("puntos");
        c.hoyRecorrido = ResumenRecorrido.deJSON(h.optJSONObject("recorrido"));
        JSONObject r = o.optJSONObject("reglas");
        if (r != null) {
            c.minPorPunto = r.getInt("min");
            c.multParque = r.getInt("mult");
            c.maxDia = r.getInt("max");
        }
        JSONArray hist = o.getJSONArray("historial");
        for (int i = 0; i < hist.length(); i++) {
            JSONObject m = hist.getJSONObject(i);
            String nota = m.isNull("razon") ? null : m.getString("razon");   // p. ej. canje caducado
            String fecha = m.getString("fecha");
            c.historial.add(new Movimiento(fechaCorta(fecha), fecha, m.getInt("minutos"),
                    m.getInt("minutos_parque"), m.getInt("descartados"), m.getInt("puntos"),
                    m.isNull("canje") ? null : m.getString("canje"), nota,
                    ResumenRecorrido.deJSON(m.optJSONObject("recorrido"))));
        }
        JSONArray cj = o.getJSONArray("canjes");
        for (int i = 0; i < cj.length(); i++) {
            JSONObject x = cj.getJSONObject(i);
            c.canjes.add(new Canje(x.getString("codigo"), x.getString("regalo"), fechaCorta(x.getString("fecha")),
                    fechaCorta(x.getString("caduca")), x.getString("estado")));
        }
        return c;
    }

    // (llamar con el monitor de this: usa el usuario de la sesión)
    // --------------------------------------------------------------
    // # effects: consulta el reloj.
    // - p: ObjetoJson
    //       -->
    //     percepcionDeJSON() <--
    //       <--
    //   Percepcion | ErrorDatos
    // --------------------------------------------------------------
    private Percepcion percepcionDeJSON(JSONObject p) throws JSONException {
        long cuando;
        try {
            cuando = Instant.parse(p.getString("creada")).toEpochMilli();
        } catch (Exception e) {
            cuando = System.currentTimeMillis() - p.optInt("hace_min", 0) * 60_000L;
        }
        String autor = p.optBoolean("mia", false) && usuario != null ? usuario.id : null;
        return new Percepcion(p.getLong("id"), p.getString("tipo"), p.getInt("nivel"), p.getDouble("lat"),
                p.getDouble("lng"), cuando, p.getString("direccion"), autor, p.optBoolean("simulado"));
    }

    // --------------------------------------------------------------
    // - a: [ValorJson]
    //       -->
    //     percepcionesDeJSON() <--
    //       <--
    //   [Percepcion] | ErrorDatos
    // --------------------------------------------------------------
    private List<Percepcion> percepcionesDeJSON(JSONArray a) throws JSONException {
        List<Percepcion> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            l.add(percepcionDeJSON(a.getJSONObject(i)));
        }
        return l;
    }

    // ==============================================================
    // Sensor y recorrido
    // ==============================================================

    // código del préstamo en curso de la cuenta (o null)
    // --------------------------------------------------------------
    // +
    //     sensorPrestado() <--
    //       <--
    //   Text | Ausente
    // --------------------------------------------------------------
    public synchronized String sensorPrestado() {
        return sensorPrestado;
    }

    // fecha límite para devolver el sensor prestado (ms) o 0: 10 días desde la recogida
    // --------------------------------------------------------------
    // +
    //     prestamoHasta() <--
    //       <--
    //   Z
    // --------------------------------------------------------------
    public synchronized long prestamoHasta() {
        return prestamoHasta;
    }

    // --------------------------------------------------------------
    // - iso: Text
    //       -->
    //     msDeISO() --x
    //       <--
    //   Z
    // --------------------------------------------------------------
    private static long msDeISO(String iso) {
        try {
            return java.time.Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    // --------------------------------------------------------------
    // # Primero lo que se puede ver en el móvil (vacío, formato, sin red);
    // # luego pregunta al servidor si ese sensor es de quien tiene la sesión.
    // # effects: consulta o actualiza la API; notifica en el hilo principal.
    // + codigo: Text, con_red: B
    //       -->
    //     comprobarSensor() -->
    //       <--
    //   Text | ErrorApi
    // --------------------------------------------------------------
    public void comprobarSensor(String codigo, boolean conRed, Hecho<String> hecho) {
        String c = codigo.trim().toUpperCase(Locale.ROOT);
        String local = c.isEmpty() ? "Escribe el código que lleva impreso el sensor."
                : !Reglas.esCodigoSensor(c) ? "Formato no válido: es RSP- seguido de 4 letras o números. Ejemplo: RSP-4F7K."
                : !conRed ? "Sin conexión no podemos comprobar el código. Inténtalo cuando tengas internet."
                : !haySesion() ? "Inicia sesión para usar un sensor." : null;
        if (local != null) {
            Map<String, String> campos = new HashMap<>();
            campos.put("codigo", local);
            hiloPrincipal.post(() -> hecho.error(local, campos));
            return;
        }
        JSONObject cuerpo = new JSONObject();
        try {
            cuerpo.put("codigo", c);
        } catch (JSONException ignorada) {
            // no pasa
        }
        api.pedir("POST", "/yo/sensor", cuerpo, token(), new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + texto: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String texto) {
                String cod = c;
                try {
                    cod = new JSONObject(texto).getString("codigo");
                } catch (JSONException ignorada) {
                    // se queda el que escribió
                }
                enPrincipal(hecho, cod);
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                errorEnPrincipal(hecho, e);
            }
        });
    }

    // --------------------------------------------------------------
    // +
    //     recorrido() <--
    //       <--
    //   Recorrido | Ausente
    // --------------------------------------------------------------
    public synchronized Recorrido recorrido() {
        return recorrido;
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // + codigo: Text
    //       -->
    //     iniciarRecorrido() -->
    // --------------------------------------------------------------
    public void iniciarRecorrido(String codigo) {
        synchronized (this) {
            Date inicio = new Date();
            recorrido = new Recorrido(codigo.trim().toUpperCase(Locale.ROOT), hora(inicio));
            recorrido.inicioMs = inicio.getTime();
        }
        cambio();
        EnvioMediciones.obtener(contexto).reanudar();
    }

    // --------------------------------------------------------------
    // # effects: actualiza la caché persistente; notifica en el hilo principal.
    // + estado: Text
    //       -->
    //     estadoSensor() -->
    // --------------------------------------------------------------
    public void estadoSensor(String estado) {
        synchronized (this) {
            if (recorrido == null || !recorrido.enCurso() || estado.equals(recorrido.estado)) return;
            recorrido.estado = estado;
        }
        cambio();
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal; consulta o actualiza la API.
    // +
    //     terminarRecorrido() -->
    // --------------------------------------------------------------
    public void terminarRecorrido() {
        String codigo = null, t;
        synchronized (this) {
            if (recorrido != null) {
                if (recorrido.enCurso()) {
                    codigo = recorrido.codigo;
                    recorrido.finMs = System.currentTimeMillis();
                }
                recorrido.estado = Recorrido.TERMINADO;
            }
            t = token;
        }
        // Avisa al servidor: desde ahora el recorrido sale en el mapa de todos (un punto por
        // minuto). Si falla, el servidor lo da por terminado tras 10 min sin mediciones.
        if (codigo != null && t != null) {
            try {
                api.pedir("POST", "/recorridos/fin", new JSONObject().put("nodo", codigo), t, new ApiRespira.Respuesta() {
                    @Override public void ok(String cuerpo) { refrescar(true); }
                    @Override public void error(ApiRespira.Error e) { }
                });
            } catch (JSONException ignorado) { }
        }
        refrescar(true);
        cambio();
    }

    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // +
    //     olvidarRecorrido() -->
    // --------------------------------------------------------------
    public void olvidarRecorrido() {
        synchronized (this) {
            recorrido = null;
        }
        cambio();
    }

    // {minutos válidos, en parques, descartados} de hoy (los calcula el servidor)
    // --------------------------------------------------------------
    // +
    //     hoy() <--
    //       <--
    //   [Z]
    // --------------------------------------------------------------
    public synchronized int[] hoy() {
        return cuenta == null ? new int[]{0, 0, 0} : new int[]{cuenta.hoyMin, cuenta.hoyMinParque, cuenta.hoyDescartados};
    }

    // ==============================================================
    // Puntos, regalos y canjes
    // ==============================================================
    // --------------------------------------------------------------
    // +
    //     cuenta() <--
    //       <--
    //   Cuenta | Ausente
    // --------------------------------------------------------------
    public synchronized Cuenta cuenta() {
        if (usuario == null) {
            return null;
        }
        if (cuenta == null) {
            cuenta = new Cuenta();
        }
        return cuenta;
    }

    // --------------------------------------------------------------
    // +
    //     regalos() <--
    //       <--
    //   [Regalo]
    // --------------------------------------------------------------
    public synchronized List<Regalo> regalos() {
        return new ArrayList<>(regalos);
    }

    // --------------------------------------------------------------
    // # el saldo y las existencias y resta los puntos.
    // # effects: consulta o actualiza la API; notifica en el hilo principal.
    // + regalo_id: Text
    //       -->
    //     canjear() -->
    //       <--
    //   Canje | ErrorApi
    // --------------------------------------------------------------
    public void canjear(String regaloId, Hecho<Canje> hecho) {
        JSONObject c = new JSONObject();
        try {
            c.put("regalo", regaloId);
        } catch (JSONException ignorada) {
            // no pasa
        }
        api.pedir("POST", "/canjes", c, token(), new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal; consulta o actualiza la API.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    JSONObject x = new JSONObject(cuerpo);
                    Canje k = new Canje(x.getString("codigo"), x.getString("regalo"), fechaCorta(x.getString("fecha")),
                            fechaCorta(x.getString("caduca")), x.getString("estado"));
                    refrescar(true);
                    enPrincipal(hecho, k);
                } catch (JSONException e) {
                    errorEnPrincipal(hecho, ApiRespira.error(500, ""));
                }
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal; consulta o actualiza la API.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                refrescar(true);
                errorEnPrincipal(hecho, e);
            }
        });
    }

    // ==============================================================
    // Percepciones de los vecinos
    // ==============================================================
    // --------------------------------------------------------------
    // # effects: consulta el reloj.
    // +
    //     percepciones() <--
    //       <--
    //   [Percepcion]
    // --------------------------------------------------------------
    public synchronized List<Percepcion> percepciones() {
        long limite = System.currentTimeMillis() - 24 * 3_600_000L;
        List<Percepcion> l = new ArrayList<>();
        for (Percepcion p : percepciones) {
            if (p.cuando >= limite && ZonasCosta.enAmbito(p.lat, p.lng)) {
                l.add(p);
            }
        }
        return l;
    }

    // --------------------------------------------------------------
    // +
    //     misPercepciones() <--
    //       <--
    //   [Percepcion]
    // --------------------------------------------------------------
    public synchronized List<Percepcion> misPercepciones() {
        return usuario == null ? new ArrayList<>() : new ArrayList<>(mias);
    }

    // --------------------------------------------------------------
    // + id: Z
    //       -->
    //     percepcion() <--
    //       <--
    //   Percepcion | Ausente
    // --------------------------------------------------------------
    public synchronized Percepcion percepcion(long id) {
        for (Percepcion p : percepciones()) {
            if (p.id == id) {
                return p;
            }
        }
        for (Percepcion p : mias) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    // Solo quien la publicó puede editarla o borrarla
    // --------------------------------------------------------------
    // + p: Percepcion
    //       -->
    //     esMia() <--
    //       <--
    //   B
    // --------------------------------------------------------------
    public synchronized boolean esMia(Percepcion p) {
        return p != null && !p.simulada && usuario != null && usuario.id.equals(p.autorId);
    }

    // --------------------------------------------------------------
    // # effects: notifica en el hilo principal; consulta o actualiza la API.
    // -
    //     respuestaPercepcion() <--
    //       <--
    //   Percepcion | ErrorApi
    // --------------------------------------------------------------
    private ApiRespira.Respuesta respuestaPercepcion(Hecho<Percepcion> hecho) {
        return new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal; consulta o actualiza la API.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                try {
                    Percepcion p;
                    synchronized (Repositorio.this) {
                        p = percepcionDeJSON(new JSONObject(cuerpo));
                    }
                    refrescar(true);
                    enPrincipal(hecho, p);
                } catch (JSONException e) {
                    errorEnPrincipal(hecho, ApiRespira.error(500, ""));
                }
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                errorEnPrincipal(hecho, e);
            }
        };
    }

    // --------------------------------------------------------------
    // # El servidor limita a 3 por hora y cuenta.
    // # effects: consulta o actualiza la API.
    // + tipo: Text, nivel: Z, lat: R, lng: R, direccion: Text
    //       -->
    //     nuevaPercepcion() -->
    //       <--
    //   Percepcion | ErrorApi
    // --------------------------------------------------------------
    public void nuevaPercepcion(String tipo, int nivel, double lat, double lng, String direccion, Hecho<Percepcion> hecho) {
        JSONObject c = new JSONObject();
        try {
            c.put("tipo", tipo).put("nivel", nivel).put("lat", lat).put("lng", lng).put("direccion", direccion);
        } catch (JSONException ignorada) {
            // no pasa
        }
        api.pedir("POST", "/percepciones", c, token(), respuestaPercepcion(hecho));
    }

    // Cambia tipo y nivel; conserva lugar, hora y autor. Solo la propia.
    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API.
    // + id: Z, tipo: Text, nivel: Z
    //       -->
    //     editarPercepcion() -->
    //       <--
    //   Percepcion | ErrorApi
    // --------------------------------------------------------------
    public void editarPercepcion(long id, String tipo, int nivel, Hecho<Percepcion> hecho) {
        JSONObject c = new JSONObject();
        try {
            c.put("tipo", tipo).put("nivel", nivel);
        } catch (JSONException ignorada) {
            // no pasa
        }
        api.pedir("PUT", "/percepciones/" + id, c, token(), respuestaPercepcion(hecho));
    }

    // --------------------------------------------------------------
    // # effects: consulta o actualiza la API; actualiza la caché persistente; notifica en el hilo principal.
    // + id: Z
    //       -->
    //     borrarPercepcion() -->
    //       <--
    //   0 | ErrorApi
    // --------------------------------------------------------------
    public void borrarPercepcion(long id, Hecho<Void> hecho) {
        api.pedir("DELETE", "/percepciones/" + id, null, token(), new ApiRespira.Respuesta() {
            // --------------------------------------------------------------
            // # effects: actualiza la caché persistente; notifica en el hilo principal; consulta o actualiza la API.
            // + cuerpo: Text
            //       -->
            //     ok() -->
            // --------------------------------------------------------------
            @Override
            public void ok(String cuerpo) {
                synchronized (Repositorio.this) {
                    percepciones.removeIf(p -> p.id == id);
                    mias.removeIf(p -> p.id == id);
                }
                cambio();
                refrescar(true);
                enPrincipal(hecho, null);
            }

            // --------------------------------------------------------------
            // # effects: notifica en el hilo principal.
            // + e: ErrorApi
            //       -->
            //     error() -->
            // --------------------------------------------------------------
            @Override
            public void error(ApiRespira.Error e) {
                errorEnPrincipal(hecho, e);
            }
        });
    }

    // ==============================================================
    // Borrar lo guardado en este móvil (favoritos, alertas, sesión…)
    // ==============================================================
    // --------------------------------------------------------------
    // # effects: lee o escribe preferencias locales; notifica en el hilo principal.
    // +
    //     olvidarEsteMovil() -->
    // --------------------------------------------------------------
    public void olvidarEsteMovil() {
        cerrarSesion();
        synchronized (this) {
            favoritos.clear();
            alertas.clear();
            alertaAvisada.clear();
            onboardingVisto = false;
            percepciones.clear();
            regalos.clear();
        }
        cambio();
    }

    // ==============================================================
    // Utilidades privadas
    // ==============================================================
    // --------------------------------------------------------------
    // - d: DateTime
    //       -->
    //     hora() --x
    //       <--
    //   Text
    // --------------------------------------------------------------
    private static String hora(Date d) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d);
    }

    // ---------- guardar / cargar (SharedPreferences, JSON) ----------
    // --------------------------------------------------------------
    // # La caché local acelera la apertura; la autoridad de los datos compartidos sigue siendo la API.
    // # effects: lee o escribe preferencias locales.
    // -
    //     guardar() -->
    // --------------------------------------------------------------
    private static JSONArray rutaJSON(List<double[]> ruta) throws JSONException {
        JSONArray a = new JSONArray();
        for (double[] p : ruta) {
            JSONArray q = new JSONArray();
            for (double v : p) q.put(Double.isNaN(v) ? JSONObject.NULL : v);   // JSON no admite NaN
            a.put(q);
        }
        return a;
    }

    private synchronized void guardar() {
        try {
            JSONObject o = new JSONObject();
            o.put("token", token == null ? JSONObject.NULL : token);
            if (usuario != null) {
                o.put("usuario", new JSONObject().put("id", usuario.id).put("nombre", usuario.nombre)
                        .put("email", usuario.email).put("rol", usuario.rol));
            }
            if (cuenta != null) {
                JSONArray h = new JSONArray();
                for (Movimiento m : cuenta.historial) {
                    h.put(new JSONObject().put("fecha", m.fecha).put("fechaIso", m.fechaIso)
                            .put("min", m.minutos).put("minParque", m.minutosParque)
                            .put("desc", m.descartados).put("pts", m.puntos)
                            .put("canje", m.canje == null ? JSONObject.NULL : m.canje)
                            .put("nota", m.nota == null ? JSONObject.NULL : m.nota)
                            .put("rec", m.recorrido == null ? JSONObject.NULL : m.recorrido.json()));
                }
                JSONArray cj = new JSONArray();
                for (Canje k : cuenta.canjes) {
                    cj.put(new JSONObject().put("codigo", k.codigo).put("regalo", k.regalo)
                            .put("fecha", k.fecha).put("caduca", k.caduca).put("estado", k.estado));
                }
                o.put("cuenta", new JSONObject().put("puntos", cuenta.puntos).put("historial", h).put("canjes", cj)
                        .put("hoy", new JSONArray().put(cuenta.hoyMin).put(cuenta.hoyMinParque)
                                .put(cuenta.hoyDescartados).put(cuenta.hoyPuntos))
                        .put("reglas", new JSONArray().put(cuenta.minPorPunto).put(cuenta.multParque).put(cuenta.maxDia))
                        .put("hoyRec", cuenta.hoyRecorrido == null ? JSONObject.NULL : cuenta.hoyRecorrido.json()));
            }
            o.put("sensor", sensorPrestado == null ? JSONObject.NULL : sensorPrestado);
            o.put("sensorHasta", prestamoHasta);
            JSONArray rg = new JSONArray();
            for (Regalo g : regalos) {
                rg.put(new JSONObject().put("id", g.id).put("nombre", g.nombre).put("coste", g.coste).put("stock", g.stock));
            }
            o.put("regalos", rg);
            o.put("favoritos", new JSONArray(favoritos));
            JSONArray al = new JSONArray();
            for (Alerta a : alertas.values()) {
                al.put(new JSONObject().put("zona", a.zonaId).put("mag", a.magnitud.id)
                        .put("cond", a.condicion).put("valor", a.valor == null ? "" : a.valor));
            }
            o.put("alertas", al);
            JSONObject av = new JSONObject();
            for (Map.Entry<String, Long> e : alertaAvisada.entrySet()) {
                av.put(e.getKey(), e.getValue());
            }
            o.put("alertaAvisada", av);
            o.put("avisosPendientes", new JSONArray(avisosPendientes));
            o.put("onboarding", onboardingVisto);
            o.put("huella", huellaActiva);
            o.put("huellaPreguntada", huellaPreguntada);
            o.put("segPendiente", seguimientoPendiente);
            o.put("segFusionar", fusionarSeguimiento);
            if (recorrido != null) {
                o.put("recorrido", new JSONObject().put("codigo", recorrido.codigo).put("inicio", recorrido.inicio)
                        .put("inicioMs", recorrido.inicioMs).put("finMs", recorrido.finMs)
                        .put("estado", recorrido.estado).put("enviadas", recorrido.enviadas)
                        .put("pendientes", recorrido.pendientes)
                        .put("rechazadas", recorrido.rechazadas)
                        .put("ultima", recorrido.ultima == null ? "" : recorrido.ultima)
                        .put("ultimaMs", recorrido.ultimaMs)
                        .put("ruta", rutaJSON(recorrido.ruta)));
            }
            prefs.edit().putString(CLAVE, o.toString()).apply();
        } catch (JSONException e) {
            // No debería pasar: solo se meten tipos básicos
        }
    }

    // --------------------------------------------------------------
    // - o: ObjetoJson
    //       -->
    //     cargar() -->
    //       <--
    //   0 | ErrorDatos
    // --------------------------------------------------------------
    private void cargar(JSONObject o) throws JSONException {
        token = o.isNull("token") ? null : o.getString("token");
        JSONObject u = o.optJSONObject("usuario");
        usuario = u == null ? null : usuarioDeJSON(u);
        JSONObject c = o.optJSONObject("cuenta");
        if (c != null) {
            cuenta = new Cuenta();
            cuenta.puntos = c.getInt("puntos");
            JSONArray h = c.getJSONArray("historial");
            for (int i = 0; i < h.length(); i++) {
                JSONObject m = h.getJSONObject(i);
                cuenta.historial.add(new Movimiento(m.getString("fecha"), m.optString("fechaIso", null),
                        m.getInt("min"), m.getInt("minParque"),
                        m.getInt("desc"), m.getInt("pts"), m.isNull("canje") ? null : m.getString("canje"),
                        m.isNull("nota") ? null : m.getString("nota"),
                        ResumenRecorrido.deJSON(m.optJSONObject("rec"))));
            }
            JSONArray cj = c.getJSONArray("canjes");
            for (int i = 0; i < cj.length(); i++) {
                JSONObject x = cj.getJSONObject(i);
                cuenta.canjes.add(new Canje(x.getString("codigo"), x.getString("regalo"), x.getString("fecha"),
                        x.getString("caduca"), x.getString("estado")));
            }
            JSONArray hoy = c.getJSONArray("hoy");
            cuenta.hoyMin = hoy.getInt(0);
            cuenta.hoyMinParque = hoy.getInt(1);
            cuenta.hoyDescartados = hoy.getInt(2);
            cuenta.hoyPuntos = hoy.getInt(3);
            cuenta.hoyRecorrido = ResumenRecorrido.deJSON(c.optJSONObject("hoyRec"));
            JSONArray r = c.getJSONArray("reglas");
            cuenta.minPorPunto = r.getInt(0);
            cuenta.multParque = r.getInt(1);
            cuenta.maxDia = r.getInt(2);
        }
        sensorPrestado = o.isNull("sensor") ? null : o.getString("sensor");
        prestamoHasta = o.optLong("sensorHasta", 0);
        JSONArray rg = o.getJSONArray("regalos");
        for (int i = 0; i < rg.length(); i++) {
            JSONObject g = rg.getJSONObject(i);
            regalos.add(new Regalo(g.getString("id"), g.getString("nombre"), g.getInt("coste"), g.getInt("stock")));
        }
        cargarLocales(o);
        JSONObject av = o.optJSONObject("alertaAvisada");
        if (av != null) {
            JSONArray k = av.names();
            for (int i = 0; k != null && i < k.length(); i++) {
                alertaAvisada.put(k.getString(i), av.getLong(k.getString(i)));
            }
        }
        JSONArray avisos = o.optJSONArray("avisosPendientes");
        for (int i = 0; token != null && avisos != null && i < avisos.length(); i++) {
            avisosPendientes.add(avisos.getJSONObject(i));
        }
        seguimientoPendiente = o.optBoolean("segPendiente", false);
        fusionarSeguimiento = o.optBoolean("segFusionar", false);
        if (o.has("recorrido")) {
            JSONObject r = o.getJSONObject("recorrido");
            recorrido = new Recorrido(r.getString("codigo"), r.getString("inicio"));
            recorrido.inicioMs = r.optLong("inicioMs");
            recorrido.finMs = r.optLong("finMs");
            recorrido.estado = r.getString("estado");
            recorrido.enviadas = r.getInt("enviadas");
            recorrido.pendientes = r.getInt("pendientes");
            recorrido.rechazadas = r.optInt("rechazadas");
            recorrido.ultima = r.getString("ultima").isEmpty() ? null : r.getString("ultima");
            recorrido.ultimaMs = r.getLong("ultimaMs");
            JSONArray ruta = r.optJSONArray("ruta");
            for (int i = 0; ruta != null && i < ruta.length(); i++) {
                JSONArray p = ruta.getJSONArray(i);
                // Antes se guardaban [lat, lng, ozono, temperatura, ruido] o solo las coordenadas.
                double temp = p.optDouble(p.length() >= 4 ? 3 : 2, Double.NaN);
                recorrido.ruta.add(new double[]{p.getDouble(0), p.getDouble(1), temp});
            }
            if (!recorrido.ruta.isEmpty()) recorrido.medir(recorrido.ruta.get(recorrido.ruta.size() - 1)[2]);
        }
    }

    // favoritos, alertas y bienvenida (iguales en la versión 1 y la 2)
    // --------------------------------------------------------------
    // - o: ObjetoJson
    //       -->
    //     cargarLocales() -->
    //       <--
    //   0 | ErrorDatos
    // --------------------------------------------------------------
    private void cargarLocales(JSONObject o) throws JSONException {
        JSONArray fv = o.optJSONArray("favoritos");
        for (int i = 0; fv != null && i < fv.length(); i++) {
            favoritos.add(fv.getString(i));
        }
        JSONArray al = o.optJSONArray("alertas");
        for (int i = 0; al != null && i < al.length(); i++) {
            JSONObject a = al.getJSONObject(i);
            Alerta alerta = new Alerta(a.getString("zona"), Magnitud.desdeId(a.getString("mag")),
                    a.getString("cond"), a.getString("valor"));
            alertas.put(alerta.clave(), alerta);
        }
        onboardingVisto = o.optBoolean("onboarding", false);
        huellaActiva = o.optBoolean("huella", false);
        huellaPreguntada = o.optBoolean("huellaPreguntada", false);
    }

    // Versión 1 (datos de demostración en el móvil): solo se conservan
    // favoritos, alertas y la bienvenida. Las cuentas ahora son del servidor.
    // --------------------------------------------------------------
    // # Solo recupera preferencias locales del formato anterior.
    // # effects: actualiza la caché persistente.
    // - o: ObjetoJson
    //       -->
    //     cargarV1() -->
    //       <--
    //   0 | ErrorDatos
    // --------------------------------------------------------------
    private void cargarV1(JSONObject o) throws JSONException {
        cargarLocales(o);
        prefs.edit().remove(CLAVE_V1).apply();
        guardar();
    }
}
