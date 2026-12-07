package com.nodia.respira.ui;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.BuildConfig;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.Usuario;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

/**
 * Solo fixtures en memoria. Ejecutar en instalación limpia y aislada, con clave Maps vacía y
 * URL_SERVIDOR=http://127.0.0.1:19092/api/index.php. La prueba escucha dentro del dispositivo.
 * No usar cerrarSesion() para preparar fixtures: ese método puede enviar una petición real.
 */
@RunWith(AndroidJUnit4.class)
public class RecuperarActivityTest {
    private final Instrumentation i = InstrumentationRegistry.getInstrumentation();
    private final Context contexto = i.getTargetContext();
    private boolean aislado;

    @Before public void entornoAislado() {
        assertEquals("http://127.0.0.1:19092/api/index.php", BuildConfig.URL_SERVIDOR);
        assertTrue(BuildConfig.APPLICATION_ID.endsWith(".app01bqa"));
        assertFalse(BuildConfig.HAY_CLAVE_MAPS);
        aislado = true;
        sesion(null);
    }

    @After public void limpiarFixture() { if (aislado) sesion(null); }

    private void sesion(Usuario usuario) {
        i.runOnMainSync(() -> {
            try {
                Repositorio repo = Repositorio.obtener(contexto);
                synchronized (repo) {
                    java.lang.reflect.Field perfil = Repositorio.class.getDeclaredField("usuario");
                    java.lang.reflect.Field token = Repositorio.class.getDeclaredField("token");
                    perfil.setAccessible(true); token.setAccessible(true);
                    perfil.set(repo, usuario);
                    token.set(repo, usuario == null ? null : "fixture-local-sin-validez");
                }
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
    }

    private Activity abrir(Runnable accion) {
        Instrumentation.ActivityMonitor monitor = i.addMonitor(RecuperarActivity.class.getName(), null, false);
        try {
            accion.run();
            Activity actividad = i.waitForMonitorWithTimeout(monitor, 5000);
            assertNotNull("Debe abrir recuperación, incluso sin sesión", actividad);
            return actividad;
        } finally { i.removeMonitor(monitor); }
    }

    @Test public void loginPrellenaCorreoYVolverConservaFormulario() {
        try (ActivityScenario<LoginActivity> escenario = ActivityScenario.launch(LoginActivity.class)) {
            onView(withHint("Correo")).perform(replaceText("persona@example.org"), closeSoftKeyboard());
            Activity recuperacion = abrir(() -> onView(withText(R.string.recuperar_acceso_login)).perform(click()));
            i.runOnMainSync(() -> {
                assertEquals("persona@example.org", ((EditText) recuperacion.findViewById(R.id.recuperar_correo)).getText().toString());
                assertTrue(recuperacion.findViewById(R.id.recuperar_enviar).isEnabled());
                assertFalse(AccesoSesion.requiereSesion(recuperacion));
                assertTrue(AccesoSesion.requiereSesion(new CuentaActivity()));
                assertTrue(AccesoSesion.requiereSesion(new MainActivity()));
            });
            onView(withText(R.string.recuperar_volver)).perform(scrollTo(), click());
            escenario.onActivity(a -> assertFalse(a.isFinishing()));
            onView(withHint("Correo")).check(androidx.test.espresso.assertion.ViewAssertions.matches(withText("persona@example.org")));
            assertFalse(Repositorio.obtener(contexto).haySesion());
        }
    }

    @Test public void cuentaUsaCorreoActualSoloLecturaSinCerrarSesion() throws Exception {
        for (String rol : new String[]{Usuario.VECINO, Usuario.TRABAJADOR}) {
            Usuario u = new Usuario(Usuario.TRABAJADOR.equals(rol) ? "T-9999" : "U-99999", "Prueba", "cuenta@example.org", rol);
            sesion(u);
            try (Servidor local = new Servidor(); ActivityScenario<CuentaActivity> escenario = ActivityScenario.launch(CuentaActivity.class)) {
                Activity recuperacion = abrir(() -> onView(withText(R.string.recuperar_titulo)).perform(scrollTo(), click()));
                i.runOnMainSync(() -> {
                    EditText correo = recuperacion.findViewById(R.id.recuperar_correo);
                    assertEquals(u.email, correo.getText().toString());
                    assertNull(correo.getKeyListener());
                    assertFalse(correo.isSaveEnabled());
                    assertSame(u, Repositorio.obtener(contexto).usuario());
                    assertTrue(Repositorio.obtener(contexto).haySesion());
                });
                onView(withId(R.id.recuperar_enviar)).perform(scrollTo(), click());
                assertTrue(local.recibida.await(5, TimeUnit.SECONDS));
                local.liberar.countDown();
                esperarTexto(recuperacion, R.string.recuperar_aceptada);
                assertEquals("{\"email\":\"cuenta@example.org\"}", local.cuerpo);
                assertFalse(local.llevaToken);
                assertSame(u, Repositorio.obtener(contexto).usuario());
                assertEquals("fixture-local-sin-validez", Repositorio.obtener(contexto).token());
                onView(withText(R.string.recuperar_volver)).perform(scrollTo(), click());
                escenario.onActivity(a -> assertFalse(a.isFinishing()));
                assertSame(u, Repositorio.obtener(contexto).usuario());
            }
        }
    }

    @Test public void desbloqueaElBotonSoloConCorreoValido() {
        try (ActivityScenario<RecuperarActivity> escenario = ActivityScenario.launch(RecuperarActivity.class)) {
            escenario.onActivity(a -> {
                EditText entrada = a.findViewById(R.id.recuperar_correo);
                View padre = entrada;
                while (!(padre instanceof TextInputLayout)) padre = (View) padre.getParent();
                TextInputLayout campo = (TextInputLayout) padre;
                entrada.onEditorAction(EditorInfo.IME_ACTION_DONE);
                assertEquals(a.getString(R.string.recuperar_error_vacio), campo.getError().toString());
                entrada.setText("invalido");
                assertEquals(a.getString(R.string.recuperar_error_formato), campo.getError().toString());
                entrada.setText("valido@example.org");
                assertNull(campo.getError());
                View enviar = a.findViewById(R.id.recuperar_enviar);
                assertTrue(enviar.isEnabled());
                assertFalse(Repositorio.obtener(a).haySesion());
            });
        }
    }

    @Test public void recreacionConservaElCorreoEditado() {
        try (ActivityScenario<RecuperarActivity> escenario = ActivityScenario.launch(RecuperarActivity.class)) {
            escenario.onActivity(a -> ((EditText) a.findViewById(R.id.recuperar_correo)).setText("editado@example.org"));
            escenario.recreate();
            escenario.onActivity(a -> {
                assertEquals("editado@example.org", ((EditText) a.findViewById(R.id.recuperar_correo)).getText().toString());
                assertTrue(a.findViewById(R.id.recuperar_enviar).isEnabled());
            });
        }
    }

    @Test public void doblePulsacionRotacionYRespuestaAceptadaConUnaSolaPeticion() throws Exception {
        try (Servidor local = new Servidor(); ActivityScenario<RecuperarActivity> escenario = ActivityScenario.launch(RecuperarActivity.class)) {
            enviar(escenario, "persona@example.test");
            assertTrue(local.recibida.await(5, TimeUnit.SECONDS));
            escenario.recreate();
            escenario.onActivity(a -> {
                assertFalse(a.findViewById(R.id.recuperar_enviar).isEnabled());
                assertEquals(a.getString(R.string.recuperar_enviando), ((TextView) a.findViewById(R.id.recuperar_enviar)).getText());
            });
            local.liberar.countDown();
            esperarResultado(escenario, R.string.recuperar_aceptada);
            assertEquals(1, local.peticiones.get());
            assertEquals("{\"email\":\"persona@example.test\"}", local.cuerpo);
            assertFalse(local.llevaToken);
            assertFalse(Repositorio.obtener(contexto).haySesion());
        }
    }

    @Test public void errorRestauraBotonYVolverNoVuelveAEnviar() throws Exception {
        try (Servidor local = new Servidor(); ActivityScenario<RecuperarActivity> escenario = ActivityScenario.launch(RecuperarActivity.class)) {
            local.codigo = 503;
            enviar(escenario, "persona@example.test");
            assertTrue(local.recibida.await(5, TimeUnit.SECONDS));
            local.liberar.countDown();
            esperarResultado(escenario, R.string.recuperar_no_disponible);
            escenario.onActivity(a -> assertTrue(a.findViewById(R.id.recuperar_enviar).isEnabled()));
        }
        try (Servidor local = new Servidor(); ActivityScenario<RecuperarActivity> escenario = ActivityScenario.launch(RecuperarActivity.class)) {
            enviar(escenario, "persona@example.test");
            assertTrue(local.recibida.await(5, TimeUnit.SECONDS));
            onView(withText(R.string.recuperar_volver)).perform(scrollTo(), click());
            local.liberar.countDown();
            assertTrue(local.respondida.await(5, TimeUnit.SECONDS));
            i.waitForIdleSync();
            assertEquals(1, local.peticiones.get());
        }
    }

    private void enviar(ActivityScenario<RecuperarActivity> escenario, String email) {
        escenario.onActivity(a -> {
            ((EditText) a.findViewById(R.id.recuperar_correo)).setText(email);
            View boton = a.findViewById(R.id.recuperar_enviar);
            boton.performClick();
            boton.performClick();
        });
    }

    private void esperarResultado(ActivityScenario<RecuperarActivity> escenario, int recurso) throws Exception {
        Activity[] a = new Activity[1];
        escenario.onActivity(actual -> a[0] = actual);
        esperarTexto(a[0], recurso);
    }

    private void esperarTexto(Activity actividad, int recurso) throws Exception {
        for (int intento = 0; intento < 100; intento++) {
            boolean[] visto = new boolean[1];
            i.runOnMainSync(() -> visto[0] = actividad.getString(recurso).contentEquals(
                    ((TextView) actividad.findViewById(R.id.recuperar_resultado)).getText()));
            if (visto[0]) return;
            Thread.sleep(50);
        }
        fail("No apareció el resultado esperado");
    }

    private static final class Servidor implements AutoCloseable {
        final AtomicInteger peticiones = new AtomicInteger();
        final CountDownLatch recibida = new CountDownLatch(1);
        final CountDownLatch liberar = new CountDownLatch(1);
        final CountDownLatch respondida = new CountDownLatch(1);
        volatile String cuerpo;
        volatile boolean llevaToken;
        volatile int codigo = 202;
        private final ServerSocket socket;
        private final Thread hilo;

        Servidor() throws IOException {
            socket = new ServerSocket(19092, 8, InetAddress.getByName("127.0.0.1"));
            hilo = new Thread(this::atender, "recuperacion-qa");
            hilo.start();
        }

        private void atender() {
            while (!socket.isClosed()) {
                try (Socket cliente = socket.accept()) {
                    cliente.setSoTimeout(2000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(cliente.getInputStream(), StandardCharsets.UTF_8));
                    boolean recuperacion = "POST /api/index.php/recuperaciones HTTP/1.1".equals(r.readLine());
                    int longitud = 0;
                    boolean token = false;
                    for (String linea; (linea = r.readLine()) != null && !linea.isEmpty();) {
                        String inferior = linea.toLowerCase(java.util.Locale.ROOT);
                        if (inferior.startsWith("content-length:")) longitud = Integer.parseInt(linea.substring(15).trim());
                        if (inferior.startsWith("x-respira-token:")) token = true;
                    }
                    if (recuperacion) {
                        StringBuilder datos = new StringBuilder();
                        while (datos.length() < longitud) {
                            int siguiente = r.read();
                            if (siguiente == -1) break;
                            datos.append((char) siguiente);
                        }
                        cuerpo = datos.toString();
                        llevaToken = token;
                        peticiones.incrementAndGet();
                        recibida.countDown();
                        liberar.await(8, TimeUnit.SECONDS);
                    }
                    String cabecera = "HTTP/1.1 " + (recuperacion ? codigo : 404)
                            + " QA\r\nConnection: close\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}";
                    cliente.getOutputStream().write(cabecera.getBytes(StandardCharsets.UTF_8));
                    if (recuperacion) respondida.countDown();
                } catch (IOException e) {
                    if (socket.isClosed()) return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        @Override public void close() throws Exception {
            liberar.countDown();
            socket.close();
            hilo.join(3000);
        }
    }
}
