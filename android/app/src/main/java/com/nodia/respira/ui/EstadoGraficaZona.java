package com.nodia.respira.ui;

import androidx.lifecycle.ViewModel;
import com.nodia.respira.datos.Serie;

/** Estado exclusivamente UI, sin Activity ni vistas. Sobrevive a rotaciones, no a muerte del proceso. */
public final class EstadoGraficaZona extends ViewModel {
    String clave;
    Serie serie;
    VentanaGrafica ventana;
    SeleccionGrafica seleccion;
    boolean referencias;

    void guardar(String clave, Serie serie, GraficaView grafica) {
        this.clave = clave;
        this.serie = serie;
        ventana = grafica.ventanaTemporal();
        seleccion = grafica.seleccionActual();
        referencias = grafica.referenciasExpandidas();
    }

    void restaurar(String clave, Serie serie, GraficaView grafica) {
        // Solo la misma instancia de serie: no reutiliza índices de una respuesta nueva.
        if (!clave.equals(this.clave) || serie != this.serie) return;
        if (ventana != null) grafica.mostrarVentana(ventana);
        grafica.expandirReferencias(referencias);
        grafica.seleccionar(seleccion);
    }
}
