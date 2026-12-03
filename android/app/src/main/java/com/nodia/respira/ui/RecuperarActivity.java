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
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.Usuario;

/** Fase 1: formulario público sin envío, sin API y sin modificación de la sesión. */
public class RecuperarActivity extends AppCompatActivity {
    private static final String EXTRA_CORREO = "recuperar.correo";
    private static final String EXTRA_CUENTA = "recuperar.desdeCuenta";
    private static final String ESTADO_CORREO = "recuperar.correoEditado";
    private static final String ESTADO_USUARIO = "recuperar.usuarioOrigen";
    private static final String ESTADO_VALIDADO = "recuperar.validado";
    private TextInputLayout correo;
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
        Ui.titulo(c, getString(R.string.recuperar_acceso_login));
        Ui.parrafo(c, getString(R.string.recuperar_explicacion));
        correo = Ui.campo(c, getString(R.string.recuperar_correo_etiqueta),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        TextInputEditText entrada = (TextInputEditText) correo.getEditText();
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
                }
                @Override public void afterTextChanged(Editable s) { }
            });
        }
        TextView pendiente = Ui.parrafo(c, getString(R.string.recuperar_pendiente));
        pendiente.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        MaterialButton enviar = Ui.boton(c, getString(R.string.recuperar_enviar_texto), Ui.BOTON_LLENO, null);
        enviar.setId(R.id.recuperar_enviar);
        enviar.setContentDescription(getString(R.string.recuperar_enviar_descripcion));
        enviar.setEnabled(false); // Sin listener ni éxito ficticio: requiere integración posterior.
        Ui.boton(c, getString(R.string.recuperar_volver), Ui.BOTON_TEXTO, v -> finish());
        if (validado) validar();
    }

    private boolean cuentaValida(Usuario usuario) {
        return usuario != null && usuario.id.equals(usuarioOrigen) && Repositorio.obtener(this).haySesion();
    }

    private void validar() {
        validado = true;
        FormularioRecuperacion.ErrorCorreo error = FormularioRecuperacion.validarCorreo(Ui.leer(correo));
        int mensaje = error == FormularioRecuperacion.ErrorCorreo.VACIO ? R.string.recuperar_error_vacio
                : error == FormularioRecuperacion.ErrorCorreo.LARGO ? R.string.recuperar_error_largo
                : R.string.recuperar_error_formato;
        correo.setError(error == null ? null : getString(mensaje));
    }

    @Override protected void onResume() {
        super.onResume();
        if (desdeCuenta && correo != null) {
            Usuario u = Repositorio.obtener(this).usuario();
            if (!cuentaValida(u)) { finish(); return; }
            correo.getEditText().setText(FormularioRecuperacion.correoInicial(u.email));
        }
    }

    @Override protected void onSaveInstanceState(Bundle estado) {
        if (correo != null && !desdeCuenta) estado.putString(ESTADO_CORREO, Ui.leer(correo));
        estado.putString(ESTADO_USUARIO, usuarioOrigen);
        estado.putBoolean(ESTADO_VALIDADO, validado);
        super.onSaveInstanceState(estado);
    }
}
