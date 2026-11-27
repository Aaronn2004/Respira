package com.nodia.respira.ui;

import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.button.MaterialButton;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;

/** Vista Android superpuesta: texto SP, botones accesibles y scroll para fuentes grandes. */
final class TooltipGrafica {
    private final FrameLayout contenedor;
    private final GraficaView grafica;
    private final MaterialCardView tarjeta;
    private final TextView contenido;
    private final Magnitud magnitud;
    private SeleccionGrafica presentada;
    private final Rect visible = new Rect();

    TooltipGrafica(FrameLayout contenedor, GraficaView grafica, Magnitud magnitud, Runnable detalle) {
        this.contenedor = contenedor;
        this.grafica = grafica;
        this.magnitud = magnitud;
        tarjeta = new MaterialCardView(contenedor.getContext());
        tarjeta.setRadius(Ui.dp(contenedor.getContext(), 12));
        tarjeta.setCardElevation(Ui.dp(contenedor.getContext(), 4));
        tarjeta.setStrokeWidth(Ui.dp(contenedor.getContext(), 1));
        tarjeta.setStrokeColor(Ui.color(contenedor.getContext(), R.color.primario));
        tarjeta.setCardBackgroundColor(Ui.color(contenedor.getContext(), R.color.superficie));
        tarjeta.setVisibility(View.GONE);
        ScrollView scroll = new ScrollView(contenedor.getContext());
        LinearLayout interior = new LinearLayout(contenedor.getContext());
        interior.setOrientation(LinearLayout.VERTICAL);
        int margen = Ui.dp(contenedor.getContext(), 10);
        interior.setPadding(margen, 0, margen, margen);
        contenido = Ui.texto(interior, "", 12, false, R.color.tinta);
        contenido.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout controles = new LinearLayout(contenedor.getContext());
        interior.addView(controles);
        MaterialButton ver = Ui.boton(controles, "Ver detalle", Ui.BOTON_TEXTO, v -> detalle.run());
        MaterialButton cerrar = Ui.boton(controles, "Cerrar", Ui.BOTON_TEXTO, v -> grafica.seleccionar(null));
        for (MaterialButton b : new MaterialButton[]{ver, cerrar}) {
            b.setMinHeight(Ui.dp(contenedor.getContext(), 48));
            b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        }
        cerrar.setContentDescription("Cerrar consulta de la gráfica");
        scroll.addView(interior, new ScrollView.LayoutParams(-1, -2));
        tarjeta.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        contenedor.addView(tarjeta, new FrameLayout.LayoutParams(-2, -2));
        contenedor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> actualizar());
        android.view.ViewTreeObserver.OnScrollChangedListener scrollListener = this::actualizar;
        contenedor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnScrollChangedListener(scrollListener);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                if (v.getViewTreeObserver().isAlive()) v.getViewTreeObserver().removeOnScrollChangedListener(scrollListener);
            }
        });
    }

    void actualizar() {
        SeleccionGrafica s = grafica.seleccionActual();
        if (s == null || grafica.consultaSuspendida()) {
            tarjeta.setVisibility(View.GONE);
            return;
        }
        float[] punto = grafica.anclaConsulta();
        if (punto == null
                || !contenedor.getLocalVisibleRect(visible) || !visible.contains((int) punto[0], (int) punto[1])
                || visible.height() < Ui.dp(contenedor.getContext(), 96)) {
            tarjeta.setVisibility(View.GONE);
            return;
        }
        if (s != presentada) {
            presentada = s;
            contenido.setText(DetalleGrafica.titulo(s) + "\n" + PresentacionGrafica.resumen(s, magnitud));
        }
        int ancho = Math.min(visible.width(), Ui.dp(contenedor.getContext(), 260));
        int maxAlto = Math.min(visible.height(), Ui.dp(contenedor.getContext(), 200));
        int margen = Ui.dp(contenedor.getContext(), 12);
        int lateral = (int) Math.max(punto[0] - visible.left, visible.right - punto[0]) - margen;
        if (lateral >= Ui.dp(contenedor.getContext(), 160)) ancho = Math.min(ancho, lateral);
        else {
            int vertical = (int) Math.max(punto[1] - visible.top, visible.bottom - punto[1]) - margen;
            if (vertical >= Ui.dp(contenedor.getContext(), 80)) maxAlto = Math.min(maxAlto, vertical);
        }
        tarjeta.measure(View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxAlto, View.MeasureSpec.AT_MOST));
        double[] caja = PresentacionGrafica.colocar(punto[0], punto[1], ancho, tarjeta.getMeasuredHeight(),
                visible.left, visible.top, visible.right, visible.bottom, margen, grafica.obstaculosConsulta());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tarjeta.getLayoutParams();
        if (lp.width != (int) caja[2] || lp.height != (int) caja[3]) {
            lp.width = (int) caja[2]; lp.height = (int) caja[3];
            tarjeta.setLayoutParams(lp);
        }
        tarjeta.setTranslationX((float) caja[0]);
        tarjeta.setTranslationY((float) caja[1]);
        tarjeta.setVisibility(View.VISIBLE);
    }
}
