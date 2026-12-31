package com.nodia.respira.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.ResultadoRegistro;

import java.util.Map;

// ==============================================================
// Alta ciudadana. El ID queda disponible en «Mi cuenta» tras iniciar sesión.
// ==============================================================
// --------------------------------------------------------------
// class RegistroActivity
// # Formulario de creación de cuenta ciudadana.
// # AppCompatActivity <--- RegistroActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class RegistroActivity extends AppCompatActivity {

    private AlertDialog avisoAlta;

    /** Conserva el resultado al girar sin retener la contraseña ni la Activity. */
    public static final class SolicitudAlta extends ViewModel {
        private final MutableLiveData<Alta> estado = new MutableLiveData<>();

        private void enviar(Repositorio repo, String nombre, String correo, String clave, boolean acepta) {
            estado.setValue(new Alta(correo, null, null, null));
            repo.registrar(nombre, correo, clave, acepta, new Repositorio.Hecho<ResultadoRegistro>() {
                @Override public void ok(ResultadoRegistro resultado) {
                    estado.setValue(new Alta(correo, resultado, null, null));
                }

                @Override public void error(String mensaje, Map<String, String> campos) {
                    estado.setValue(new Alta(correo, null, mensaje, campos));
                }
            });
        }
    }

    private static final class Alta {
        final String correo;
        final ResultadoRegistro resultado;
        final String error;
        final Map<String, String> campos;

        Alta(String correo, ResultadoRegistro resultado, String error, Map<String, String> campos) {
            this.correo = correo;
            this.resultado = resultado;
            this.error = error;
            this.campos = campos;
        }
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
        Repositorio repo = Repositorio.obtener(this);
        SolicitudAlta solicitud = new ViewModelProvider(this).get(SolicitudAlta.class);
        LinearLayout c = Ui.pantalla(this, "Crear cuenta");
        Ui.titulo(c, "Crea tu cuenta");
        Ui.parrafo(c, "Crea tu cuenta para acceder a Respira, consultar el mapa y participar con un sensor.");

        TextInputLayout nombre = Ui.campo(c, "Nombre de usuario", InputType.TYPE_CLASS_TEXT);
        nombre.setHelperText("De 3 a 20 letras, números, puntos o guiones bajos");
        TextInputLayout email = Ui.campo(c, "Correo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        int tipoClave = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        TextInputLayout clave = Ui.campo(c, "Contraseña", tipoClave);
        clave.setHelperText(getString(R.string.registro_clave_requisitos));
        TextInputLayout confirmacion = Ui.campo(c, getString(R.string.registro_repetir_clave), tipoClave);
        clave.getEditText().setId(R.id.registro_clave_entrada);
        confirmacion.getEditText().setId(R.id.registro_confirmacion_entrada);
        // Los campos de contraseña no se restauran al recrear la pantalla.
        clave.getEditText().setSaveEnabled(false);
        confirmacion.getEditText().setSaveEnabled(false);
        clave.getEditText().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        confirmacion.getEditText().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        clave.getEditText().setNextFocusForwardId(R.id.registro_confirmacion_entrada);
        clave.getEditText().setImeOptions(EditorInfo.IME_ACTION_NEXT);
        confirmacion.getEditText().setImeOptions(EditorInfo.IME_ACTION_DONE);

        TextWatcher validarAlEditar = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                String claveActual = Ui.leer(clave);
                clave.setError(claveActual.isEmpty() ? null : errorClave(claveActual, Ui.leer(email)));
            }
        };
        clave.getEditText().addTextChangedListener(validarAlEditar);
        email.getEditText().addTextChangedListener(validarAlEditar);

        TextWatcher compararAlEditar = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                String repetida = Ui.leer(confirmacion);
                if (!repetida.isEmpty() || confirmacion.getError() != null) {
                    confirmacion.setError(errorConfirmacion(Ui.leer(clave), repetida));
                }
            }
        };
        clave.getEditText().addTextChangedListener(compararAlEditar);
        confirmacion.getEditText().addTextChangedListener(compararAlEditar);

        MaterialCheckBox acepta = new MaterialCheckBox(this);
        acepta.setText("Acepto los términos de uso y la política de privacidad");
        c.addView(acepta);
        Ui.boton(c, "Leer la política de privacidad", Ui.BOTON_TEXTO,
                v -> TextoActivity.abrir(this, TextoActivity.PRIVACIDAD));
        TextView errorAcepta = Ui.texto(c, "", 13, false, R.color.nivel_alto);
        errorAcepta.setVisibility(TextView.GONE);

        TextView errorGeneral = Ui.texto(c, "", 13, false, R.color.nivel_alto);
        errorGeneral.setVisibility(TextView.GONE);

        MaterialButton crear = Ui.boton(c, getString(R.string.verificacion_crear), Ui.BOTON_LLENO, null);
        solicitud.estado.observe(this, alta -> {
            boolean enviando = alta.resultado == null && alta.error == null;
            boolean editable = !enviando && alta.resultado == null;
            crear.setEnabled(editable);
            crear.setText(enviando ? R.string.verificacion_creando : R.string.verificacion_crear);
            for (TextInputLayout campo : new TextInputLayout[]{nombre, email, clave, confirmacion}) {
                campo.setEnabled(editable);
            }
            acepta.setEnabled(editable);
            if (alta.resultado != null) {
                clave.getEditText().setText("");
                confirmacion.getEditText().setText("");
                clave.setError(null);
                confirmacion.setError(null);
                if (avisoAlta == null) {
                    avisoAlta = new MaterialAlertDialogBuilder(this)
                            .setTitle(alta.resultado.correoEnviado ? R.string.verificacion_revisa_correo : R.string.verificacion_cuenta_creada)
                            .setMessage(alta.resultado.correoEnviado ? R.string.verificacion_alta_enviada : R.string.verificacion_alta_sin_correo)
                            .setCancelable(false)
                            .setPositiveButton(R.string.verificacion_ir_login, (d, w) -> LoginActivity.abrirDesdeAlta(this, alta.correo))
                            .show();
                }
            } else if (alta.error != null) {
                Map<String, String> err = alta.campos;
                nombre.setError(err.get("nombre"));
                email.setError(err.get("email"));
                clave.setError(err.get("clave"));
                errorAcepta.setText(err.get("acepta"));
                errorAcepta.setVisibility(err.containsKey("acepta") ? TextView.VISIBLE : TextView.GONE);
                errorGeneral.setText(alta.error);
                errorGeneral.setVisibility(err.isEmpty() ? TextView.VISIBLE : TextView.GONE);
            }
        });
        crear.setOnClickListener(v -> {
            if (!crear.isEnabled()) return;
            errorGeneral.setVisibility(TextView.GONE);
            String correoEnviado = Ui.leer(email);
            String claveEnviada = Ui.leer(clave);
            String error = errorClave(claveEnviada, correoEnviado);
            clave.setError(error);
            if (error != null) {
                clave.getEditText().requestFocus();
                return;
            }
            String errorRepetida = errorConfirmacion(claveEnviada, Ui.leer(confirmacion));
            confirmacion.setError(errorRepetida);
            if (errorRepetida != null) {
                confirmacion.getEditText().requestFocus();
                return;
            }
            errorAcepta.setVisibility(TextView.GONE);
            solicitud.enviar(repo, Ui.leer(nombre), correoEnviado, claveEnviada, acepta.isChecked());
        });
    }

    @Override protected void onDestroy() {
        if (avisoAlta != null) avisoAlta.dismiss();
        super.onDestroy();
    }

    private String errorConfirmacion(String clave, String repetida) {
        FormularioRegistro.ErrorConfirmacion error = FormularioRegistro.validarConfirmacion(clave, repetida);
        if (error == null) return null;
        return getString(error == FormularioRegistro.ErrorConfirmacion.VACIA
                ? R.string.registro_confirmacion_vacia : R.string.registro_confirmacion_distinta);
    }

    private String errorClave(String clave, String correo) {
        FormularioRegistro.ErrorClave error = FormularioRegistro.validarClave(clave, correo);
        if (error == null) return null;

        switch (error) {
            case VACIA: return getString(R.string.registro_clave_vacia);
            case CORTA: return getString(R.string.registro_clave_corta);
            case LARGA: return getString(R.string.registro_clave_larga);
            case NUL: return getString(R.string.registro_clave_nul);
            case SIN_LETRA_O_DIGITO: return getString(R.string.registro_clave_letra_y_digito);
            case CONTIENE_USUARIO: return getString(R.string.registro_clave_contiene_usuario);
        }
        throw new AssertionError(error);
    }
}
