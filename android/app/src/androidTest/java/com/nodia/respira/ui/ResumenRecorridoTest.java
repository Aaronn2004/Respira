package com.nodia.respira.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.LinearLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.nodia.respira.R;
import com.nodia.respira.datos.DetalleRecorrido;
import com.nodia.respira.datos.DetalleRecorrido.SerieMedida;
import com.nodia.respira.datos.InterpretacionTemperatura;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.Nivel;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ResumenRecorridoTest {
    private static final long INICIO = 1794128400000L; // 08/11/2026, 10:00 en Madrid

    private DetalleRecorrido simular(double... temperaturas) throws Exception {
        return simularCada(60_000, temperaturas);
    }

    private DetalleRecorrido simularCada(long intervalo, double... temperaturas) throws Exception {
        JSONArray datos = new JSONArray();
        for (int i = 0; i < temperaturas.length; i++) {
            long momento = INICIO + i * intervalo;
            datos.put(new JSONObject().put("tipo", "temp").put("valor", temperaturas[i])
                    .put("momento", momento).put("origen", "simulado")
                    .put("lat", 38.9628).put("lng", -0.204 + i * 0.0005).put("zona", "Centro"));
            datos.put(new JSONObject().put("tipo", "ruido").put("valor", 70).put("momento", momento));
            datos.put(new JSONObject().put("tipo", "o3").put("valor", 0.09).put("momento", momento));
        }
        return DetalleRecorrido.deJSON(new JSONObject().put("mediciones", datos)
                .put("inicio", "10:00").put("fin", "10:04").put("lecturas", temperaturas.length)
                .put("distancia_m", 173).put("duracion_min", 4));
    }

    private LinearLayout pintar(DetalleRecorrido detalle) {
        Context context = new ContextThemeWrapper(InstrumentationRegistry.getInstrumentation()
                .getTargetContext(), R.style.Theme_Respira);
        LinearLayout contenido = Ui.columna(context);
        ResumenRecorridoActivity.pintar(contenido, detalle, 0);
        contenido.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(context, 340), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        contenido.layout(0, 0, contenido.getMeasuredWidth(), contenido.getMeasuredHeight());
        Bitmap imagen = Bitmap.createBitmap(contenido.getWidth(), contenido.getHeight(), Bitmap.Config.ARGB_8888);
        contenido.draw(new Canvas(imagen));
        imagen.recycle();
        return contenido;
    }

    @Test public void picoAltoConMediaIntermediaYUbicacion() throws Exception {
        DetalleRecorrido detalle = simular(22, 27, 35, 29, 22);
        SerieMedida temp = detalle.temperatura;
        assertTrue(detalle.simulada);
        assertEquals(27, temp.media, 0.001);
        assertEquals(Nivel.MEDIO, Magnitud.TEMP.nivel(temp.media));
        assertEquals(35, temp.maximo, 0);
        assertEquals(1, temp.picos.size());
        assertEquals(INICIO + 120000, temp.picos.get(0).momento);
        assertEquals(-0.203, temp.picos.get(0).lng, 0.000001);
        assertTrue(InterpretacionTemperatura.texto(temp).contains("nivel medio"));
        LinearLayout vista = pintar(detalle);
        assertNull(vista.findViewWithTag("ruido"));
        assertNull(vista.findViewWithTag("o3"));
        assertNotNull(vista.findViewWithTag("temp"));
        assertNotNull(vista.findViewWithTag("pico"));
    }

    @Test public void recorridoSinPicos() throws Exception {
        DetalleRecorrido detalle = simular(21, 24, 28, 26, 23);
        assertTrue(detalle.temperatura.picos.isEmpty());
        assertEquals(24.4, detalle.temperatura.media, 0.001);
        assertTrue(InterpretacionTemperatura.texto(detalle.temperatura).contains("nivel bajo"));
        assertNull(pintar(detalle).findViewWithTag("pico"));
    }

    @Test public void dosEpisodiosYLimiteInclusivo() throws Exception {
        SerieMedida temp = simular(32, 36, 31, 32, 32).temperatura;
        assertEquals(2, temp.picos.size());
        assertEquals(36, temp.picos.get(0).valor, 0);
        assertEquals(32, temp.picos.get(1).valor, 0);
        assertTrue(InterpretacionTemperatura.texto(temp).contains("evita esta ruta"));
    }

    @Test public void unSaltoAisladoConservaLosDatosSinAdvertenciaDeTramo() throws Exception {
        DetalleRecorrido detalle = simular(20, 20, 34, 20, 20);
        SerieMedida temp = detalle.temperatura;
        assertTrue(temp.picoAislado());
        assertEquals(22.8, temp.media, 0.001);
        assertEquals(34, temp.maximo, 0);
        assertEquals(INICIO + 120000, temp.picos.get(0).momento);
        assertEquals(-0.203, temp.picos.get(0).lng, 0.000001);
        String texto = InterpretacionTemperatura.texto(temp);
        assertTrue(texto.contains("nivel bajo"));
        assertTrue(texto.contains("A las 10:02 se registraron 34 °C. Un minuto después, la temperatura volvió a 20 °C. "
                + "Con una sola lectura alta, es pronto para recomendarte otra ruta."));
        assertFalse(texto.contains("evita"));
        assertFalse(texto.contains("112"));
        LinearLayout vista = pintar(detalle);
        assertNotNull(vista.findViewWithTag("puntual"));
        assertNull(vista.findViewWithTag("pico"));
    }

    @Test public void mantieneElAvisoSiFaltaContextoOElCalorSeRepite() throws Exception {
        assertFalse(simular(34, 20, 20).temperatura.picoAislado());
        assertFalse(simular(20, 20, 34).temperatura.picoAislado());
        assertFalse(simular(20, 34, 34, 20).temperatura.picoAislado());
        assertFalse(simular(20, 34, 20, 34, 20).temperatura.picoAislado());
        assertFalse(simular(20, 34, 25).temperatura.picoAislado());
        assertFalse(simular(26, 33, 26).temperatura.picoAislado());
        assertFalse(simularCada(180_000, 20, 34, 20).temperatura.picoAislado());
        SerieMedida dosMinutos = simularCada(120_000, 24, 34.5, 26).temperatura;
        assertTrue(dosMinutos.picoAislado());
        assertTrue(InterpretacionTemperatura.texto(dosMinutos).contains(
                "A las 10:02 se registraron 34,5 °C. Dos minutos después, la temperatura bajó a 26 °C."));
        assertTrue(InterpretacionTemperatura.texto(simular(20, 34, 34, 20).temperatura).contains("evita el tramo"));
    }

    @Test public void unaSolaLecturaYMediaCercaDelUmbral() throws Exception {
        String texto = InterpretacionTemperatura.texto(simular(32).temperatura);
        assertTrue(texto.contains("Solo hay una lectura"));
        assertTrue(texto.contains("evita ese punto"));
        assertFalse(texto.contains("evita esta ruta"));
        assertEquals("< 25.0", InterpretacionTemperatura.media(simular(24.9, 25, 25).temperatura));
        assertEquals(Nivel.MEDIO, Magnitud.TEMP.nivel(simular(24, 26).temperatura.media));
        assertEquals(Nivel.ALTO, Magnitud.TEMP.nivel(simular(31, 33).temperatura.media));
    }
}
