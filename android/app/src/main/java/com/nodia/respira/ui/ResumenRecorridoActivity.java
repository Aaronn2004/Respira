package com.nodia.respira.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.nodia.respira.R;
import com.nodia.respira.datos.DetalleRecorrido;
import com.nodia.respira.datos.DetalleRecorrido.Lectura;
import com.nodia.respira.datos.DetalleRecorrido.SerieMedida;
import com.nodia.respira.datos.InterpretacionTemperatura;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Nivel;
import com.nodia.respira.datos.Recorrido;
import com.nodia.respira.datos.Repositorio;
import com.nodia.respira.datos.ResumenRecorrido;
import com.nodia.respira.datos.Salud;

import java.time.Instant;
import java.util.Locale;

public class ResumenRecorridoActivity extends AppCompatActivity {
    private LinearLayout contenido;
    private Repositorio repo;
    private String consulta;
    private long inicioMs;
    private int pendientes;
    private int peticion;
    private final Runnable alCambiar = this::comprobarEnvios;

    static void abrir(Context contexto, Recorrido r) {
        if (r.inicioMs == 0) {
            // Los recorridos de versiones anteriores solo conservaban la hora local.
            long momento = r.ultimaMs > 0 ? r.ultimaMs : System.currentTimeMillis();
            abrirDia(contexto, Instant.ofEpochMilli(momento).atZone(GraficaHistorica.ZONA).toLocalDate().toString());
            return;
        }
        contexto.startActivity(new Intent(contexto, ResumenRecorridoActivity.class)
                .putExtra("inicio", r.inicioMs)
                .putExtra("consulta", "desde=" + r.inicioMs + "&hasta=" + r.finMs + "&nodo=" + r.codigo));
    }

    static void abrirDia(Context contexto, String fecha) {
        contexto.startActivity(new Intent(contexto, ResumenRecorridoActivity.class)
                .putExtra("consulta", "fecha=" + fecha));
    }

    @Override protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        repo = Repositorio.obtener(this);
        consulta = getIntent().getStringExtra("consulta");
        inicioMs = getIntent().getLongExtra("inicio", 0);
        contenido = Ui.pantalla(this, inicioMs == 0 ? "Resumen del día" : "Resumen del recorrido");
    }

    @Override protected void onStart() {
        super.onStart();
        if (inicioMs != 0) repo.observar(alCambiar);
        cargar();
    }

    @Override protected void onStop() {
        repo.dejarDeObservar(alCambiar);
        super.onStop();
    }

    private int pendientes() {
        Recorrido r = repo.recorrido();
        return r != null && r.inicioMs == inicioMs ? r.pendientes : 0;
    }

    private void comprobarEnvios() {
        if (pendientes != pendientes()) cargar();
    }

    private void cargar() {
        int actual = ++peticion;
        pendientes = pendientes();
        contenido.removeAllViews();
        Ui.parrafo(contenido, "Cargando mediciones…");
        repo.detalleRecorrido(consulta, detalle -> {
            if (actual != peticion || isFinishing() || isDestroyed()) return;
            contenido.removeAllViews();
            if (detalle == null) {
                Ui.vacio(contenido, "No se pudo cargar el resumen", "Comprueba la conexión e inténtalo de nuevo.",
                        "Reintentar", v -> cargar());
            } else {
                pintar(contenido, detalle, pendientes);
                if (detalle.temperatura.lecturas.isEmpty()) {
                    Ui.boton(contenido, "Actualizar", Ui.BOTON_BORDE, v -> cargar());
                }
            }
        });
    }

    static void pintar(LinearLayout contenido, DetalleRecorrido detalle, int pendientes) {
        ResumenRecorrido r = detalle.resumen;
        if (pendientes > 0) {
            Ui.aviso(contenido, "Mediciones pendientes de envío · " + pendientes
                    + ". El resumen se actualizará al recibirlas.", Nivel.MEDIO);
        }
        if (detalle.temperatura.lecturas.isEmpty()) {
            Ui.parrafo(contenido, "No hay lecturas de temperatura para este recorrido.");
            return;
        }
        LinearLayout cabecera = Ui.tarjeta(contenido);
        Ui.fila(cabecera, ResumenRecorrido.distanciaTexto(r.distanciaM) + "  ·  "
                + ResumenRecorrido.duracionTexto(r.duracionMin), r.inicio + " – " + r.fin + "  ·  "
                + r.lecturas + (r.lecturas == 1 ? " lectura" : " lecturas"), null);
        if (!r.parques.isEmpty()) Ui.valor(cabecera, "Parques", String.join(", ", r.parques));
        if (detalle.simulada) Ui.aviso(contenido, "Este recorrido incluye datos simulados.", Nivel.NINGUNO);
        pintarSerie(contenido, detalle.temperatura);
    }

    private static void pintarSerie(LinearLayout contenido, SerieMedida serie) {
        Magnitud m = serie.magnitud;
        LinearLayout tarjeta = Ui.tarjeta(contenido);
        Nivel nivel = m.nivel(serie.media);
        LinearLayout fila = Ui.fila(tarjeta, m.nombre + " · " + m.unidad,
                "Media " + InterpretacionTemperatura.media(serie) + "  ·  Máximo " + m.formatear(serie.maximo)
                        + "\n" + serie.lecturas.size() + (serie.lecturas.size() == 1 ? " medición" : " mediciones"), null);
        Ui.insignia(fila, nivel.nombre, nivel);
        Ui.fila(tarjeta, "Qué significa para tu próximo paseo", InterpretacionTemperatura.texto(serie), null);
        GraficaRecorrido grafica = new GraficaRecorrido(tarjeta.getContext(), serie);
        grafica.setTag(m.id);
        tarjeta.addView(grafica);
        Ui.fila(tarjeta, "Límites de referencia", "Medio ≥ " + m.formatear(m.limiteMedio)
                + "  ·  Alto " + Salud.rango(m, Nivel.ALTO) + " " + m.unidad, null);
        if (serie.picos.isEmpty()) {
            Ui.fila(tarjeta, "Sin picos de nivel alto", null, null);
        }
        for (Lectura pico : serie.picos) {
            String lugar = pico.zona;
            if (Double.isFinite(pico.lat) && Double.isFinite(pico.lng)) {
                lugar += (lugar.isEmpty() ? "" : "\n") + String.format(Locale.ROOT, "%.5f, %.5f", pico.lat, pico.lng);
            }
            if (lugar.isEmpty()) lugar = "Ubicación no disponible";
            LinearLayout f = Ui.fila(tarjeta, ZonaActivity.hora(pico.momento, false) + " · "
                    + m.formatear(pico.valor) + " " + m.unidad, lugar, null);
            if (serie.picoAislado()) {
                Ui.insignia(f, "Puntual", Nivel.NINGUNO).setTag("puntual");
            } else {
                Ui.insignia(f, "Pico alto", Nivel.ALTO).setTag("pico");
            }
        }
    }
}
