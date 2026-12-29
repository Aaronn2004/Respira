package com.nodia.respira.ui;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.nodia.respira.R;
import com.nodia.respira.datos.Repositorio;

// Ajustes: entrar con huella, notificaciones (las gestiona Android) e idioma.
// --------------------------------------------------------------
// class AjustesActivity
// # Preferencias y acceso al cambio de tema.
// # AppCompatActivity <--- AjustesActivity
// # Proyecciones lógicas de interfaz; se omiten mecanismos de Android.
// EstadoPantalla = Map[Text, Text | Z | R | B | Ausente]
// --------------------------------------------------------------
public class AjustesActivity extends AppCompatActivity {

    private LinearLayout c;

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // + savedInstanceState: EstadoPantalla | Ausente
    //       -->
    //           onCreate() -->
    // --------------------------------------------------------------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        c = Ui.pantalla(this, "Ajustes");
    }

    // --------------------------------------------------------------
    // # effects: actualiza el ciclo de vida de la pantalla
    // +
    //   onResume() -->
    // --------------------------------------------------------------
    @Override
    protected void onResume() {
        super.onResume();
        pintar();
    }

    // --------------------------------------------------------------
    // # effects: actualiza la interfaz Android
    // -
    //   pintar() -->
    // --------------------------------------------------------------
    private void pintar() {
        c.removeAllViews();
        Repositorio repo = Repositorio.obtener(this);
        if (repo.haySesion()) {
            LinearLayout acceso = Ui.tarjeta(c);
            if (Huella.disponible(this)) {
                boolean activa = repo.huellaActiva();
                Bloques.interruptor(acceso, R.drawable.ic_huella, "Entrar con huella",
                        activa ? "Se pide al abrir la app en este móvil" : "Desactivado · entras sin huella", activa,
                        activado -> cambiarHuella(repo, activado));
            } else {
                Ui.fila(acceso, "Entrar con huella", "Registra una huella en los ajustes de Android para usarla",
                        v -> startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)));
            }
        }
        LinearLayout card = Ui.tarjeta(c);
        Ui.fila(card, "Notificaciones", Notificaciones.permitidas(this) ? "Permitidas" : "Desactivadas: las alertas no te llegarán",
                v -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        Ui.fila(card, "Idioma", "Castellano (sigue el idioma del sistema)",
                v -> startActivity(new Intent(Settings.ACTION_LOCALE_SETTINGS)));
    }

    // --------------------------------------------------------------
    // # effects: activa la huella tras comprobarla una vez, o la desactiva
    // - repo: Repositorio, activado: B
    //   cambiarHuella() -->
    // --------------------------------------------------------------
    private void cambiarHuella(Repositorio repo, boolean activado) {
        if (!activado) {
            repo.activarHuella(false);
            c.post(this::pintar);
            return;
        }
        Huella.pedir(this, "Activar la huella", new Huella.Resultado() {
            @Override
            public void ok() {
                repo.activarHuella(true);
                c.post(AjustesActivity.this::pintar);
            }

            @Override
            public void error(int codigo, CharSequence mensaje) {
                c.post(AjustesActivity.this::pintar); // el interruptor vuelve a «desactivado»
            }
        });
    }
}
