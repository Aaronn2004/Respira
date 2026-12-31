package com.nodia.respira.ui;

import android.content.Intent;
import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.ApiRespira;
import com.nodia.respira.datos.Nivel;
import com.nodia.respira.datos.Reglas;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.Usuario;

// ==============================================================
// Iniciar sesión (APP-10).
// Correo y contraseña; al entrar se ofrece activar la huella (Huella.ofrecer).
// ==============================================================
// --------------------------------------------------------------
// class LoginActivity
// # Acceso con correo y contraseña.
// # AppCompatActivity <--- LoginActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class LoginActivity extends AppCompatActivity {

    private static final String EXTRA_CORREO = "registro.correo";
    private Repositorio repo;
    private TextInputLayout email, clave;
    private TextView errorGlobal;
    private MaterialButton entrar;
    private boolean ofreciendoHuella = false;
    private LinearLayout verificacion;
    private TextView mensajeReenvio;
    private MaterialButton reenviar;
    private boolean reenviando;
    private int revisionCredenciales;
    private final Runnable actualizarReenvio = this::pintarReenvio;

    static void abrirDesdeAlta(RegistroActivity actividad, String correo) {
        actividad.startActivity(new Intent(actividad, LoginActivity.class).putExtra(EXTRA_CORREO, correo.trim()));
        actividad.finish();
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + savedInstanceState: EstadoPantalla | Ausente
    //       -->
    //           onCreate() -->
    // --------------------------------------------------------------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repo = Repositorio.obtener(this);
        LinearLayout c = Ui.pantalla(this, "Iniciar sesión");
        Ui.titulo(c, "Entra con tu correo");
        Ui.parrafo(c, "Inicia sesión para acceder a Respira y consultar el mapa de tu ciudad.");

        errorGlobal = Ui.aviso(c, "", Nivel.ALTO);
        errorGlobal.setVisibility(TextView.GONE);

        email = Ui.campo(c, "Correo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        clave = Ui.campo(c, "Contraseña", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.getEditText().setId(R.id.verificacion_login_correo);
        email.getEditText().setText(getIntent().getStringExtra(EXTRA_CORREO));
        clave.getEditText().setId(R.id.verificacion_login_clave);
        clave.getEditText().setSaveEnabled(false);
        clave.getEditText().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);

        Ui.boton(c, getString(R.string.recuperar_acceso_login), Ui.BOTON_TEXTO,
                v -> RecuperarActivity.abrirDesdeLogin(this, Ui.leer(email)));

        entrar = Ui.boton(c, "Entrar", Ui.BOTON_LLENO, v -> entrar());
        verificacion = Ui.tarjeta(c);
        int relleno = Ui.dp(this, 16);
        verificacion.setPadding(relleno, relleno, relleno, relleno);
        TextView titulo = Ui.texto(verificacion, getString(R.string.verificacion_pendiente), 19, true, R.color.tinta);
        titulo.setAccessibilityHeading(true);
        ((LinearLayout.LayoutParams) titulo.getLayoutParams()).topMargin = 0;
        Ui.parrafo(verificacion, getString(R.string.verificacion_antes_login));
        mensajeReenvio = Ui.parrafo(verificacion, "");
        mensajeReenvio.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        reenviar = Ui.boton(verificacion, getString(R.string.verificacion_reenviar), Ui.BOTON_LLENO, v -> reenviar());
        ((LinearLayout.LayoutParams) reenviar.getLayoutParams()).topMargin = Ui.dp(this, 14);
        Ui.boton(verificacion, getString(R.string.verificacion_volver), Ui.BOTON_TEXTO, v -> {
            ocultarVerificacion();
            clave.getEditText().setText("");
            clave.getEditText().requestFocus();
        });
        ocultarVerificacion();
        TextWatcher cambioCredenciales = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                revisionCredenciales++;
                ocultarVerificacion();
            }
            @Override public void afterTextChanged(Editable s) { }
        };
        email.getEditText().addTextChangedListener(cambioCredenciales);
        clave.getEditText().addTextChangedListener(cambioCredenciales);
        Ui.boton(c, "¿No tienes cuenta? Crear cuenta", Ui.BOTON_TEXTO, v -> {
            startActivity(new Intent(this, RegistroActivity.class));
            finish();
        });
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - txt: Text
    //       -->
    //           mostrarError() -->
    // --------------------------------------------------------------
    private void mostrarError(String txt) {
        errorGlobal.setText(txt);
        errorGlobal.setVisibility(txt == null ? TextView.GONE : TextView.VISIBLE);
    }

    // --------------------------------------------------------------
    // # effects: valida la entrada, solicita la operación al repositorio y actualiza la interfaz
    // -
    //   entrar() -->
    // --------------------------------------------------------------
    private void entrar() {
        if (!entrar.isEnabled()) return;
        String m = Ui.leer(email).trim();
        String p = Ui.leer(clave);
        email.setError(m.isEmpty() ? "Escribe tu correo."
                : !Reglas.esEmail(m) ? "El correo no tiene un formato válido. Ejemplo: nombre@correo.es" : null);
        clave.setError(p.isEmpty() ? "Escribe tu contraseña." : null);
        if (email.getError() != null || clave.getError() != null) {
            return;
        }
        ocupadoLogin(true);
        mostrarError(null);
        ocultarVerificacion();
        int revision = revisionCredenciales;
        repo.iniciarSesion(m, p, () -> pantallaVigente() && revision == revisionCredenciales, this::terminar, e -> {
            ocupadoLogin(false);
            if (e.correoPendiente()) {
                verificacion.setVisibility(View.VISIBLE);
                pintarReenvio();
                InputMethodManager teclado = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (teclado != null) teclado.hideSoftInputFromWindow(clave.getWindowToken(), 0);
                reenviar.post(() -> reenviar.requestRectangleOnScreen(new Rect(0, 0, reenviar.getWidth(), reenviar.getHeight())));
                verificacion.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            } else {
                clave.getEditText().setText("");
                mostrarError(e.mensaje);
            }
        });
    }

    private void ocupadoLogin(boolean ocupado) {
        entrar.setEnabled(!ocupado);
        email.setEnabled(!ocupado);
        clave.setEnabled(!ocupado);
    }

    private boolean pantallaVigente() {
        return !isFinishing() && !isDestroyed();
    }

    private void ocultarVerificacion() {
        verificacion.setVisibility(View.GONE);
        mensajeReenvio.setVisibility(View.GONE);
        reenviar.removeCallbacks(actualizarReenvio);
    }

    private void pintarReenvio() {
        reenviar.removeCallbacks(actualizarReenvio);
        if (!pantallaVigente() || verificacion.getVisibility() != View.VISIBLE) return;
        long espera = repo.esperaReenvioMs(Ui.leer(email));
        reenviar.setEnabled(!reenviando && espera == 0);
        if (reenviando) reenviar.setText(R.string.verificacion_reenviando);
        else if (espera > 0) {
            reenviar.setText(getString(R.string.verificacion_espera, (espera + 999) / 1000));
            reenviar.postDelayed(actualizarReenvio, Math.min(espera, 1000));
        } else reenviar.setText(R.string.verificacion_reenviar);
    }

    private void reenviar() {
        String correo = Ui.leer(email);
        if (verificacion.getVisibility() != View.VISIBLE || reenviando || repo.esperaReenvioMs(correo) > 0) return;
        int revision = revisionCredenciales;
        reenviando = true;
        mensajeReenvio.setVisibility(View.GONE);
        repo.reenviarVerificacion(correo, Ui.leer(clave), () -> resultadoReenvio(revision, R.string.verificacion_reenvio_neutro),
                e -> resultadoReenvio(revision, mensajeFalloReenvio(e.codigo)));
        pintarReenvio();
    }

    private void resultadoReenvio(int revision, int texto) {
        reenviando = false;
        if (!pantallaVigente()) return;
        if (revision == revisionCredenciales && verificacion.getVisibility() == View.VISIBLE) {
            mensajeReenvio.setText(texto);
            mensajeReenvio.setVisibility(View.VISIBLE);
        }
        pintarReenvio();
    }

    private static int mensajeFalloReenvio(int codigo) {
        switch (codigo) {
            case 400: case 401: case 403: return R.string.verificacion_reenvio_datos;
            case 429: return R.string.recuperar_limitada;
            case 503: return R.string.verificacion_no_disponible;
            case -1: return R.string.recuperar_conexion;
            case -2: return R.string.recuperar_timeout;
            default: return R.string.verificacion_error_servidor;
        }
    }
    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - u: Usuario
    //       -->
    //           terminar() -->
    // --------------------------------------------------------------
    private void terminar(Usuario u) {
        clave.getEditText().setText("");
        Toast.makeText(this, "Hola, " + u.nombre, Toast.LENGTH_SHORT).show();
        ofreciendoHuella = true;
        Huella.ofrecer(this, () -> AccesoSesion.abrirPrincipal(this));
    }

    // --------------------------------------------------------------
    // # effects: entra en la app si ya se completó el registro o el acceso.
    // +
    //     onResume() -->
    // --------------------------------------------------------------
    @Override
    protected void onResume() {
        super.onResume();
        // Mientras se ofrece la huella, la ventana de Android pausa y reanuda esta pantalla
        if (repo.haySesion() && !ofreciendoHuella) AccesoSesion.abrirPrincipal(this);
        pintarReenvio();
    }

    @Override protected void onStop() {
        if (!ofreciendoHuella && !entrar.isEnabled()) {
            revisionCredenciales++;
            ocupadoLogin(false);
        }
        reenviar.removeCallbacks(actualizarReenvio);
        super.onStop();
    }
}
