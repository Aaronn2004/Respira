package com.nodia.respira.ui.mapa;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;

import com.google.android.gms.maps.model.Tile;
import com.google.android.gms.maps.model.TileProvider;
import com.nodia.respira.datos.MapaCalor;
import com.nodia.respira.datos.Magnitud;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;

/** Una instancia por selección. Maps solicita las teselas en sus hilos de trabajo. */
public final class TeselasCalorContinuo implements TileProvider {
    public static final int ZOOM_MINIMO = 13;
    private static final int LADO = 256;
    private final MapaCalor minutos;
    private final EscalaCalor escala;
    private final LruCache<String, Tile> cache = new LruCache<String, Tile>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String clave, Tile tile) {
            return 1024 + (tile.data == null ? 0 : tile.data.length);
        }
    };
    private volatile boolean cerrado;
    private volatile CampoCalor campo;

    public TeselasCalorContinuo(MapaCalor mapa, EscalaCalor escala) {
        minutos = new MapaCalor(mapa.horas, mapa.simulado, new ArrayList<>(mapa.celdas));
        this.escala = escala;
    }

    public static boolean admite(MapaCalor.Celda punto, Magnitud magnitud,
                                 boolean simulado) {
        Double valor = CampoCalor.valorPublico(punto, magnitud, simulado);
        return valor != null && Double.isFinite(valor) && Math.abs(punto.lat) <= 90 && Math.abs(punto.lng) <= 180;
    }

    public static boolean hayPosicionesDistintas(MapaCalor datos, Magnitud magnitud) {
        MapaCalor.Celda primera = null;
        for (MapaCalor.Celda punto : datos.celdas) {
            if (!admite(punto, magnitud, datos.simulado)) continue;
            if (primera == null) primera = punto;
            else if (punto.lat != primera.lat || punto.lng != primera.lng) return true;
        }
        return false;
    }

    private CampoCalor campo() {
        if (campo == null) {
            synchronized (this) {
                if (campo == null) campo = new CampoCalor(minutos, escala);
            }
        }
        return campo;
    }

    public void cerrar() {
        synchronized (cache) {
            cerrado = true;
            cache.evictAll();
        }
    }

    @Override public Tile getTile(int x, int y, int zoom) {
        if (cerrado || zoom < ZOOM_MINIMO) return NO_TILE;
        String clave = zoom + "/" + x + "/" + y;
        Tile previa = cache.get(clave);
        if (previa != null) return previa;
        CampoCalor datos = campo();
        Tile tile = datos.intersecta(x, y, zoom) ? renderizar(datos, x, y, zoom) : NO_TILE;
        synchronized (cache) {
            if (cerrado) return NO_TILE;
            cache.put(clave, tile);
        }
        return tile;
    }

    private Tile renderizar(CampoCalor datos, int x, int y, int zoom) {
        int pasos = zoom <= 14 ? 256 : zoom == 15 ? 128 : 64;
        int lado = pasos + 1; // La última fila y columna coinciden con la siguiente tesela.
        double mundo = Math.scalb(1.0, zoom);
        int[] pixeles = new int[lado * lado];
        boolean visible = false;
        for (int fila = 0; fila < lado; fila++) {
            if (cerrado) return NO_TILE;
            double lat = CampoCalor.latitud((y + (double) fila / pasos) / mundo);
            for (int col = 0; col < lado; col++) {
                double lng = CampoCalor.longitud((x + (double) col / pasos) / mundo);
                int pixel = datos.pixel(lat, lng);
                pixeles[fila * lado + col] = pixel;
                visible |= (pixel >>> 24) != 0;
            }
        }
        if (!visible || cerrado) return NO_TILE;
        Bitmap malla = Bitmap.createBitmap(pixeles, lado, lado, Bitmap.Config.ARGB_8888);
        Bitmap salida = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888);
        try {
            float mitad = LADO / (2f * pasos);
            RectF destino = new RectF(-mitad, -mitad, LADO + mitad, LADO + mitad);
            new Canvas(salida).drawBitmap(malla, null, destino, new Paint(Paint.FILTER_BITMAP_FLAG));
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!salida.compress(Bitmap.CompressFormat.PNG, 100, png)) return NO_TILE;
            return new Tile(LADO, LADO, png.toByteArray());
        } finally {
            malla.recycle();
            salida.recycle();
        }
    }
}
