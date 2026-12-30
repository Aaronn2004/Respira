package com.nodia.respira.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nodia.respira.datos.Repositorio;

import static androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG;

// ==============================================================
// Entrar con huella: candado al abrir la app.
// La huella la guarda y la comprueba Android; Respira solo recibe
// «aceptada», «no reconocida» o «cancelada». Se pide biometría
// fuerte: en la práctica, la huella (la cara débil queda fuera).
// ponytail: candado de comodidad, el token sigue sin cifrar en el móvil;
// cifrarlo con una clave del Keystore ligada a la huella si hace falta más.
// ==============================================================
// --------------------------------------------------------------
// class Huella
// # Comprobación y petición de la huella con BiometricPrompt.
// --------------------------------------------------------------
final class Huella {

    // Ya se ha puesto la huella (o la contraseña) desde que se abrió la app
    static boolean desbloqueada = false;

    // --------------------------------------------------------------
    // interface Resultado
    // # Lo que contesta Android al pedir la huella.
    // --------------------------------------------------------------
    interface Resultado {
        void ok();

        default void noReconocida() { }

        void error(int codigo, CharSequence mensaje);
    }

    private Huella() { }

    // --------------------------------------------------------------
    // + c: Entorno
    //       -->
    //     disponible() <--
    //       <--
    //   B: el móvil tiene lector y al menos una huella registrada
    // --------------------------------------------------------------
    static boolean disponible(Context c) {
        return BiometricManager.from(c).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    // --------------------------------------------------------------
    // # effects: muestra la ventana de huella de Android
    // + a: Pantalla, titulo: Text, r: Resultado
    //       -->
    //     pedir() -->
    // --------------------------------------------------------------
    static void pedir(FragmentActivity a, String titulo, Resultado r) {
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(titulo)
                .setSubtitle("Pon el dedo en el lector de huellas")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setNegativeButtonText("Usar contraseña")
                .build();
        new BiometricPrompt(a, ContextCompat.getMainExecutor(a), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult resultado) {
                desbloqueada = true;
                r.ok();
            }

            // Dedo no reconocido: Android deja volver a intentarlo sin cerrar la ventana
            @Override
            public void onAuthenticationFailed() {
                r.noReconocida();
            }

            @Override
            public void onAuthenticationError(int codigo, CharSequence mensaje) {
                r.error(codigo, mensaje);
            }
        }).authenticate(info);
    }

    // --------------------------------------------------------------
    // # effects: si hace falta, cambia la pantalla principal por la de la huella
    // + a: Pantalla
    //       -->
    //     bloquear() <--
    //       <--
    //   B: true si se ha abierto la pantalla de la huella
    // --------------------------------------------------------------
    static boolean bloquear(Activity a) {
        if (desbloqueada || !Repositorio.obtener(a).huellaActiva()) return false;
        a.startActivity(new Intent(a, HuellaActivity.class).putExtras(a.getIntent()));
        a.finish();
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        return true;
    }

    // --------------------------------------------------------------
    // # effects: ofrece activar la huella (registro y primer acceso en el móvil)
    // + a: Pantalla, despues: Accion
    //       -->
    //     ofrecer() -->
    // --------------------------------------------------------------
    static void ofrecer(FragmentActivity a, Runnable despues) {
        Repositorio repo = Repositorio.obtener(a);
        desbloqueada = true; // acaba de escribir su contraseña
        if (repo.huellaPreguntada() || !disponible(a)) {
            despues.run();
            return;
        }
        new MaterialAlertDialogBuilder(a)
                .setTitle("¿Entrar con tu huella?")
                .setMessage("La próxima vez que abras Respira podrás entrar con el dedo, sin escribir la contraseña. "
                        + "La huella se queda en tu móvil: Respira no la ve ni la guarda.\n\n"
                        + "Puedes cambiarlo cuando quieras en Más › Ajustes.")
                .setCancelable(false)
                .setPositiveButton("Activar huella", (d, w) -> pedir(a, "Activar la huella", new Resultado() {
                    @Override
                    public void ok() {
                        repo.activarHuella(true);
                        Toast.makeText(a, "Huella activada", Toast.LENGTH_SHORT).show();
                        despues.run();
                    }

                    @Override
                    public void error(int codigo, CharSequence mensaje) {
                        repo.activarHuella(false);
                        despues.run();
                    }
                }))
                .setNegativeButton("Ahora no", (d, w) -> {
                    repo.activarHuella(false);
                    despues.run();
                })
                .show();
    }
}
