package com.nodia.respira.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.ResultadoRecuperacion;
import com.nodia.respira.datos.Usuario;

/** Solicita un enlace de recuperación sin modificar la sesión. */
public class RecuperarActivity extends AppCompatActivity {
    private static final String EXTRA_CORREO = "recuperar.correo";
    private static final String EXTRA_CUENTA = "recuperar.desdeCuenta";
    private static final String ESTADO_CORREO = "recuperar.correoEditado";
    private static final String ESTADO_USUARIO = "recuperar.usuarioOrigen";
    private static final String ESTADO_VALIDADO = "recuperar.validado";
    private TextInputLayout correo;
    private TextInputEditText entrada;
    private MaterialButton enviar;
    private ProgressBar progreso;
    private TextView resultado;
    private SolicitudRecuperacion solicitud;
    private final Runnable actualizarEspera = this::pintarEstado;
    private boolean desdeCuenta, validado;
    private String usuarioOrigen;

    public static void abrirDesdeLogin(Context contexto, String email) {
        contexto.startActivity(new Intent(contexto, RecuperarActivity.class)
                .putExtra(EXTRA_CORREO, FormularioRecuperacion.correoInicial(email)));
    }

    public static void abrirDesdeCuenta(Context contexto) {
        contexto.startActivity(new Intent(contexto, RecuperarActivity.class).putExtra(EXTRA_CUENTA, true));
    }

    @Override protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        desdeCuenta = getIntent().getBooleanExtra(EXTRA_CUENTA, false);
        String inicial;
        if (desdeCuenta) {
            // La identidad procede de la sesión, nunca de un correo recibido en el Intent.
            Usuario u = Repositorio.obtener(this).usuario();
            usuarioOrigen = estado == null ? (u == null ? null : u.id) : estado.getString(ESTADO_USUARIO);
            if (!cuentaValida(u)) { finish(); return; }
            inicial = u.email;
        } else {
            inicial = estado == null ? getIntent().getStringExtra(EXTRA_CORREO) : estado.getString(ESTADO_CORREO);
        }
        validado = estado != null && estado.getBoolean(ESTADO_VALIDADO, false);
        LinearLayout c = Ui.pantalla(this, getString(R.string.recuperar_titulo));
        Ui.parrafo(c, getString(R.string.recuperar_explicacion));
        correo = Ui.campo(c, getString(R.string.recuperar_correo_etiqueta),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        entrada = (TextInputEditText) correo.getEditText();
        entrada.setId(R.id.recuperar_correo);
        entrada.setMinHeight(Ui.dp(this, 48));
        entrada.setText(FormularioRecuperacion.correoInicial(inicial));
        entrada.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (desdeCuenta) {
            correo.setHelperText(getString(R.string.recuperar_correo_cuenta));
            entrada.setKeyListener(null);
            entrada.setCursorVisible(false);
            entrada.setTextIsSelectable(true);
            entrada.setShowSoftInputOnFocus(false);
            // No restaurar texto de otra cuenta desde el estado de la jerarquía Android.
            entrada.setSaveEnabled(false);
            entrada.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        } else {
            entrada.setOnFocusChangeListener((v, foco) -> { if (!foco) validar(); });
            entrada.setOnEditorActionListener((v, accion, evento) -> {
                if (accion == EditorInfo.IME_ACTION_DONE) { validar(); return true; }
                return false;
            });
            entrada.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (validado) validar();
                    else pintarEstado();
                }
                @Override public void afterTextChanged(Editable s) { }
            });
        }
        enviar = Ui.boton(c, getString(R.string.recuperar_enviar_texto), Ui.BOTON_LLENO, v -> solicitar());
        enviar.setId(R.id.recuperar_enviar);
        progreso = new ProgressBar(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24));
        lp.topMargin = Ui.dp(this, 12);
        progreso.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        c.addView(progreso, lp);
        resultado = Ui.parrafo(c, "");
        resultado.setId(R.id.recuperar_resultado);
        resultado.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Ui.boton(c, getString(R.string.recuperar_volver), Ui.BOTON_TEXTO, v -> finish());
        solicitud = new ViewModelProvider(this).get(SolicitudRecuperacion.class);
        solicitud.observar().observe(this, estadoSolicitud -> {
            if (desdeCuenta && !cuentaValida(Repositorio.obtener(this).usuario())) { finish(); return; }
            pintarEstado();
        });
        pintarEstado();
    }

    private boolean cuentaValida(Usuario usuario) {
        return usuario != null && usuario.id.equals(usuarioOrigen) && Repositorio.obtener(this).haySesion();
    }

    private void validar() {
        validado = true;
        pintarEstado();
    }

    private void solicitar() {
        validar();
        String email = Ui.leer(correo);
        if (FormularioRecuperacion.validarCorreo(email) != null) return;
        Repositorio repo = Repositorio.obtener(this);
        if (desdeCuenta && !cuentaValida(repo.usuario())) { finish(); return; }
        solicitud.enviar(email, repo::solicitarRecuperacion);
    }

    private void pintarEstado() {
        if (solicitud == null || isFinishing() || isDestroyed()) return;
        SolicitudRecuperacion.Estado estado = solicitud.actual();
        String email = Ui.leer(correo);
        FormularioRecuperacion.ErrorCorreo error = FormularioRecuperacion.validarCorreo(email);
        boolean mismoCorreo = email.equalsIgnoreCase(estado.correo);
        int mensaje = error == FormularioRecuperacion.ErrorCorreo.VACIO ? R.string.recuperar_error_vacio
                : error == FormularioRecuperacion.ErrorCorreo.LARGO ? R.string.recuperar_error_largo
                : R.string.recuperar_error_formato;
        boolean errorServidor = mismoCorreo && estado.resultado != null
                && estado.resultado.estado == ResultadoRecuperacion.Estado.CORREO_INVALIDO;
        correo.setError(validado && error != null ? getString(mensaje)
                : errorServidor ? getString(R.string.recuperar_error_formato) : null);
        long ahora = System.currentTimeMillis();
        enviar.setEnabled(error == null && estado.permiteEnviar(email, ahora));
        enviar.setText(estado.enviando ? R.string.recuperar_enviando : R.string.recuperar_enviar_texto);
        if (!desdeCuenta) entrada.setEnabled(!estado.enviando);
        progreso.setVisibility(estado.enviando ? View.VISIBLE : View.GONE);
        int texto = estado.enviando ? R.string.recuperar_enviando : 0;
        long espera = estado.resultado == null ? 0 : estado.resultado.reintentarDesde - ahora;
        if (estado.resultado != null && (mismoCorreo || espera > 0) && !errorServidor) {
            texto = mensajeResultado(estado.resultado.estado);
        }
        resultado.setVisibility(texto == 0 ? View.GONE : View.VISIBLE);
        if (texto != 0 && !getString(texto).contentEquals(resultado.getText())) resultado.setText(texto);
        enviar.removeCallbacks(actualizarEspera);
        if (espera > 0 && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
            enviar.postDelayed(actualizarEspera, Math.min(espera, 60000));
        }
    }

    private static int mensajeResultado(ResultadoRecuperacion.Estado estado) {
        switch (estado) {
            case ACEPTADA: return R.string.recuperar_aceptada;
            case INVALIDA: return R.string.recuperar_error_peticion;
            case LIMITADA: return R.string.recuperar_limitada;
            case NO_DISPONIBLE: return R.string.recuperar_no_disponible;
            case CONEXION: return R.string.recuperar_conexion;
            case TIMEOUT: return R.string.recuperar_timeout;
            default: return R.string.recuperar_error_servidor;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (desdeCuenta && correo != null) {
            Usuario u = Repositorio.obtener(this).usuario();
            if (!cuentaValida(u)) { finish(); return; }
            correo.getEditText().setText(FormularioRecuperacion.correoInicial(u.email));
        }
        pintarEstado();
    }

    @Override protected void onStop() {
        if (enviar != null) enviar.removeCallbacks(actualizarEspera);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle estado) {
        if (correo != null && !desdeCuenta) estado.putString(ESTADO_CORREO, Ui.leer(correo));
        estado.putString(ESTADO_USUARIO, usuarioOrigen);
        estado.putBoolean(ESTADO_VALIDADO, validado);
        super.onSaveInstanceState(estado);
    }
}
