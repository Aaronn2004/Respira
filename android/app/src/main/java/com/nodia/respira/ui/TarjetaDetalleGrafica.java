package com.nodia.respira.ui;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;

import java.util.List;

/** Presentación Android de la consulta; no accede al repositorio ni modifica la serie. */
final class TarjetaDetalleGrafica {
    private static final String AYUDA = "Toca la curva, un pico, una franja de alerta o su referencia horaria. "
            + "Si coinciden varios datos, elige cuál consultar. Las horas se muestran en Europe/Madrid.";
    private final GraficaView grafica;
    private final Magnitud magnitud;
    private final TextView titulo, texto;
    private final MaterialButton cerrar;

    TarjetaDetalleGrafica(LinearLayout padre, GraficaView grafica, Magnitud magnitud) {
        this.grafica = grafica;
        this.magnitud = magnitud;
        LinearLayout tarjeta = Ui.tarjeta(padre);
        titulo = Ui.texto(tarjeta, "Consulta de datos", 14, true, R.color.tinta);
        texto = Ui.texto(tarjeta, AYUDA, 12, false, R.color.tinta_2);
        // Espacio estable al consultar/cerrar; permite crecer con fuentes grandes sin truncar datos.
        texto.setMinLines(6);
        texto.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        cerrar = Ui.boton(tarjeta, "Cerrar detalle", Ui.BOTON_TEXTO, v -> limpiar());
        cerrar.setVisibility(View.INVISIBLE);
        grafica.alConsultar(this::consultar);
    }

    private void consultar(List<SeleccionGrafica> candidatos) {
        if (candidatos.size() == 1) {
            mostrar(candidatos.get(0));
            return;
        }
        String[] opciones = new String[candidatos.size()];
        for (int i = 0; i < opciones.length; i++) opciones[i] = DetalleGrafica.opcion(candidatos.get(i), magnitud);
        new MaterialAlertDialogBuilder(titulo.getContext())
                .setTitle("Elige el dato que quieres consultar")
                .setItems(opciones, (dialogo, indice) -> mostrar(candidatos.get(indice)))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void mostrar(SeleccionGrafica seleccion) {
        grafica.seleccionar(seleccion);
        titulo.setText(DetalleGrafica.titulo(seleccion));
        texto.setText(DetalleGrafica.texto(seleccion, magnitud));
        cerrar.setVisibility(View.VISIBLE);
    }

    private void limpiar() {
        grafica.seleccionar(null);
        titulo.setText("Consulta de datos");
        texto.setText(AYUDA);
        cerrar.setVisibility(View.INVISIBLE);
    }
}
