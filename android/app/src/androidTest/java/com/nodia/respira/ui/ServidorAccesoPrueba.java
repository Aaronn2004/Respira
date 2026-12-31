package com.nodia.respira.ui;

import com.nodia.respira.BuildConfig;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Solo para el APK de QA y el servidor simulado de cada prueba. */
final class ServidorAccesoPrueba implements AutoCloseable {
    private static final int PUERTO = 19093;
    private final ServerSocket local;

    static void comprobarDestino() {
        assertEquals("com.nodia.respira.s04t02qa", BuildConfig.APPLICATION_ID);
        assertEquals("http://127.0.0.1:" + PUERTO + "/api/index.php", BuildConfig.URL_SERVIDOR);
    }

    ServidorAccesoPrueba() throws Exception {
        comprobarDestino();
        local = new ServerSocket();
        local.setReuseAddress(true);
        local.bind(new java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PUERTO), 1);
    }

    JSONObject responder(String ruta, int codigo, String json) throws Exception {
        local.setSoTimeout(5000);
        try (Socket conexion = local.accept()) {
            conexion.setSoTimeout(5000);
            BufferedReader entrada = new BufferedReader(new InputStreamReader(conexion.getInputStream(), StandardCharsets.UTF_8));
            assertTrue(entrada.readLine().startsWith("POST /api/index.php" + ruta + " "));
            int longitud = 0;
            for (String linea; (linea = entrada.readLine()) != null && !linea.isEmpty(); ) {
                if (linea.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                    longitud = Integer.parseInt(linea.substring(15).trim());
                }
                assertTrue("La petición es sin sesión", !linea.regionMatches(true, 0, "X-Respira-Token:", 0, 15));
            }
            // Los cuerpos de estos tests son ASCII. No se imprimen ni se persisten.
            char[] cuerpo = new char[longitud];
            for (int leidos = 0; leidos < longitud; ) {
                int n = entrada.read(cuerpo, leidos, longitud - leidos);
                assertTrue("La petición debe contener el cuerpo JSON completo", n > 0);
                leidos += n;
            }
            byte[] respuesta = json.getBytes(StandardCharsets.UTF_8);
            conexion.getOutputStream().write(("HTTP/1.1 " + codigo + " QA\r\nContent-Type: application/json\r\n"
                    + "Content-Length: " + respuesta.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            conexion.getOutputStream().write(respuesta);
            return new JSONObject(new String(cuerpo));
        }
    }

    void comprobarSinPeticion() throws Exception {
        local.setSoTimeout(700);
        try (Socket inesperada = local.accept()) {
            fail("No se esperaba una petición de autenticación");
        } catch (SocketTimeoutException esperada) {
            // No se abrió una conexión de autenticación.
        }
    }

    @Override public void close() throws java.io.IOException {
        local.close();
    }
}
