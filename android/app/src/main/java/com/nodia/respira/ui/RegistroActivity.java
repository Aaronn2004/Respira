package com.nodia.respira.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.Usuario;

import java.util.Map;

// ==============================================================
// Crear cuenta (APP-10). Al terminar se muestra el ID (U-XXXXX):
// es lo que el voluntario da en el punto de reparto.
// ==============================================================
// --------------------------------------------------------------
// class RegistroActivity
// # Formulario de creación de cuenta ciudadana.
// # AppCompatActivity <--- RegistroActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class RegistroActivity extends AppCompatActivity {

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
        LinearLayout c = Ui.pantalla(this, "Crear cuenta");
        Ui.titulo(c, "Crea tu cuenta");
        Ui.parrafo(c, "Crea tu cuenta para acceder a Respira, consultar el mapa y participar con un sensor.");

        TextInputLayout nombre = Ui.campo(c, "Nombre de usuario", InputType.TYPE_CLASS_TEXT);
        nombre.setHelperText("De 3 a 20 letras, números, puntos o guiones bajos");
        TextInputLayout email = Ui.campo(c, "Correo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        TextInputLayout clave = Ui.campo(c, "Contraseña", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        clave.setHelperText(getString(R.string.registro_clave_requisitos));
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

        MaterialCheckBox acepta = new MaterialCheckBox(this);
        acepta.setText("Acepto los términos de uso y la política de privacidad");
        c.addView(acepta);
        Ui.boton(c, "Leer la política de privacidad", Ui.BOTON_TEXTO,
                v -> TextoActivity.abrir(this, TextoActivity.PRIVACIDAD));
        TextView errorAcepta = Ui.texto(c, "", 13, false, R.color.nivel_alto);
        errorAcepta.setVisibility(TextView.GONE);

        TextView errorGeneral = Ui.texto(c, "", 13, false, R.color.nivel_alto);
        errorGeneral.setVisibility(TextView.GONE);

        MaterialButton crear = Ui.boton(c, "Crear cuenta", Ui.BOTON_LLENO, null);
        crear.setOnClickListener(v -> {
            errorGeneral.setVisibility(TextView.GONE);
            String correoEnviado = Ui.leer(email);
            String claveEnviada = Ui.leer(clave);
            String error = errorClave(claveEnviada, correoEnviado);
            clave.setError(error);
            if (error != null) {
                clave.getEditText().requestFocus();
                return;
            }
            crear.setEnabled(false);
            repo.registrar(Ui.leer(nombre), correoEnviado, claveEnviada, acepta.isChecked(), new Repositorio.Hecho<Usuario>() {
                // --------------------------------------------------------------
                // # effects: actualiza la interfaz Android
                // + u: Usuario
                //       -->
                //           ok() -->
                // --------------------------------------------------------------
                @Override
                public void ok(Usuario u) {
                    nombre.setError(null);
                    email.setError(null);
                    clave.setError(null);
                    errorAcepta.setVisibility(TextView.GONE);
                    new MaterialAlertDialogBuilder(RegistroActivity.this)
                            .setTitle("Cuenta creada")
                            .setMessage("Tu ID es " + u.id + ".\n\nDalo en el punto de reparto cuando recojas un sensor. "
                                    + "Siempre lo tienes en Más › Mi cuenta.")
                            .setCancelable(false)
                            .setPositiveButton("Entendido", (d, w) -> Huella.ofrecer(RegistroActivity.this,
                                    () -> AccesoSesion.abrirPrincipal(RegistroActivity.this)))
                            .show();
                }

                // --------------------------------------------------------------
                // # effects: actualiza la interfaz Android
                // + mensaje: Text, err: Map[Text, Text]
                //       -->
                //           error() -->
                // --------------------------------------------------------------
                @Override
                public void error(String mensaje, Map<String, String> err) {
                    crear.setEnabled(true);
                    nombre.setError(err.get("nombre"));
                    email.setError(err.get("email"));
                    if (claveEnviada.equals(Ui.leer(clave)) && correoEnviado.equals(Ui.leer(email))) {
                        clave.setError(err.get("clave"));
                    }
                    errorAcepta.setText(err.get("acepta"));
                    errorAcepta.setVisibility(err.containsKey("acepta") ? TextView.VISIBLE : TextView.GONE);
                    if (err.isEmpty()) {
                        errorGeneral.setText(mensaje);
                        errorGeneral.setVisibility(TextView.VISIBLE);
                    }
                }
            });
        });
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
