package com.nodia.respira.ui;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.graphics.drawable.Animatable2;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricPrompt;

import com.google.android.material.button.MaterialButton;
import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;

// ==============================================================
// Pantalla de entrada con huella. Detrás de la ventana de Android
// se ve una huella gris; al aceptarla, sus trazos se rellenan del
// color de la app de dentro a fuera (~0,8 s) y se entra en el mapa.
// El sensor no informa del progreso: el relleno marca «aceptada».
// ==============================================================
// --------------------------------------------------------------
// class HuellaActivity
// # Candado con huella antes de la pantalla principal.
// # AppCompatActivity <--- HuellaActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class HuellaActivity extends AppCompatActivity {

    private ImageView huella;
    private TextView estado;
    private MaterialButton reintentar;
    private boolean entrando = false;

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + savedInstanceState: EstadoPantalla | Ausente
    //       -->
    //           onCreate() -->
    // --------------------------------------------------------------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Huella.disponible(this)) {
            // Se han borrado las huellas del móvil: se entra con la contraseña
            Toast.makeText(this, "No hay huellas en este móvil: entra con tu contraseña.", Toast.LENGTH_LONG).show();
            usarContrasena();
            return;
        }

        LinearLayout c = Ui.columna(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setBackgroundColor(Ui.color(this, R.color.fondo));
        setContentView(c);
        Ui.insets(c, true, true);

        View hueco = new View(this);
        c.addView(hueco, new LinearLayout.LayoutParams(1, 0, 1));
        huella = new ImageView(this);
        huella.setImageResource(R.drawable.huella_animada);
        huella.setContentDescription("Huella");
        c.addView(huella, new LinearLayout.LayoutParams(Ui.dp(this, 140), Ui.dp(this, 140)));
        TextView titulo = Ui.titulo(c, "Entrar en Respira");
        titulo.setGravity(Gravity.CENTER);
        estado = Ui.parrafo(c, "Pon el dedo en el lector de huellas.");
        estado.setGravity(Gravity.CENTER);
        View hueco2 = new View(this);
        c.addView(hueco2, new LinearLayout.LayoutParams(1, 0, 1));

        reintentar = Ui.boton(c, "Entrar con huella", Ui.BOTON_LLENO, v -> pedir());
        reintentar.setVisibility(View.GONE);
        Ui.boton(c, "Usar contraseña", Ui.BOTON_TEXTO, v -> usarContrasena());

        if (savedInstanceState == null) huella.post(this::pedir);
        else mostrarReintentar("Pulsa «Entrar con huella» para intentarlo.");
    }

    // --------------------------------------------------------------
    // # effects: muestra la ventana de huella de Android
    // -
    //   pedir() -->
    // --------------------------------------------------------------
    private void pedir() {
        if (entrando) return;
        reintentar.setVisibility(View.GONE);
        estado.setTextColor(Ui.color(this, R.color.tinta_2));
        estado.setText("Pon el dedo en el lector de huellas.");
        Huella.pedir(this, "Entrar en Respira", new Huella.Resultado() {
            @Override
            public void ok() {
                aceptada();
            }

            @Override
            public void noReconocida() {
                estado.setTextColor(Ui.color(HuellaActivity.this, R.color.nivel_alto));
                estado.setText("No se ha reconocido. Prueba otra vez.");
                ObjectAnimator.ofFloat(huella, "translationX", 0, 18, -18, 12, -12, 6, -6, 0)
                        .setDuration(400).start();
            }

            @Override
            public void error(int codigo, CharSequence mensaje) {
                if (codigo == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    usarContrasena();
                } else if (codigo == BiometricPrompt.ERROR_LOCKOUT || codigo == BiometricPrompt.ERROR_LOCKOUT_PERMANENT) {
                    estado.setTextColor(Ui.color(HuellaActivity.this, R.color.nivel_alto));
                    estado.setText("Demasiados intentos. Entra con tu contraseña.");
                } else if (codigo == BiometricPrompt.ERROR_USER_CANCELED || codigo == BiometricPrompt.ERROR_CANCELED) {
                    mostrarReintentar("Pulsa «Entrar con huella» para intentarlo.");
                } else {
                    mostrarReintentar(mensaje.toString());
                }
            }
        });
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // - texto: Text
    //   mostrarReintentar() -->
    // --------------------------------------------------------------
    private void mostrarReintentar(String texto) {
        estado.setTextColor(Ui.color(this, R.color.tinta_2));
        estado.setText(texto);
        reintentar.setVisibility(View.VISIBLE);
    }

    // --------------------------------------------------------------
    // # effects: rellena la huella y, al acabar, abre la pantalla principal
    // -
    //   aceptada() -->
    // --------------------------------------------------------------
    private void aceptada() {
        entrando = true;
        estado.setTextColor(Ui.color(this, R.color.primario));
        estado.setText("Huella reconocida");
        Drawable d = huella.getDrawable();
        if (d instanceof AnimatedVectorDrawable) {
            AnimatedVectorDrawable relleno = (AnimatedVectorDrawable) d;
            relleno.registerAnimationCallback(new Animatable2.AnimationCallback() {
                @Override
                public void onAnimationEnd(Drawable dibujo) {
                    huella.postDelayed(HuellaActivity.this::entrar, 150);
                }
            });
            relleno.start();
        } else {
            entrar();
        }
    }

    // --------------------------------------------------------------
    // # effects: abre la pantalla principal con lo que se pidió al abrir
    // -
    //   entrar() -->
    // --------------------------------------------------------------
    private void entrar() {
        if (isFinishing()) return;
        startActivity(new Intent(this, MainActivity.class).putExtras(getIntent())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    // --------------------------------------------------------------
    // # effects: cierra la sesión de este móvil y abre «Iniciar sesión»
    // -
    //   usarContrasena() -->
    // --------------------------------------------------------------
    private void usarContrasena() {
        Repositorio.obtener(this).cerrarSesion();
        AccesoSesion.abrirLogin(this);
    }
}
