package com.nodia.respira.ble;

/** Códigos iBeacon reservados para el registro local del ensayo. */
public final class MedicionCampo {
    public static final String NODO = "RSP-4F7K";
    public static final int TEMPERATURA = 14;
    public static final int RMS_A = 15;
    public static final int VPP = 16;

    public final int tipo;
    public final int contador;
    public final double valor;

    private MedicionCampo(int tipo, int contador, double valor) {
        this.tipo = tipo;
        this.contador = contador;
        this.valor = valor;
    }

    public static MedicionCampo desdeTrama(TramaIBeacon trama) {
        if (!trama.esIBeacon() || !Medicion.uuidDelSensor(NODO).equals(trama.getUUIDComoTexto())) return null;
        int tipo = trama.getTipoMedicion();
        if (tipo != TEMPERATURA && tipo != RMS_A) return null;
        return desdeCampos(tipo, trama.getContador(), trama.getValorEntero());
    }

    static MedicionCampo desdeNotificacion(byte[] datos) {
        if (datos == null || datos.length != 4) return null;
        int valor = (datos[2] & 0xFF) << 8 | (datos[3] & 0xFF);
        return desdeCampos(datos[0] & 0xFF, datos[1] & 0xFF, valor);
    }

    private static MedicionCampo desdeCampos(int tipo, int contador, int valor) {
        if (tipo == TEMPERATURA && valor <= 500) {
            return new MedicionCampo(tipo, contador, valor / 10.0);
        }
        if ((tipo == RMS_A || tipo == VPP) && valor <= 32767) {
            return new MedicionCampo(tipo, contador, valor / 10000.0);
        }
        return null;
    }
}
