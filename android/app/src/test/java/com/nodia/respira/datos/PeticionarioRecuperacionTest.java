package com.nodia.respira.datos;

import com.nodia.respira.ble.PeticionarioREST;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class PeticionarioRecuperacionTest {
    @Test public void postLocalAsincronoSinTokenYConRetryAfter() throws Exception {
        try (Servidor local = new Servidor("429 QA", "Retry-After: 42\r\n")) {
            Thread llamante = Thread.currentThread();
            CompletableFuture<String> respuesta = new CompletableFuture<>();
            String cuerpo = "{\"email\":\"persona@example.test\"}";
            new PeticionarioREST().postPublico(local.url(), cuerpo, (codigo, texto, espera) ->
                    respuesta.complete(codigo + ":" + espera + ":" + (Thread.currentThread() != llamante)));
            assertEquals("429:42:true", respuesta.get(5, TimeUnit.SECONDS));
            assertEquals("POST /recuperaciones HTTP/1.1", local.primeraLinea);
            assertEquals(cuerpo, local.cuerpo);
            assertFalse(local.llevaToken);
        }
    }

    @Test public void noSigueRedireccionesQueReenviarianElCorreo() throws Exception {
        try (Servidor local = new Servidor("307 QA", "Location: /otra\r\n")) {
            CompletableFuture<Integer> respuesta = new CompletableFuture<>();
            new PeticionarioREST().postPublico(local.url(), "{}", (codigo, texto, espera) -> respuesta.complete(codigo));
            assertEquals(Integer.valueOf(307), respuesta.get(5, TimeUnit.SECONDS));
            assertEquals(1, local.peticiones.get());
        }
    }

    @Test public void diferenciaTimeoutDeConexionRechazada() throws Exception {
        String url;
        try (Servidor local = new Servidor(null, "")) {
            url = local.url();
            CompletableFuture<Integer> respuesta = new CompletableFuture<>();
            new PeticionarioREST().postPublico(url, "{}", (codigo, texto, espera) -> respuesta.complete(codigo));
            assertEquals(Integer.valueOf(-2), respuesta.get(14, TimeUnit.SECONDS));
        }
        CompletableFuture<Integer> rechazo = new CompletableFuture<>();
        new PeticionarioREST().postPublico(url, "{}", (codigo, texto, espera) -> rechazo.complete(codigo));
        assertEquals(Integer.valueOf(-1), rechazo.get(5, TimeUnit.SECONDS));
    }

    private static final class Servidor implements AutoCloseable {
        private final ServerSocket socket;
        private final Thread hilo;
        private final CountDownLatch cerrar = new CountDownLatch(1);
        final AtomicInteger peticiones = new AtomicInteger();
        volatile String primeraLinea;
        volatile String cuerpo;
        volatile boolean llevaToken;

        Servidor(String estado, String cabeceras) throws Exception {
            socket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
            hilo = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket cliente = socket.accept()) {
                        cliente.setSoTimeout(2000);
                        BufferedReader r = new BufferedReader(new InputStreamReader(cliente.getInputStream(), StandardCharsets.UTF_8));
                        primeraLinea = r.readLine();
                        int longitud = 0;
                        for (String linea; (linea = r.readLine()) != null && !linea.isEmpty();) {
                            String inferior = linea.toLowerCase(java.util.Locale.ROOT);
                            if (inferior.startsWith("content-length:")) longitud = Integer.parseInt(linea.substring(15).trim());
                            if (inferior.startsWith("x-respira-token:")) llevaToken = true;
                        }
                        char[] datos = new char[longitud];
                        for (int i = 0; i < longitud; i++) datos[i] = (char) r.read();
                        cuerpo = new String(datos);
                        peticiones.incrementAndGet();
                        if (estado == null) cerrar.await(15, TimeUnit.SECONDS);
                        else {
                            String respuesta = "HTTP/1.1 " + estado + "\r\n" + cabeceras
                                    + "Content-Length: 0\r\nConnection: close\r\n\r\n";
                            cliente.getOutputStream().write(respuesta.getBytes(StandardCharsets.UTF_8));
                        }
                    } catch (Exception e) { return; }
                }
            }, "servidor-recuperacion-qa");
            hilo.start();
        }

        String url() { return "http://127.0.0.1:" + socket.getLocalPort() + "/recuperaciones"; }

        @Override public void close() throws Exception {
            cerrar.countDown();
            socket.close();
            hilo.join(3000);
        }
    }
}
