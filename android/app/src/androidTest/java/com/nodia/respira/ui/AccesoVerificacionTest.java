package com.nodia.respira.ui;

import android.os.SystemClock;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public class AccesoVerificacionTest {
    private static final String PENDIENTE = "Correo pendiente de verificación";
    private static final String CLAVE = " Clave12345 ";
    private static final String JSON_PENDIENTE = "{\"error\":\"Debes verificar tu correo electrónico.\",\"codigo\":\"CORREO_PENDIENTE\"}";

    @Test public void soloEl403ConCodigoDeNegocioPermiteReenviar() throws Exception {
        comprobarFalloLogin(401, "{\"error\":\"Correo o contraseña incorrectos.\"}", "Correo o contraseña incorrectos.");
        comprobarFalloLogin(403, "{\"error\":\"Debes verificar tu correo electrónico.\"}", "Debes verificar tu correo electrónico.");
        comprobarFalloLogin(401, JSON_PENDIENTE, "Debes verificar tu correo electrónico.");
    }

    @Test public void reenvio202EsNeutroYAplicaEnfriamiento() throws Exception {
        comprobarReenvio("neutro@example.test", 202, "{\"estado\":\"solicitud_recibida\"}",
                "Si tu cuenta está pendiente de verificación, recibirás un correo.");
    }

    @Test public void muestraLimiteDeReenvio() throws Exception {
        comprobarReenvio("limite@example.test", 429, "{}", "Has realizado demasiadas solicitudes.");
    }

    @Test public void muestraServicioDeReenvioNoDisponible() throws Exception {
        comprobarReenvio("fallo@example.test", 503, "{}", "La verificación de correo no está disponible");
    }

    @Test public void editarCredencialesORotarOcultaElReenvioSinRestaurarClave() throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<LoginActivity> pantalla = abrir("editar@example.test")) {
            presentarPendiente(local);
            pantalla.onActivity(a -> ((EditText) a.findViewById(R.id.verificacion_login_correo)).setText("otro@example.test"));
            onView(withText(PENDIENTE)).check(matches(not(isDisplayed())));
            local.comprobarSinPeticion();
            pantalla.recreate();
            onView(withId(R.id.verificacion_login_clave)).check(matches(withText("")));
            onView(withText(PENDIENTE)).check(matches(not(isDisplayed())));
        }
    }

    private static void comprobarFalloLogin(int status, String json, String mensaje) throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<LoginActivity> pantalla = abrir("invalido@example.test")) {
            local.responder("/sesiones", status, json);
            esperarTexto(mensaje);
            onView(withText(PENDIENTE)).check(matches(not(isDisplayed())));
            pantalla.onActivity(a -> assertNull(Repositorio.obtener(a).token()));
        }
    }

    private static void comprobarReenvio(String correo, int status, String respuesta, String texto) throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<LoginActivity> pantalla = abrir(correo)) {
            presentarPendiente(local);
            onView(withText("Reenviar correo")).perform(scrollTo(), click());
            JSONObject datos = local.responder("/verificaciones/reenviar", status, respuesta);
            assertEquals(2, datos.length());
            assertEquals(correo, datos.getString("email"));
            org.junit.Assert.assertTrue("La clave se envía sin cambios", CLAVE.equals(datos.getString("clave")));
            esperarTexto(texto);
            onView(withText(startsWith("Reenviar en "))).check(matches(not(isEnabled())));
            pantalla.onActivity(a -> assertNull(Repositorio.obtener(a).token()));
            local.comprobarSinPeticion();
        }
    }

    private static ActivityScenario<LoginActivity> abrir(String correo) {
        ActivityScenario<LoginActivity> pantalla = ActivityScenario.launch(LoginActivity.class);
        onView(withId(R.id.verificacion_login_correo)).perform(replaceText(correo));
        onView(withId(R.id.verificacion_login_clave)).perform(replaceText(CLAVE), closeSoftKeyboard());
        onView(withText("Entrar")).perform(scrollTo(), click());
        return pantalla;
    }

    private static void presentarPendiente(ServidorAccesoPrueba local) throws Exception {
        local.responder("/sesiones", 403, JSON_PENDIENTE);
        esperarTexto(PENDIENTE);
    }

    static void esperarTexto(String texto) {
        long hasta = SystemClock.elapsedRealtime() + 8000;
        do {
            try {
                onView(androidx.test.espresso.matcher.ViewMatchers.withText(containsString(texto))).check(matches(isDisplayed()));
                return;
            } catch (AssertionError | NoMatchingViewException esperado) {
                SystemClock.sleep(60);
            }
        } while (SystemClock.elapsedRealtime() < hasta);
        fail("No apareció el mensaje esperado: " + texto);
    }
}
