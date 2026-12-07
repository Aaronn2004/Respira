package com.nodia.respira.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.nodia.respira.R;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Serie;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import static org.junit.Assert.*;

/** Fixtures sin repositorio. Ejecutar solo en instalación aislada (véase GraficaConsultaTest). */
@RunWith(AndroidJUnit4.class)
public class UxGraficaVistaTest {
    private Context contexto(boolean oscuro, float fuente) {
        Context base = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.fontScale = fuente;
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (oscuro ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return new ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_Respira);
    }

    private void medir(View vista, int ancho) {
        vista.measure(View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        vista.layout(0, 0, ancho, vista.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(ancho, vista.getHeight(), Bitmap.Config.ARGB_8888);
        vista.draw(new Canvas(b));
        b.recycle();
    }

    private Serie serie(boolean semana) {
        int n = semana ? 56 : 48;
        long paso = semana ? 10800000L : 1800000L;
        Double[] valores = new Double[n]; Arrays.fill(valores, .05);
        return new Serie(valores, null, 1800000, 1800000 + n * paso, paso);
    }

    @Test public void resumen24hNoComprimeTituloNiReservaAlturaVacia() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (boolean oscuro : new boolean[]{false, true}) for (float fuente : new float[]{1, 1.5f, 2}) {
                Context c = contexto(oscuro, fuente);
                LinearLayout padre = new LinearLayout(c);
                padre.setOrientation(LinearLayout.VERTICAL);
                ZonaActivity.agregarMedia24h(padre, "O₃ 0.037 ppm · T 15.4 °C · dB 47 dB");
                medir(padre, Ui.dp(c, 280));
                LinearLayout bloque = (LinearLayout) padre.getChildAt(0);
                TextView titulo = (TextView) bloque.getChildAt(0);
                TextView valor = (TextView) bloque.getChildAt(1);
                assertEquals(LinearLayout.VERTICAL, bloque.getOrientation());
                assertEquals(bloque.getWidth() - bloque.getPaddingLeft() - bloque.getPaddingRight(), titulo.getWidth());
                assertEquals("Media de las últimas 24 h", titulo.getText().toString());
                assertTrue(valor.getTop() >= titulo.getBottom());
                assertEquals(bloque.getPaddingTop() + bloque.getPaddingBottom()
                        + titulo.getHeight() + valor.getHeight() + Ui.dp(c, 16), bloque.getHeight());
            }
        });
    }

    @Test public void referenciasSoloCambianAlturaPorAccionExplicitaYConservanSeleccion() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (boolean semana : new boolean[]{false, true}) {
                Context c = contexto(false, 1);
                Serie s = serie(semana);
                s.picos.add(new Serie.Evento(s.desde, s.desde, .095, "alto", "real"));
                GraficaView g = new GraficaView(c); g.mostrar(s, Magnitud.O3);
                int ancho = Ui.dp(c, 320); medir(g, ancho);
                int inicial = g.getHeight();
                SeleccionGrafica p = SeleccionGrafica.pico(s, 0); g.seleccionar(p);
                g.expandirReferencias(true); medir(g, ancho);
                assertTrue(g.getHeight() > inicial);
                int expandida = g.getHeight();
                g.zoomConBoton(2); medir(g, ancho);
                assertEquals(expandida, g.getHeight());
                assertSame(p, g.seleccionActual());
                g.expandirReferencias(false); medir(g, ancho);
                assertEquals(inicial, g.getHeight());
                g.restablecerVista(); assertTrue(g.ventanaTemporal().esCompleta());
                g.mostrar(serie(!semana), Magnitud.TEMP);
                assertNull(g.seleccionActual()); assertFalse(g.referenciasExpandidas());
            }
        });
    }

    @Test public void reproduceCompresionDeLaFilaAntiguaSinModificarUiCompartido() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context c = contexto(true, 1);
            String valor = "O₃ 0.037 ppm · T 15.4 °C · dB 47 dB";
            LinearLayout antigua = new LinearLayout(c); antigua.setOrientation(LinearLayout.VERTICAL);
            Ui.valor(antigua, "Media de las últimas 24 h", valor);
            medir(antigua, Ui.dp(c, 280));
            LinearLayout nueva = new LinearLayout(c); nueva.setOrientation(LinearLayout.VERTICAL);
            ZonaActivity.agregarMedia24h(nueva, valor);
            medir(nueva, Ui.dp(c, 280));
            ViewGroup fila = (ViewGroup) antigua.getChildAt(0);
            TextView tituloAntiguo = (TextView) ((ViewGroup) fila.getChildAt(0)).getChildAt(0);
            assertTrue(tituloAntiguo.getWidth() < Ui.dp(c, 32));
            assertTrue(antigua.getHeight() > nueva.getHeight());
        });
    }

    @Test public void sinEventosExpandirNoIntroduceHuecos() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context c = contexto(true, 1);
            GraficaView g = new GraficaView(c); g.mostrar(serie(false), Magnitud.O3);
            medir(g, Ui.dp(c, 320)); int alto = g.getHeight();
            g.expandirReferencias(true); medir(g, Ui.dp(c, 320));
            assertEquals(alto, g.getHeight());
        });
    }

    private boolean contiene(View v, String texto) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(texto)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
            if (contiene(((ViewGroup) v).getChildAt(i), texto)) return true;
        return false;
    }

    @Test public void tooltipComparteSeleccionSeCierraYNoDejaTarjetaVacia() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context c = contexto(true, 1);
            Serie s = serie(false); s.origen = new String[48]; Arrays.fill(s.origen, "simulado");
            LinearLayout raiz = new LinearLayout(c); raiz.setOrientation(LinearLayout.VERTICAL);
            FrameLayout capa = new FrameLayout(c);
            GraficaView g = new GraficaView(c); g.mostrar(s, Magnitud.O3);
            capa.addView(g, new FrameLayout.LayoutParams(-1, -2));
            raiz.addView(capa, new LinearLayout.LayoutParams(-1, -2));
            new TarjetaDetalleGrafica(raiz, capa, g, Magnitud.O3);
            medir(raiz, Ui.dp(c, 340));
            View tooltip = capa.getChildAt(1);
            assertEquals(View.GONE, tooltip.getVisibility());
            SeleccionGrafica a = SeleccionGrafica.intervalo(s, Magnitud.O3, 4);
            g.seleccionar(a); medir(raiz, Ui.dp(c, 340));
            assertSame(a, g.seleccionActual());
            assertEquals(View.VISIBLE, tooltip.getVisibility());
            assertTrue(contiene(tooltip, "Valor medio: 0.050 ppm"));
            assertTrue(contiene(tooltip, "Simulado"));
            assertTrue(tooltip.getTranslationX() >= 0);
            assertTrue(tooltip.getTranslationX() + tooltip.getWidth() <= capa.getWidth());
            g.mostrarVentana(g.ventanaTemporal().zoom(4, .9));
            assertEquals(View.GONE, tooltip.getVisibility());
            g.restablecerVista(); assertEquals(View.VISIBLE, tooltip.getVisibility());
            g.seleccionar(null); assertEquals(View.GONE, tooltip.getVisibility());
        });
    }

    @Test public void estadoSoloRestauraLaMismaSerieYZona() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context c = contexto(false, 1);
            Serie s = serie(false);
            GraficaView g = new GraficaView(c); g.mostrar(s, Magnitud.O3); g.zoomConBoton(2);
            SeleccionGrafica dato = SeleccionGrafica.intervalo(s, Magnitud.O3, 20); g.seleccionar(dato);
            EstadoGraficaZona estado = new EstadoGraficaZona(); estado.guardar("zona:O3:24h", s, g);
            GraficaView nueva = new GraficaView(c); nueva.mostrar(s, Magnitud.O3);
            estado.restaurar("zona:O3:24h", s, nueva);
            assertEquals(g.ventanaTemporal().visibleDesde(), nueva.ventanaTemporal().visibleDesde());
            assertSame(dato, nueva.seleccionActual());
            nueva.mostrar(s, Magnitud.O3); estado.restaurar("otraZona:O3:24h", s, nueva);
            assertTrue(nueva.ventanaTemporal().esCompleta()); assertNull(nueva.seleccionActual());
            Serie distinta = serie(false); nueva.mostrar(distinta, Magnitud.O3);
            estado.restaurar("zona:O3:24h", distinta, nueva);
            assertTrue(nueva.ventanaTemporal().esCompleta()); assertNull(nueva.seleccionActual());
        });
    }
}
