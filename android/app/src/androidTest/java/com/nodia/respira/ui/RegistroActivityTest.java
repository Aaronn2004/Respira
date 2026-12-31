package com.nodia.respira.ui;

import android.view.View;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Registro contra un servidor de prueba dentro del dispositivo, sin cuentas reales. */
@RunWith(AndroidJUnit4.class)
public class RegistroActivityTest {
    private static final String CLAVE_PRUEBA = " Clave12345 ";

    @Before public void entornoAislado() {
        ServidorAccesoPrueba.comprobarDestino();
    }

    @Test public void confirmacionVaciaMuestraErrorSoloAlEnviar() throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<RegistroActivity> pantalla = abrirFormulario()) {
            pantalla.onActivity(a -> assertNull(campoConfirmacion(a).getError()));
            crearCuenta();
            pantalla.onActivity(a -> {
                assertEquals(a.getString(R.string.registro_confirmacion_vacia), campoConfirmacion(a).getError());
                assertTrue(entrada(a, R.id.registro_confirmacion_entrada).hasFocus());
            });
            local.comprobarSinPeticion();
        }
    }

    @Test public void corrigeElErrorAlEditarCualquieraDeLasDosClaves() throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<RegistroActivity> pantalla = abrirFormulario()) {
            pantalla.onActivity(a -> {
                EditText clave = entrada(a, R.id.registro_clave_entrada);
                EditText repetida = entrada(a, R.id.registro_confirmacion_entrada);
                repetida.setText(CLAVE_PRUEBA);
                assertNull(campoConfirmacion(a).getError());
                clave.setText(CLAVE_PRUEBA.trim());
                assertEquals(a.getString(R.string.registro_confirmacion_distinta), campoConfirmacion(a).getError());
            });
            crearCuenta();
            pantalla.onActivity(a -> {
                EditText clave = entrada(a, R.id.registro_clave_entrada);
                EditText repetida = entrada(a, R.id.registro_confirmacion_entrada);
                assertEquals(a.getString(R.string.registro_confirmacion_distinta), campoConfirmacion(a).getError());
                assertTrue(repetida.hasFocus());
                repetida.setText(CLAVE_PRUEBA.trim());
                assertNull(campoConfirmacion(a).getError());
                clave.setText(CLAVE_PRUEBA);
                assertEquals(a.getString(R.string.registro_confirmacion_distinta), campoConfirmacion(a).getError());
                clave.setText(CLAVE_PRUEBA.trim());
                assertNull(campoConfirmacion(a).getError());
            });
            local.comprobarSinPeticion();
        }
    }

    @Test public void coincidenciaExactaEnviaSoloLaClaveOriginal() throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<RegistroActivity> pantalla = abrirFormulario()) {
            pantalla.onActivity(a -> entrada(a, R.id.registro_confirmacion_entrada).setText(CLAVE_PRUEBA));
            crearCuenta();
            JSONObject datos = local.responder("/usuarios", 400, "{}");
            assertTrue("La clave se envía sin cambios", CLAVE_PRUEBA.equals(datos.optString("clave")));
            assertTrue(datos.has("nombre") && datos.has("email") && datos.getBoolean("acepta"));
            assertEquals("El contrato conserva sus cuatro campos", 4, datos.length());
        }
    }

    @Test public void altaPendienteConCorreoNoAbreSesionYPermiteIrAlLogin() throws Exception {
        comprobarAlta(true, "Revisa tu correo electrónico");
    }

    @Test public void altaPendienteSinCorreoSePresentaComoCuentaCreada() throws Exception {
        comprobarAlta(false, "Cuenta creada");
    }

    @Test public void unServidorLegadoNoIniciaSesionTrasElAlta() throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<RegistroActivity> pantalla = abrirFormulario()) {
            pantalla.onActivity(a -> entrada(a, R.id.registro_confirmacion_entrada).setText(CLAVE_PRUEBA));
            crearCuenta();
            local.responder("/usuarios", 201, "{\"token\":\"ficticio\",\"usuario\":{\"id\":\"U-10001\","
                    + "\"nombre\":\"vecino\",\"email\":\"vecino@example.test\"}}");
            AccesoVerificacionTest.esperarTexto("El servidor no es compatible con esta versión de Respira.");
            comprobarSinSesion(pantalla);
        }
    }

    private static void comprobarAlta(boolean correo, String titulo) throws Exception {
        try (ServidorAccesoPrueba local = new ServidorAccesoPrueba(); ActivityScenario<RegistroActivity> pantalla = abrirFormulario()) {
            pantalla.onActivity(a -> entrada(a, R.id.registro_confirmacion_entrada).setText(CLAVE_PRUEBA));
            crearCuenta();
            local.responder("/usuarios", 201, "{\"estado\":\"pendiente_verificacion\",\"correo_enviado\":" + correo + "}");
            AccesoVerificacionTest.esperarTexto(titulo);
            pantalla.recreate();
            AccesoVerificacionTest.esperarTexto(titulo);
            comprobarSinSesion(pantalla);
            local.comprobarSinPeticion();
            onView(withText("Ir a iniciar sesión")).perform(click());
            AccesoVerificacionTest.esperarTexto("Entra con tu correo");
            onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.verificacion_login_correo))
                    .check(androidx.test.espresso.assertion.ViewAssertions.matches(withText("vecino@example.test")));
            onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.verificacion_login_clave))
                    .check(androidx.test.espresso.assertion.ViewAssertions.matches(withText("")));
        }
    }

    private static void comprobarSinSesion(ActivityScenario<RegistroActivity> pantalla) {
        pantalla.onActivity(a -> {
            assertNull(Repositorio.obtener(a).token());
            assertNull(Repositorio.obtener(a).usuario());
        });
    }

    private static ActivityScenario<RegistroActivity> abrirFormulario() {
        ActivityScenario<RegistroActivity> pantalla = ActivityScenario.launch(RegistroActivity.class);
        onView(allOf(withHint("Nombre de usuario"), isAssignableFrom(EditText.class)))
                .perform(replaceText("usuarioprueba"));
        onView(allOf(withHint("Correo"), isAssignableFrom(EditText.class)))
                .perform(replaceText("vecino@example.test"), closeSoftKeyboard());
        onView(withText("Acepto los términos de uso y la política de privacidad")).perform(scrollTo(), click());
        pantalla.onActivity(a -> entrada(a, R.id.registro_clave_entrada).setText(CLAVE_PRUEBA));
        return pantalla;
    }

    private static void crearCuenta() {
        onView(allOf(withText("Crear cuenta"), isAssignableFrom(com.google.android.material.button.MaterialButton.class)))
                .perform(scrollTo(), click());
    }

    private static EditText entrada(RegistroActivity a, int id) {
        return a.findViewById(id);
    }

    private static TextInputLayout campoConfirmacion(RegistroActivity a) {
        View padre = entrada(a, R.id.registro_confirmacion_entrada);
        while (!(padre instanceof TextInputLayout)) padre = (View) padre.getParent();
        return (TextInputLayout) padre;
    }

}
