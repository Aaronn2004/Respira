package com.nodia.respira.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Fixtures locales. Ejecutar solo en instalación aislada con URL local y sin sesión/credenciales. */
@RunWith(AndroidJUnit4.class)
public class GestosGraficaTest {
    private long down, tiempo;

    private static final class Padre extends ScrollView {
        boolean reservado;
        Padre(Context contexto) { super(contexto); }
        @Override public void requestDisallowInterceptTouchEvent(boolean valor) {
            reservado = valor;
            super.requestDisallowInterceptTouchEvent(valor);
        }
    }

    private Context contexto() {
        return new ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme_Respira);
    }

    private Serie serie(boolean semana, Magnitud m) {
        int n = semana ? 56 : 48;
        long paso = semana ? 10800000L : 1800000L;
        Double[] datos = new Double[n];
        Arrays.fill(datos, m.limiteMedio * 0.8);
        return new Serie(datos, null, paso, (n + 1) * paso, paso);
    }

    private GraficaView grafica() {
        GraficaView g = new GraficaView(contexto());
        g.mostrar(serie(false, Magnitud.O3), Magnitud.O3);
        pintar(g);
        return g;
    }

    private void pintar(GraficaView g) {
        int ancho = Ui.dp(g.getContext(), 340);
        g.measure(View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        g.layout(0, 0, ancho, g.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(ancho, g.getHeight(), Bitmap.Config.ARGB_8888);
        g.draw(new Canvas(b));
        b.recycle();
    }

    private void evento(View destino, int accion, float... xy) {
        int n = xy.length / 2;
        if (accion == MotionEvent.ACTION_DOWN) down = tiempo = SystemClock.uptimeMillis();
        tiempo += 20;
        MotionEvent.PointerProperties[] propiedades = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] puntos = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            propiedades[i] = new MotionEvent.PointerProperties();
            propiedades[i].id = i;
            propiedades[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            puntos[i] = new MotionEvent.PointerCoords();
            puntos[i].x = Ui.dp(destino.getContext(), xy[2 * i]);
            puntos[i].y = Ui.dp(destino.getContext(), xy[2 * i + 1]);
            puntos[i].pressure = 1;
            puntos[i].size = 1;
        }
        MotionEvent e = MotionEvent.obtain(down, tiempo, accion, n, propiedades, puntos,
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        destino.dispatchTouchEvent(e);
        e.recycle();
    }

    private void pinza(GraficaView g, boolean ampliar) {
        // Deja recorrido por encima del umbral nativo de escala de los móviles.
        float inicial = ampliar ? 80 : 280;
        evento(g, MotionEvent.ACTION_DOWN, 186 - inicial / 2, 90);
        evento(g, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                186 - inicial / 2, 90, 186 + inicial / 2, 90);
        for (int i = 1; i <= 10; i++) {
            float span = inicial + (ampliar ? 20 : -20) * i;
            evento(g, MotionEvent.ACTION_MOVE, 186 - span / 2, 90, 186 + span / 2, 90);
        }
        float fin = ampliar ? 280 : 80;
        evento(g, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                186 - fin / 2, 90, 186 + fin / 2, 90);
        evento(g, MotionEvent.ACTION_UP, 186 - fin / 2, 90);
    }

    private float yDeLaMedia() {
        Serie plana = serie(false, Magnitud.O3);
        double[] limites = GraficaHistorica.limites(plana, Magnitud.O3);
        double fraccion = (plana.valores[0] - limites[0]) / (limites[1] - limites[0]);
        return (float) (192 - fraccion * (192 - 10));
    }

    @Test public void detectorAmpliaReduceYConservaFocoSinAbrirConsulta() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView g = grafica();
            AtomicInteger consultas = new AtomicInteger();
            g.alConsultar(datos -> consultas.incrementAndGet());
            double ancla = (Ui.dp(g.getContext(), 186) - Ui.dp(g.getContext(), 40))
                    / (double) (g.getWidth() - Ui.dp(g.getContext(), 40) - Ui.dp(g.getContext(), 8));
            long centro = g.ventanaTemporal().instante(ancla);
            pinza(g, true);
            double zoom = g.ventanaTemporal().aumento();
            assertTrue(zoom > 1);
            assertTrue(Math.abs(centro - g.ventanaTemporal().instante(ancla)) <= 16);
            pinza(g, false);
            assertTrue(g.ventanaTemporal().aumento() < zoom);
            assertEquals(0, consultas.get());
            g.restablecerVista();
            assertTrue(g.ventanaTemporal().esCompleta());
        });
    }

    @Test public void panEnAmbosSentidosConZoomYConsultaPosterior() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView g = grafica();
            AtomicInteger consultas = new AtomicInteger();
            g.alConsultar(datos -> consultas.incrementAndGet());
            g.mostrarVentana(g.ventanaTemporal().zoom(4, 0.5));
            long antes = g.ventanaTemporal().visibleDesde();
            evento(g, MotionEvent.ACTION_DOWN, 160, 90);
            evento(g, MotionEvent.ACTION_MOVE, 190, 90);
            evento(g, MotionEvent.ACTION_MOVE, 230, 90);
            evento(g, MotionEvent.ACTION_UP, 230, 90);
            assertTrue(g.ventanaTemporal().visibleDesde() < antes);
            long izquierda = g.ventanaTemporal().visibleDesde();
            evento(g, MotionEvent.ACTION_DOWN, 230, 90);
            evento(g, MotionEvent.ACTION_MOVE, 190, 90);
            evento(g, MotionEvent.ACTION_MOVE, 150, 90);
            evento(g, MotionEvent.ACTION_UP, 150, 90);
            assertTrue(g.ventanaTemporal().visibleDesde() > izquierda);
            assertEquals(0, consultas.get());
            pintar(g);
            evento(g, MotionEvent.ACTION_DOWN, 170, yDeLaMedia());
            evento(g, MotionEvent.ACTION_UP, 170, yDeLaMedia());
            assertEquals(1, consultas.get());
        });
    }

    @Test public void variosDedosCancelacionYRestoDeDedoNoAbrenDialogo() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView g = grafica();
            AtomicInteger consultas = new AtomicInteger();
            g.alConsultar(datos -> consultas.incrementAndGet());
            evento(g, MotionEvent.ACTION_DOWN, 100, 90);
            evento(g, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 100, 90, 200, 90);
            evento(g, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 100, 90, 200, 90);
            VentanaGrafica v = g.ventanaTemporal();
            evento(g, MotionEvent.ACTION_MOVE, 150, 90);
            evento(g, MotionEvent.ACTION_UP, 100, 90);
            assertSame(v, g.ventanaTemporal());
            assertEquals(0, consultas.get());
            evento(g, MotionEvent.ACTION_DOWN, 100, 90);
            evento(g, MotionEvent.ACTION_CANCEL, 100, 90);
            evento(g, MotionEvent.ACTION_UP, 100, 90);
            assertEquals(0, consultas.get());
            evento(g, MotionEvent.ACTION_DOWN, 100, yDeLaMedia());
            evento(g, MotionEvent.ACTION_UP, 100, yDeLaMedia());
            assertEquals(1, consultas.get());
        });
    }

    @Test public void scrollViewRecuperaElDesplazamientoVerticalConYSinZoom() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (boolean ampliada : new boolean[]{false, true}) {
                GraficaView g = grafica();
                if (ampliada) g.mostrarVentana(g.ventanaTemporal().zoom(4, 0.5));
                VentanaGrafica inicial = g.ventanaTemporal();
                ScrollView scroll = new ScrollView(g.getContext());
                LinearLayout contenido = new LinearLayout(g.getContext());
                contenido.setOrientation(LinearLayout.VERTICAL);
                contenido.addView(g);
                contenido.addView(new View(g.getContext()), new LinearLayout.LayoutParams(1, Ui.dp(g.getContext(), 700)));
                scroll.addView(contenido);
                scroll.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(g.getContext(), 340), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Ui.dp(g.getContext(), 200), View.MeasureSpec.EXACTLY));
                scroll.layout(0, 0, scroll.getMeasuredWidth(), scroll.getMeasuredHeight());
                AtomicInteger consultas = new AtomicInteger();
                g.alConsultar(datos -> consultas.incrementAndGet());
                evento(scroll, MotionEvent.ACTION_DOWN, 160, 160);
                evento(scroll, MotionEvent.ACTION_MOVE, 160, 120);
                evento(scroll, MotionEvent.ACTION_MOVE, 160, 80);
                evento(scroll, MotionEvent.ACTION_MOVE, 160, 40);
                evento(scroll, MotionEvent.ACTION_UP, 160, 40);
                assertTrue(scroll.getScrollY() > 0);
                assertSame(inicial, g.ventanaTemporal());
                assertEquals(0, consultas.get());
            }
        });
    }

    @Test public void nuevaSerieReiniciaZoomYControlesEnTodasLasMagnitudesYPeriodos() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView g = grafica();
            for (Magnitud m : Magnitud.values()) for (boolean semana : new boolean[]{false, true}) {
                g.mostrarVentana(g.ventanaTemporal().zoom(4, 0.5));
                Serie nueva = serie(semana, m);
                g.mostrar(nueva, m);
                assertTrue(g.ventanaTemporal().esCompleta());
                assertEquals(nueva.desde, g.ventanaTemporal().visibleDesde());
                assertEquals(nueva.hasta, g.ventanaTemporal().visibleHasta());
                assertEquals(6 * nueva.pasoMs, g.ventanaTemporal().duracionMinima());
            }
        });
    }

    @Test public void limitesNativosLiberacionDelPadreYReset() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            GraficaView g = grafica();
            Padre padre = new Padre(g.getContext());
            padre.addView(g);
            AtomicInteger consultas = new AtomicInteger();
            g.alConsultar(datos -> consultas.incrementAndGet());
            // El gesto completo libera la reserva; sucesivas pinzas no superan seis intervalos.
            for (int i = 0; i < 12; i++) pinza(g, true);
            assertEquals(8, g.ventanaTemporal().aumento(), 0.001);
            assertFalse(padre.reservado);
            for (int i = 0; i < 12; i++) pinza(g, false);
            assertTrue(g.ventanaTemporal().esCompleta());
            evento(g, MotionEvent.ACTION_DOWN, 150, 90);
            assertTrue(padre.reservado);
            evento(g, MotionEvent.ACTION_CANCEL, 150, 90);
            assertFalse(padre.reservado);
            assertEquals(0, consultas.get());
        });
    }
}
