package com.nodia.respira.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.nodia.respira.R;
import com.nodia.respira.ble.MedicionCampo;
import com.nodia.respira.ble.RegistroCampo;
import com.nodia.respira.ble.ServicioEscuharBeacons;
import com.nodia.respira.datos.Repositorio;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Ensayo explícito y privado del nodo, utilizable aunque no haya red ni sesión. */
public class CampoActivity extends AppCompatActivity {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Runnable refrescar = new Runnable() {
        @Override public void run() {
            actualizar();
            principal.postDelayed(this, 2000);
        }
    };
    private final ActivityResultLauncher<String[]> permisos = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), res -> arrancar());
    private final ActivityResultLauncher<String> destino = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"), this::exportar);
    private RegistroCampo registro;
    private TextView estado, temperatura, ruido, gps;
    private MaterialButton empezar, terminar, cuenta, exportar;

    @Override protected void onCreate(Bundle estadoGuardado) {
        super.onCreate(estadoGuardado);
        registro = RegistroCampo.obtener(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        Ui.insets(scroll, true, true);
        LinearLayout c = Ui.columna(this);
        scroll.addView(c);
        setContentView(scroll);
        Ui.titulo(c, "Ensayo de campo");
        Ui.parrafo(c, MedicionCampo.NODO + " · lecturas experimentales sin calibrar");
        Ui.nota(c, "Las lecturas se guardan en este móvil aunque se corte internet. "
                + "Con ubicación precisa se incluye el GPS. Exporta el CSV al regresar.");
        LinearLayout tarjeta = Ui.tarjeta(c);
        estado = texto(tarjeta);
        temperatura = texto(tarjeta);
        ruido = texto(tarjeta);
        gps = texto(tarjeta);
        empezar = Ui.boton(c, "Empezar ensayo", Ui.BOTON_LLENO, v -> pedirPermisos());
        terminar = Ui.boton(c, "Terminar ensayo", Ui.BOTON_BORDE, v -> terminar());
        exportar = Ui.boton(c, "Exportar CSV de campo", Ui.BOTON_BORDE,
                v -> destino.launch("respira-campo-" + MedicionCampo.NODO + ".csv"));
        cuenta = Ui.boton(c, "Cuenta y préstamo", Ui.BOTON_BORDE, v -> {
            if (Repositorio.obtener(this).haySesion()) {
                startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_PESTANA, R.id.tab_sensor));
            } else {
                startActivity(new Intent(this, LoginActivity.class));
            }
        });
    }

    private TextView texto(LinearLayout tarjeta) {
        TextView t = new TextView(this);
        t.setTextSize(16);
        t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        tarjeta.addView(t);
        return t;
    }

    @Override protected void onStart() {
        super.onStart();
        refrescar.run();
    }

    @Override protected void onStop() {
        principal.removeCallbacks(refrescar);
        super.onStop();
    }

    private boolean tiene(String permiso) {
        return ContextCompat.checkSelfPermission(this, permiso) == PackageManager.PERMISSION_GRANTED;
    }

    private void pedirPermisos() {
        List<String> faltan = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!tiene(Manifest.permission.BLUETOOTH_SCAN)) faltan.add(Manifest.permission.BLUETOOTH_SCAN);
            if (!tiene(Manifest.permission.BLUETOOTH_CONNECT)) faltan.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (!tiene(Manifest.permission.ACCESS_FINE_LOCATION)) {
            faltan.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            faltan.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33 && !tiene(Manifest.permission.POST_NOTIFICATIONS)) {
            faltan.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (faltan.isEmpty()) arrancar();
        else permisos.launch(faltan.toArray(new String[0]));
    }

    private void arrancar() {
        if (!ServicioEscuharBeacons.bluetoothActivado(this)) {
            Toast.makeText(this, "Activa Bluetooth y concede el permiso de dispositivos cercanos.", Toast.LENGTH_LONG).show();
            return;
        }
        if (ServicioEscuharBeacons.escuchandoCampo()) return;
        if (ServicioEscuharBeacons.ejecutando()) {
            Toast.makeText(this, "Termina primero el recorrido de tu cuenta.", Toast.LENGTH_LONG).show();
            return;
        }
        ServicioEscuharBeacons.arrancarCampo(this, registro.iniciar());
    }

    private void terminar() {
        RegistroCampo.Resumen r = registro.ultima();
        if (r != null && r.activa) registro.terminar(r.id);
        if (ServicioEscuharBeacons.escuchandoCampo()) ServicioEscuharBeacons.detener(this);
        actualizar();
    }

    private void actualizar() {
        RegistroCampo.Resumen r = registro.ultima();
        boolean activo = r != null && r.activa;
        boolean escuchando = activo && ServicioEscuharBeacons.escuchandoCampo();
        empezar.setVisibility(escuchando ? View.GONE : View.VISIBLE);
        empezar.setText(activo ? "Reanudar ensayo" : "Empezar ensayo");
        terminar.setVisibility(activo ? View.VISIBLE : View.GONE);
        cuenta.setVisibility(activo ? View.GONE : View.VISIBLE);
        exportar.setVisibility(r == null ? View.GONE : View.VISIBLE);
        RegistroCampo.Dato t = r == null ? null : r.temperatura;
        RegistroCampo.Dato sonido = r == null ? null : r.ruido;
        RegistroCampo.Dato amplitud = r == null ? null : r.amplitud;
        if (!activo) estado.setText(r == null ? "Ensayo preparado" : "Ensayo terminado · datos guardados");
        else if (!escuchando) estado.setText("Escucha detenida · toca Reanudar ensayo");
        else if (ServicioEscuharBeacons.errorDeRegistroCampo()) estado.setText("Error al guardar · comprueba el espacio del móvil");
        else if (!ServicioEscuharBeacons.bluetoothActivado(this)) estado.setText("Bluetooth apagado · activa Bluetooth para reanudar");
        else if (t == null || System.currentTimeMillis() - t.hora > 20_000) estado.setText("Buscando temperatura · acerca el nodo");
        else if (!ServicioEscuharBeacons.enlaceCampoActivo()) estado.setText("Guardando · espera al enlace Bluetooth antes de bloquear");
        else estado.setText("Guardando temperatura en el móvil");
        temperatura.setText(linea("Temperatura bruta", t, "%.1f °C"));
        if (amplitud != null && (sonido == null || amplitud.hora > sonido.hora)) {
            ruido.setText(linea("Micrófono Vpp observada", amplitud, "%.4f V"));
        } else {
            ruido.setText(linea("Micrófono RMS A", sonido, "%.4f V"));
        }
        gps.setText(t != null && t.conGps ? "Última temperatura con GPS" : "Sin GPS en la última temperatura");
    }

    private static String linea(String nombre, RegistroCampo.Dato dato, String formato) {
        if (dato == null) return nombre + " · —";
        return nombre + " · " + String.format(Locale.getDefault(), formato, dato.valor)
                + "\n" + dato.cantidad + " guardadas · " + HORA.format(Instant.ofEpochMilli(dato.hora));
    }

    private void exportar(Uri uri) {
        if (uri == null) return;
        new Thread(() -> {
            String mensaje = "CSV guardado";
            try (OutputStream archivo = getContentResolver().openOutputStream(uri, "wt")) {
                if (archivo == null) throw new IOException("Destino no disponible");
                try (OutputStreamWriter salida = new OutputStreamWriter(archivo, StandardCharsets.UTF_8)) {
                    registro.exportar(salida);
                }
            } catch (IOException | RuntimeException e) {
                mensaje = "No se pudo exportar. Las lecturas siguen en el móvil.";
            }
            String resultado = mensaje;
            runOnUiThread(() -> Toast.makeText(this, resultado, Toast.LENGTH_LONG).show());
        }, "respira-exportar-campo").start();
    }
}
