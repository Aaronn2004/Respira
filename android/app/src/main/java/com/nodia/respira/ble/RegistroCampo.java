package com.nodia.respira.ble;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.location.Location;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;

/** Base privada del dispositivo. No forma parte de la cola de la API. */
public final class RegistroCampo extends SQLiteOpenHelper {
    private static RegistroCampo instancia;

    public static synchronized RegistroCampo obtener(Context contexto) {
        if (instancia == null) instancia = new RegistroCampo(contexto.getApplicationContext());
        return instancia;
    }

    private RegistroCampo(Context contexto) {
        super(contexto, "campo.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase bd) {
        bd.execSQL("CREATE TABLE recorrido (id INTEGER PRIMARY KEY, inicio INTEGER NOT NULL, fin INTEGER)");
        bd.execSQL("CREATE TABLE lectura (id INTEGER PRIMARY KEY, recorrido INTEGER NOT NULL, "
                + "hora INTEGER NOT NULL, tipo INTEGER NOT NULL, contador INTEGER NOT NULL, valor REAL NOT NULL, "
                + "lat REAL, lng REAL, precision REAL, rssi INTEGER NOT NULL)");
        bd.execSQL("CREATE INDEX lectura_recorrido_tipo ON lectura(recorrido,tipo,id)");
    }

    @Override public void onUpgrade(SQLiteDatabase bd, int anterior, int nueva) { }

    public synchronized long iniciar() {
        Resumen ultima = ultima();
        if (ultima != null && ultima.activa) return ultima.id;
        ContentValues fila = new ContentValues();
        fila.put("inicio", System.currentTimeMillis());
        return getWritableDatabase().insertOrThrow("recorrido", null, fila);
    }

    public synchronized void terminar(long recorrido) {
        ContentValues fila = new ContentValues();
        fila.put("fin", System.currentTimeMillis());
        getWritableDatabase().update("recorrido", fila, "id=? AND fin IS NULL", argumento(recorrido));
    }

    public synchronized boolean guardar(long recorrido, MedicionCampo dato, long hora, Location posicion, int rssi) {
        SQLiteDatabase bd = getWritableDatabase();
        try (Cursor c = bd.rawQuery("SELECT 1 FROM recorrido WHERE id=? AND fin IS NULL", argumento(recorrido))) {
            if (!c.moveToFirst()) return false;
        }
        ContentValues fila = new ContentValues();
        fila.put("recorrido", recorrido);
        fila.put("hora", hora);
        fila.put("tipo", dato.tipo);
        fila.put("contador", dato.contador);
        fila.put("valor", dato.valor);
        fila.put("rssi", rssi);
        if (posicion != null) {
            fila.put("lat", posicion.getLatitude());
            fila.put("lng", posicion.getLongitude());
            fila.put("precision", posicion.getAccuracy());
        }
        bd.insertOrThrow("lectura", null, fila);
        return true;
    }

    public Resumen ultima() {
        SQLiteDatabase bd = getReadableDatabase();
        try (Cursor c = bd.rawQuery("SELECT id, fin FROM recorrido ORDER BY id DESC LIMIT 1", null)) {
            if (!c.moveToFirst()) return null;
            long id = c.getLong(0);
            return new Resumen(id, c.isNull(1), ultimoDato(bd, id, MedicionCampo.TEMPERATURA),
                    ultimoDato(bd, id, MedicionCampo.RMS_A), ultimoDato(bd, id, MedicionCampo.VPP));
        }
    }

    private static Dato ultimoDato(SQLiteDatabase bd, long recorrido, int tipo) {
        String[] params = {Long.toString(recorrido), Integer.toString(tipo)};
        try (Cursor c = bd.rawQuery("SELECT valor,hora,lat,(SELECT COUNT(*) FROM lectura WHERE recorrido=? AND tipo=?) "
                + "FROM lectura WHERE recorrido=? AND tipo=? ORDER BY id DESC LIMIT 1",
                new String[]{params[0], params[1], params[0], params[1]})) {
            return c.moveToFirst() ? new Dato(c.getDouble(0), c.getLong(1), !c.isNull(2), c.getInt(3)) : null;
        }
    }

    public void exportar(Writer salida) throws IOException {
        salida.write("recorrido_inicio_utc,recorrido_fin_utc,recepcion_utc,nodo,procedencia,tipo,valor,unidad,"
                + "latitud,longitud,precision_m,rssi_dbm,contador\n");
        try (Cursor c = getReadableDatabase().rawQuery("SELECT r.inicio,r.fin,l.hora,l.tipo,l.valor,l.lat,l.lng,"
                + "l.precision,l.rssi,l.contador FROM lectura l JOIN recorrido r ON l.recorrido=r.id ORDER BY l.id", null)) {
            while (c.moveToNext()) {
                int tipo = c.getInt(3);
                String nombre;
                switch (tipo) {
                    case MedicionCampo.TEMPERATURA: nombre = "temp_bruta"; break;
                    case MedicionCampo.RMS_A: nombre = "ky037_rms_a"; break;
                    default: nombre = "ky037_vpp_observada";
                }
                salida.write(utc(c, 0) + "," + utc(c, 1) + "," + utc(c, 2) + "," + MedicionCampo.NODO
                        + ",fisica_experimental_sin_calibrar," + nombre
                        + "," + c.getDouble(4) + "," + (tipo == MedicionCampo.TEMPERATURA ? "degC" : "V") + ","
                        + valorOpcional(c, 5) + "," + valorOpcional(c, 6) + "," + valorOpcional(c, 7) + ","
                        + c.getInt(8) + "," + c.getInt(9) + "\n");
            }
        }
    }

    private static String utc(Cursor c, int columna) {
        return c.isNull(columna) ? "" : Instant.ofEpochMilli(c.getLong(columna)).toString();
    }

    private static String valorOpcional(Cursor c, int columna) {
        return c.isNull(columna) ? "" : Double.toString(c.getDouble(columna));
    }

    private static String[] argumento(long id) { return new String[]{Long.toString(id)}; }

    public static final class Resumen {
        public final long id;
        public final boolean activa;
        public final Dato temperatura, ruido, amplitud;

        private Resumen(long id, boolean activa, Dato temperatura, Dato ruido, Dato amplitud) {
            this.id = id;
            this.activa = activa;
            this.temperatura = temperatura;
            this.ruido = ruido;
            this.amplitud = amplitud;
        }
    }

    public static final class Dato {
        public final double valor;
        public final long hora;
        public final boolean conGps;
        public final int cantidad;

        private Dato(double valor, long hora, boolean conGps, int cantidad) {
            this.valor = valor;
            this.hora = hora;
            this.conGps = conGps;
            this.cantidad = cantidad;
        }
    }
}
