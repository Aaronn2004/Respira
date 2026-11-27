package com.nodia.respira.ui;

import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;
import java.util.List;

/** Una única selección (GraficaView) alimenta resaltado, tooltip y detalle accesible. */
final class TarjetaDetalleGrafica {
    private final GraficaView grafica;
    private final Magnitud magnitud;
    private final TextView titulo;
    private final MaterialButton detalle, cerrar;
    private final TooltipGrafica tooltip;

    TarjetaDetalleGrafica(LinearLayout padre, FrameLayout capa, GraficaView grafica, Magnitud magnitud) {
        this.grafica = grafica;
        this.magnitud = magnitud;
        titulo = Ui.texto(padre, "Toca un dato para consultarlo.", 13, false, R.color.tinta_2);
        titulo.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout acciones = new LinearLayout(padre.getContext());
        acciones.setOrientation(LinearLayout.VERTICAL);
        padre.addView(acciones);
        detalle = Ui.boton(acciones, "Ver detalle", Ui.BOTON_TEXTO, v -> verDetalle());
        cerrar = Ui.boton(acciones, "Cerrar consulta", Ui.BOTON_TEXTO, v -> grafica.seleccionar(null));
        MaterialButton alternativas = Ui.boton(acciones, "Consultar datos / alternativas", Ui.BOTON_TEXTO,
                v -> grafica.consultarAlternativas());
        for (MaterialButton b : new MaterialButton[]{detalle, cerrar, alternativas})
            b.setMinHeight(Ui.dp(padre.getContext(), 48));
        tooltip = new TooltipGrafica(capa, grafica, magnitud, this::verDetalle);
        grafica.alConsultar(this::consultar);
        grafica.alCambiarConsulta(this::actualizar);
        actualizar();
    }

    private void consultar(List<SeleccionGrafica> candidatos) {
        if (candidatos.size() == 1) {
            grafica.seleccionar(candidatos.get(0));
            return;
        }
        String[] opciones = new String[candidatos.size()];
        for (int i = 0; i < opciones.length; i++) {
            SeleccionGrafica s = candidatos.get(i);
            opciones[i] = DetalleGrafica.titulo(s) + " · " + PresentacionGrafica.hora(s.desde, true)
                    + (s.valor == null ? "" : " · " + magnitud.formatear(s.valor) + " " + magnitud.unidad);
        }
        new MaterialAlertDialogBuilder(titulo.getContext()).setTitle("Elige el dato que quieres consultar")
                .setItems(opciones, (dialogo, indice) -> grafica.seleccionar(candidatos.get(indice)))
                .setNegativeButton("Cancelar", null).show();
    }

    private void actualizar() {
        SeleccionGrafica s = grafica.seleccionActual();
        String texto = s == null ? "Toca un dato para consultarlo." : DetalleGrafica.titulo(s) + " · "
                + (s.tipo == SeleccionGrafica.Tipo.PICO ? PresentacionGrafica.hora(s.desde, true)
                : PresentacionGrafica.franja(s.desde, s.hasta));
        if (!texto.contentEquals(titulo.getText())) titulo.setText(texto);
        detalle.setVisibility(s == null ? View.GONE : View.VISIBLE);
        cerrar.setVisibility(s == null ? View.GONE : View.VISIBLE);
        tooltip.actualizar();
    }

    private void verDetalle() {
        SeleccionGrafica s = grafica.seleccionActual();
        if (s == null) return;
        new MaterialAlertDialogBuilder(titulo.getContext()).setTitle(DetalleGrafica.titulo(s))
                .setMessage(DetalleGrafica.texto(s, magnitud) + "\nZona horaria: Europe/Madrid")
                .setPositiveButton("Volver", null)
                .setNeutralButton("Consultar alternativas", (d, w) -> grafica.consultarAlternativas())
                .setNegativeButton("Cerrar consulta", (d, w) -> grafica.seleccionar(null)).show();
    }
}
