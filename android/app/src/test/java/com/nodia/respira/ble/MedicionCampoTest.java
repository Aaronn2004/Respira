package com.nodia.respira.ble;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MedicionCampoTest {
    private TramaIBeacon trama(String nodo, int tipo, int minor) {
        return new TramaIBeacon(TramaIBeaconTest.construirAnuncio(true,
                Medicion.uuidDelSensor(nodo), tipo << 8 | 7, minor));
    }

    @Test public void decodificaTemperaturaYRmsConUnidadesDistintas() {
        MedicionCampo temp = MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 14, 196));
        MedicionCampo ruido = MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 15, 23));
        assertEquals(19.6, temp.valor, 0.00001);
        assertEquals(0.0023, ruido.valor, 0.00001);
        assertEquals(7, temp.contador);
    }

    @Test public void separaExperimentalYMedicionesDeLaApi() {
        assertNull(Medicion.desdeTrama(trama(MedicionCampo.NODO, 14, 196), MedicionCampo.NODO, 10));
        assertNull(Medicion.desdeTrama(trama(MedicionCampo.NODO, 15, 23), MedicionCampo.NODO, 10));
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 12, 196)));
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 13, 623)));
    }

    @Test public void descartaOtroNodoYRangosIncompatibles() {
        assertNull(MedicionCampo.desdeTrama(trama("RSP-0000", 14, 196)));
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 14, 501)));
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 14, 65535)));
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 15, 32768)));
    }

    @Test public void recorridoOficialSoloPublicaTemperaturaConSuMagnitudPropia() {
        MedicionCampo temp = MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 14, 196));
        Medicion medicion = Medicion.desdeTemperaturaDirecta(temp, 1000);
        assertEquals("{\"nodo\":\"RSP-4F7K\",\"magnitud\":\"temp_directa\",\"valor\":19.6,\"contador\":7,\"medida_en\":1000}",
                medicion.toJSON());
        assertNull(Medicion.desdeTemperaturaDirecta(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 15, 23)), 1000));
        assertNull(Medicion.desdeTemperaturaDirecta(MedicionCampo.desdeNotificacion(new byte[]{16, 8, 1, 21}), 1000));
    }

    @Test public void enlaceDirectoReutilizaLosTiposYLaCodificacionIBeacon() {
        MedicionCampo temp = MedicionCampo.desdeNotificacion(new byte[]{14, (byte) 255, 1, (byte) 194});
        assertEquals(45.0, temp.valor, 0.00001);
        assertEquals(255, temp.contador);
        assertNull(MedicionCampo.desdeNotificacion(new byte[]{14, 7, 1}));
        assertNull(MedicionCampo.desdeNotificacion(new byte[]{12, 7, 0, (byte) 196}));
        assertNull(MedicionCampo.desdeNotificacion(new byte[]{15, 7, (byte) 128, 0}));
        MedicionCampo vpp = MedicionCampo.desdeNotificacion(new byte[]{16, 8, 1, 21});
        assertEquals(0.0277, vpp.valor, 0.00001);
        assertEquals(MedicionCampo.VPP, vpp.tipo);
        assertNull(MedicionCampo.desdeTrama(trama(MedicionCampo.NODO, 16, 277)));
        assertNull(Medicion.desdeTrama(trama(MedicionCampo.NODO, 16, 277), MedicionCampo.NODO, 10));
    }
}
