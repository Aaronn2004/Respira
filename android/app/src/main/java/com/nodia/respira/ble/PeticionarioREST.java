package com.nodia.respira.ble;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// # Ausente representa la ausencia lógica (null en el código).
// # ErrorDatos = { detalle: Text }; fallo al leer o interpretar datos.

// ==============================================================
// PeticionarioREST: hace peticiones HTTP en un hilo aparte
// (Android no deja usar la red en el hilo principal).
// ==============================================================
public class PeticionarioREST {

    public interface RespuestaREST {
        // --------------------------------------------------------------
        // # effects: entrega el resultado a quien recibe la respuesta.
        // + codigo: Z, cuerpo: Text
        //       -->
        //     callback() -->
        // --------------------------------------------------------------
        void callback(int codigo, String cuerpo);
    }

    public interface RespuestaConCabecera {
        void callback(int codigo, String cuerpo, String retryAfter);
    }

    private static final ExecutorService hilos = Executors.newSingleThreadExecutor();

    // --------------------------------------------------------------
    // # La respuesta llega desde el hilo de red; el código -1 representa un fallo de conexión.
    // # effects: accede a la red; entrega el resultado de forma asíncrona.
    // + metodo: Text, url_destino: Text, cuerpo: Text | Ausente
    //       -->
    //     hacerPeticionREST() <--
    //       <--
    //   (codigo: Z, cuerpo: Text)
    // --------------------------------------------------------------
    public void hacerPeticionREST(String metodo, String urlDestino, String cuerpo, RespuestaREST laRespuesta) {
        hacerPeticionREST(metodo, urlDestino, cuerpo, null, laRespuesta);
    }

    // --------------------------------------------------------------
    // # La respuesta llega desde el hilo de red; el código -1 representa un fallo de conexión.
    // # effects: accede a la red; entrega el resultado de forma asíncrona.
    // + metodo: Text, url_destino: Text, cuerpo: Text | Ausente, token: Text | Ausente
    //       -->
    //     hacerPeticionREST() <--
    //       <--
    //   (codigo: Z, cuerpo: Text)
    // --------------------------------------------------------------
    public void hacerPeticionREST(String metodo, String urlDestino, String cuerpo, String token, RespuestaREST laRespuesta) {
        enviar(metodo, urlDestino, cuerpo, token, false,
                (codigo, texto, retryAfter) -> laRespuesta.callback(codigo, texto));
    }

    /** POST público que no debe reenviar sus datos por redirecciones ni reintentos de autenticación. */
    public void postPublico(String urlDestino, String cuerpo, RespuestaConCabecera respuesta) {
        enviar("POST", urlDestino, cuerpo, null, true, respuesta);
    }

    private void enviar(String metodo, String urlDestino, String cuerpo, String token,
                        boolean estricto, RespuestaConCabecera respuesta) {
        hilos.execute(() -> {
            HttpURLConnection conexion = null;
            try {
                conexion = (HttpURLConnection) new URL(urlDestino).openConnection();
                conexion.setRequestMethod(metodo);
                conexion.setConnectTimeout(5000);
                conexion.setReadTimeout(10000);
                if (estricto) conexion.setInstanceFollowRedirects(false);
                conexion.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conexion.setRequestProperty("Accept", "application/json");
                if (token != null) {
                    conexion.setRequestProperty("X-Respira-Token", token);
                }

                if (cuerpo != null) {
                    byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
                    conexion.setDoOutput(true);
                    if (estricto) conexion.setFixedLengthStreamingMode(datos.length);
                    try (OutputStream salida = conexion.getOutputStream()) {
                        salida.write(datos);
                    }
                }

                int codigo = conexion.getResponseCode();
                InputStream entrada = codigo < 400 ? conexion.getInputStream() : conexion.getErrorStream();
                respuesta.callback(codigo, leerTodo(entrada), estricto ? conexion.getHeaderField("Retry-After") : null);
            } catch (Exception error) {
                int codigo = estricto && error instanceof SocketTimeoutException ? -2 : -1;
                respuesta.callback(codigo, estricto ? "" : error.toString(), null);
            } finally {
                if (conexion != null) {
                    conexion.disconnect();
                }
            }
        });
    }

    // --------------------------------------------------------------
    // # effects: consume y cierra el flujo de entrada.
    // - entrada: [Z] | Ausente
    //       -->
    //     leerTodo() --x
    //       <--
    //   Text | ErrorDatos
    // --------------------------------------------------------------
    private static String leerTodo(InputStream entrada) throws java.io.IOException {
        if (entrada == null) {
            return "";
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int leidos;
        while ((leidos = entrada.read(buffer)) != -1) {
            bytes.write(buffer, 0, leidos);
        }
        entrada.close();
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
}
