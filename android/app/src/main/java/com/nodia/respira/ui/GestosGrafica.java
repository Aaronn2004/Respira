package com.nodia.respira.ui;

import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

/** Adaptador de gestos Android. No dibuja, selecciona datos ni accede al servidor. */
final class GestosGrafica {
    interface Destino {
        VentanaGrafica ventana();
        void cambiar(VentanaGrafica ventana);
        void consultar(float x, float y);
    }

    private final View vista;
    private final RectF area;
    private final Destino destino;
    private final GestoGrafica gesto;
    private final ScaleGestureDetector escala;
    private float inicioX, inicioY, ultimoX, spanAnterior, focoAnterior;
    private boolean navegable;

    GestosGrafica(View vista, RectF area, Destino destino) {
        this.vista = vista;
        this.area = area;
        this.destino = destino;
        gesto = new GestoGrafica(ViewConfiguration.get(vista.getContext()).getScaledTouchSlop());
        escala = new ScaleGestureDetector(vista.getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                spanAnterior = detector.getCurrentSpanX();
                focoAnterior = detector.getFocusX();
                return navegable && gesto.modo() == GestoGrafica.Modo.MULTIPLE;
            }

            @Override public boolean onScale(ScaleGestureDetector detector) {
                float span = detector.getCurrentSpanX(), foco = detector.getFocusX();
                // Dedos casi verticales no provocan factores enormes por dividir entre cero.
                float minimo = ViewConfiguration.get(vista.getContext()).getScaledTouchSlop();
                if (span > minimo && spanAnterior > minimo && area.width() > 0 && destino.ventana() != null) {
                    destino.cambiar(destino.ventana().zoom(span / spanAnterior, ancla(focoAnterior), ancla(foco)));
                }
                spanAnterior = span;
                focoAnterior = foco;
                return true;
            }
        });
        escala.setQuickScaleEnabled(false);
        escala.setStylusScaleEnabled(false);
    }

    private double ancla(float x) { return Math.max(0, Math.min(1, (x - area.left) / (double) area.width())); }

    boolean tocar(MotionEvent evento, boolean aceptable) {
        int accion = evento.getActionMasked();
        if (accion == MotionEvent.ACTION_DOWN) {
            if (!aceptable) return false;
            inicioX = ultimoX = evento.getX();
            inicioY = evento.getY();
            navegable = destino.ventana() != null && area.width() > 0
                    && inicioX >= area.left && inicioX <= area.right && inicioY >= area.top && inicioY <= area.bottom;
            gesto.iniciar(inicioX, inicioY);
            // Reserva solo hasta decidir el eje, para que ScrollView no intercepte antes del segundo dedo.
            interceptar(navegable);
        } else if (gesto.modo() == GestoGrafica.Modo.INACTIVO) return false;

        if (accion == MotionEvent.ACTION_POINTER_DOWN) {
            gesto.variosDedos();
            interceptar(navegable);
        }
        escala.onTouchEvent(evento);
        switch (accion) {
            case MotionEvent.ACTION_MOVE:
                if (evento.getPointerCount() == 1) mover(evento.getX(), evento.getY());
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // Tras levantar un dedo exigimos un nuevo DOWN antes de pan o consulta, evitando saltos.
                if (evento.getPointerCount() == 2) gesto.retirarDedo();
                break;
            case MotionEvent.ACTION_UP:
                boolean consulta = gesto.esToque(evento.getX(), evento.getY());
                cancelar();
                if (consulta) destino.consultar(inicioX, inicioY);
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelar();
                break;
        }
        return true;
    }

    private void mover(float x, float y) {
        GestoGrafica.Modo anterior = gesto.modo();
        boolean ampliada = navegable && destino.ventana() != null && !destino.ventana().esCompleta();
        GestoGrafica.Modo modo = gesto.mover(x, y, ampliada);
        if (modo == GestoGrafica.Modo.VERTICAL) interceptar(false);
        // Mantiene la reserva hasta el último UP para que el dedo restante no haga saltar ScrollView.
        if (modo == GestoGrafica.Modo.TERMINANDO) interceptar(navegable);
        if (modo == GestoGrafica.Modo.HORIZONTAL) {
            // El primer movimiento cruza el umbral: se establece la base sin salto inicial.
            if (anterior == GestoGrafica.Modo.HORIZONTAL)
                destino.cambiar(destino.ventana().desplazarPixeles(x - ultimoX, area.width()));
            interceptar(true);
        }
        ultimoX = x;
    }

    void cancelar() {
        gesto.cancelar();
        navegable = false;
        interceptar(false);
    }

    private void interceptar(boolean reservar) {
        if (vista.getParent() != null) vista.getParent().requestDisallowInterceptTouchEvent(reservar);
    }
}
