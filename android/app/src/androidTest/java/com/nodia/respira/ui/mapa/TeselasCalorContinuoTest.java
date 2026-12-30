package com.nodia.respira.ui.mapa;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.nodia.respira.R;
import com.google.android.gms.maps.model.Tile;
import com.google.android.gms.maps.model.TileProvider;
import com.nodia.respira.datos.Magnitud;
import com.nodia.respira.datos.MapaCalor;

import org.junit.Test;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class TeselasCalorContinuoTest {
    @Test public void selectorMaterialConservaUnaUnicaOpcion() {
        android.app.Instrumentation test = InstrumentationRegistry.getInstrumentation();
        test.runOnMainSync(() -> {
            ContextThemeWrapper contexto = new ContextThemeWrapper(test.getTargetContext(), R.style.Theme_Respira);
            View controles = LayoutInflater.from(contexto).inflate(R.layout.controles_calor, null);
            MaterialButtonToggleGroup grupo = controles.findViewById(R.id.modo_mapa);
            grupo.check(R.id.modo_puntos);
            assertEquals(R.id.modo_puntos, grupo.getCheckedButtonId());
            android.widget.Button puntos = controles.findViewById(R.id.modo_puntos);
            android.widget.Button calor = controles.findViewById(R.id.modo_calor);
            assertEquals(contexto.getColor(R.color.primario_tinta), puntos.getCurrentTextColor());
            assertNotEquals(puntos.getCurrentTextColor(), calor.getCurrentTextColor());
            grupo.findViewById(R.id.modo_calor).performClick();
            assertEquals(R.id.modo_calor, grupo.getCheckedButtonId());
            assertEquals(contexto.getColor(R.color.primario_tinta), calor.getCurrentTextColor());
            assertNotEquals(puntos.getCurrentTextColor(), calor.getCurrentTextColor());
            grupo.check(R.id.modo_puntos);
            grupo.findViewById(R.id.modo_calor).setEnabled(false);
            assertEquals(R.id.modo_puntos, grupo.getCheckedButtonId());
        });
    }

    private static TeselasCalorContinuo crear(MapaCalor datos, Magnitud m) {
        return new TeselasCalorContinuo(datos, new EscalaCalor(m, 0xff2e9d5b, 0xffd99a1e, 0xffcf4436));
    }

    @Test public void pngConBordeCompartidoCacheYRelevoDeMagnitud() {
        List<MapaCalor.Celda> puntos = new ArrayList<>(Arrays.asList(
                new MapaCalor.Celda(0, -0.00015, null, 25.0, null, 1),
                new MapaCalor.Celda(0, 0.00015, null, 25.0, null, 1)));
        MapaCalor datos = new MapaCalor(24, false, puntos);
        TeselasCalorContinuo temp = crear(datos, Magnitud.TEMP);
        TeselasCalorContinuo ozono = crear(datos, Magnitud.O3);
        puntos.clear();
        assertSame(TileProvider.NO_TILE, temp.getTile(2048, 2048, 12));
        Tile a = temp.getTile(32767, 32768, 16);
        Tile b = temp.getTile(32768, 32768, 16);
        assertSame(b, temp.getTile(32768, 32768, 16));
        Bitmap izquierda = BitmapFactory.decodeByteArray(a.data, 0, a.data.length);
        Bitmap derecha = BitmapFactory.decodeByteArray(b.data, 0, b.data.length);
        assertEquals(256, derecha.getWidth());
        assertEquals(160, derecha.getPixel(0, 0) >>> 24);
        assertEquals(izquierda.getPixel(255, 0), derecha.getPixel(0, 0));
        assertEquals(0, derecha.getPixel(200, 200));
        temp.cerrar();
        assertSame(TileProvider.NO_TILE, temp.getTile(32768, 32768, 16));
        assertSame(TileProvider.NO_TILE, ozono.getTile(32768, 32768, 16));
        ozono.cerrar();
    }
}
