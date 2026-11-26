package com.nodia.respira.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/**
 * Solo vistas y fixtures locales; estas pruebas no llaman al repositorio.
 * Ejecutar en una instalación aislada, sin credenciales y con URL_SERVIDOR local:
 * RespiraApp puede reanudar trabajos al arrancar el proceso de instrumentación.
 */
@RunWith(AndroidJUnit4.class)
public class GraficaConsultaTest {
    private GraficaView grafica() {
        Context context = new ContextThemeWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme_Respira);
        Double[] valores = new Double[48];
        Arrays.fill(valores, 0.05);
        Serie serie = new Serie(valores, null, 1800000, 49 * 1800000L, 1800000);
        GraficaView vista = new GraficaView(context);
        vista.mostrar(serie, Magnitud.O3);
        int ancho = Ui.dp(context, 340);
        vista.measure(View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        vista.layout(0, 0, ancho, vista.getMeasuredHeight());
        Bitmap bitmap = Bitmap.createBitmap(ancho, vista.getHeight(), Bitmap.Config.ARGB_8888);
        vista.draw(new Canvas(bitmap));
        bitmap.recycle();
        return vista;
    }

    private void enviar(GraficaView vista, int accion, float x, float y) {
        long tiempo = SystemClock.uptimeMillis();
        MotionEvent evento = MotionEvent.obtain(tiempo, tiempo, accion, x, y, 0);
        vista.dispatchTouchEvent(evento);
        evento.recycle();
    }

    @Test public void toqueConsultaYSeleccionNoCambiaAltura() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView vista = grafica();
            int altura = vista.getMeasuredHeight();
            AtomicInteger consultas = new AtomicInteger();
            vista.alConsultar(datos -> {
                assertFalse(datos.isEmpty());
                vista.seleccionar(datos.get(0));
                consultas.incrementAndGet();
            });
            float x = vista.getWidth() / 2f, y = Ui.dp(vista.getContext(), 60);
            enviar(vista, MotionEvent.ACTION_DOWN, x, y);
            enviar(vista, MotionEvent.ACTION_UP, x, y);
            assertEquals(1, consultas.get());
            assertFalse(vista.isLayoutRequested());
            assertEquals(altura, vista.getMeasuredHeight());
            vista.seleccionar(null);
            assertFalse(vista.isLayoutRequested());
        });
    }

    @Test public void arrastreVerticalOCancelacionNoAbrenDetalle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView vista = grafica();
            AtomicInteger consultas = new AtomicInteger();
            vista.alConsultar(datos -> consultas.incrementAndGet());
            float x = vista.getWidth() / 2f, y = Ui.dp(vista.getContext(), 60);
            enviar(vista, MotionEvent.ACTION_DOWN, x, y);
            enviar(vista, MotionEvent.ACTION_MOVE, x, y + Ui.dp(vista.getContext(), 60));
            enviar(vista, MotionEvent.ACTION_UP, x, y + Ui.dp(vista.getContext(), 60));
            enviar(vista, MotionEvent.ACTION_DOWN, x, y);
            enviar(vista, MotionEvent.ACTION_CANCEL, x, y);
            enviar(vista, MotionEvent.ACTION_UP, x, y);
            assertEquals(0, consultas.get());
        });
    }

    @Test public void activacionAccesiblePermiteConsultarTodosLosIntervalos() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView vista = grafica();
            AtomicInteger opciones = new AtomicInteger();
            vista.alConsultar(datos -> opciones.set(datos.size()));
            vista.performClick();
            assertEquals(48, opciones.get());
        });
    }

    @Test public void bordeDerechoIncluyeElUltimoIntervalo() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView vista = grafica();
            AtomicInteger indice = new AtomicInteger(-1);
            vista.alConsultar(datos -> indice.set(datos.get(datos.size() - 1).indice));
            float x = vista.getWidth() - Ui.dp(vista.getContext(), 8), y = Ui.dp(vista.getContext(), 20);
            enviar(vista, MotionEvent.ACTION_DOWN, x, y);
            enviar(vista, MotionEvent.ACTION_UP, x, y);
            assertEquals(47, indice.get());
        });
    }
}
