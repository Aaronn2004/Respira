package com.nodia.respira.ble;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;

import java.util.UUID;

/** Enlace de ensayo iniciado desde un iBeacon previamente validado. */
@SuppressLint("MissingPermission") // El servicio comprueba BLUETOOTH_CONNECT antes de usarlo.
final class ConexionCampo extends BluetoothGattCallback {
    private static final UUID SERVICIO = UUID.fromString("e59f1400-29ae-45b7-84c6-2a54d3376ca2");
    private static final UUID DATOS = UUID.fromString("e59f1401-29ae-45b7-84c6-2a54d3376ca2");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    interface Oyente {
        void recibir(MedicionCampo medicion, int rssi);
    }

    private final Context contexto;
    private final Handler principal;
    private final Oyente oyente;
    private final Runnable caducidad = this::cerrar;
    private BluetoothGatt conexion;
    private long proximoIntento;
    private int rssi;
    private boolean suscrito;
    private boolean pudoSuscribirse;

    ConexionCampo(Context contexto, Handler principal, Oyente oyente) {
        this.contexto = contexto;
        this.principal = principal;
        this.oyente = oyente;
    }

    void conectar(ScanResult anuncio) {
        rssi = anuncio.getRssi();
        if (conexion != null || !anuncio.isConnectable() || SystemClock.elapsedRealtime() < proximoIntento) return;
        try {
            conexion = anuncio.getDevice().connectGatt(contexto, false, this, BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK, principal);
            if (conexion != null) principal.postDelayed(caducidad, 20_000L);
        } catch (IllegalStateException | SecurityException e) {
            cerrar();
        }
    }

    boolean suscrito() { return suscrito; }

    void cerrar() {
        principal.removeCallbacks(caducidad);
        BluetoothGatt anterior = conexion;
        conexion = null;
        suscrito = false;
        pudoSuscribirse = false;
        proximoIntento = SystemClock.elapsedRealtime() + 5_000L;
        if (anterior != null) {
            try {
                anterior.close();
            } catch (IllegalStateException | SecurityException ignored) { }
        }
    }

    @Override public void onConnectionStateChange(BluetoothGatt gatt, int status, int estado) {
        if (gatt != conexion) return;
        try {
            if (status == BluetoothGatt.GATT_SUCCESS && estado == BluetoothProfile.STATE_CONNECTED) {
                if (!gatt.discoverServices()) cerrar();
                return;
            }
            suscrito = false;
            // Tras un enlace válido, Android puede reconectar incluso con el escaneo de la app suspendido.
            if (estado == BluetoothProfile.STATE_DISCONNECTED && pudoSuscribirse && gatt.connect()) return;
        } catch (IllegalStateException | SecurityException ignored) { }
        cerrar();
    }

    @Override public void onServicesDiscovered(BluetoothGatt gatt, int status) {
        if (gatt != conexion) return;
        BluetoothGattService servicio = status == BluetoothGatt.GATT_SUCCESS ? gatt.getService(SERVICIO) : null;
        BluetoothGattCharacteristic datos = servicio == null ? null : servicio.getCharacteristic(DATOS);
        BluetoothGattDescriptor descriptor = datos == null ? null : datos.getDescriptor(CCCD);
        try {
            if (descriptor != null && gatt.setCharacteristicNotification(datos, true) && habilitar(gatt, descriptor)) return;
        } catch (IllegalStateException | SecurityException ignored) { }
        cerrar();
    }

    @SuppressWarnings("deprecation")
    private boolean habilitar(BluetoothGatt gatt, BluetoothGattDescriptor descriptor) {
        if (Build.VERSION.SDK_INT >= 33) {
            return gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    == BluetoothGatt.GATT_SUCCESS;
        }
        return descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) && gatt.writeDescriptor(descriptor);
    }

    @Override public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
        if (gatt != conexion || !CCCD.equals(descriptor.getUuid())) return;
        if (status != BluetoothGatt.GATT_SUCCESS) {
            cerrar();
            return;
        }
        principal.removeCallbacks(caducidad);
        suscrito = true;
        pudoSuscribirse = true;
    }

    @Override public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic c, byte[] datos) {
        if (gatt != conexion || !DATOS.equals(c.getUuid())) return;
        MedicionCampo dato = MedicionCampo.desdeNotificacion(datos);
        if (dato == null) return;
        oyente.recibir(dato, rssi);
        try {
            gatt.readRemoteRssi();
        } catch (IllegalStateException | SecurityException ignored) { }
    }

    @SuppressWarnings("deprecation")
    @Override public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic c) {
        onCharacteristicChanged(gatt, c, c.getValue());
    }

    @Override public void onReadRemoteRssi(BluetoothGatt gatt, int nuevoRssi, int status) {
        if (gatt == conexion && status == BluetoothGatt.GATT_SUCCESS) rssi = nuevoRssi;
    }
}
