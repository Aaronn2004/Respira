// -*- mode: c++ -*-
// ==============================================================
// Fichero:     EmisoraBLE.h
// Descripción: Envoltorio de la pila Bluefruit para emitir anuncios
//              iBeacon (el mismo del Sprint 0).
// Diseño:      doc/arduino.md
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#ifndef EMISORA_BLE_H_INCLUIDO
#define EMISORA_BLE_H_INCLUIDO

#include <bluefruit.h>

// # Adapta la configuración y publicidad iBeacon de Bluefruit.
class EmisoraBLE {
private:
  const char * nombreEmisora;
  const uint16_t fabricanteID;
  const int8_t txPower; // dBm. Válidos en el nRF52840: -40,-20,-16,-12,-8,-4,0,2..8
  BLEService servicioCampo { "e59f1400-29ae-45b7-84c6-2a54d3376ca2" };
  BLECharacteristic datosCampo { "e59f1401-29ae-45b7-84c6-2a54d3376ca2" };

public:
  // --------------------------------------------------------------
  // + nombre: Text, fabricante: N, potencia: Z
  //     -->
  //         EmisoraBLE() -->
  // --------------------------------------------------------------
  EmisoraBLE( const char * nombre, uint16_t fabricante, int8_t potencia )
    : nombreEmisora( nombre ), fabricanteID( fabricante ), txPower( potencia ) {
  }

  // --------------------------------------------------------------
  // # effects: inicializa Bluefruit y detiene la publicidad anterior.
  // +       encenderEmisora() -->
  // --------------------------------------------------------------
  void encenderEmisora(bool campo) {
    Bluefruit.begin(campo ? 2 : 1, 0);
    if (campo) {
      servicioCampo.begin();
      datosCampo.setProperties(CHR_PROPS_NOTIFY);
      datosCampo.setPermission(SECMODE_OPEN, SECMODE_NO_ACCESS);
      datosCampo.setFixedLen(4);
      datosCampo.begin();
    }
    // --------------------------------------------------------------
    // # effects: detiene la publicidad BLE si estaba activa.
    // +       detenerAnuncio() -->
    // --------------------------------------------------------------
    detenerAnuncio();
  }

  // --------------------------------------------------------------
  // detenerAnuncio() -->
  // --------------------------------------------------------------
  void detenerAnuncio() {
    if ( estaAnunciando() ) {
      Bluefruit.Advertising.stop();
    }
  }

  // --------------------------------------------------------------
  // # effects: consulta el estado de la publicidad BLE.
  // +       estaAnunciando() <--
  //     <--
  //     B
  // --------------------------------------------------------------
  bool estaAnunciando() {
    return Bluefruit.Advertising.isRunning();
  }

  void notificarCampo(uint16_t major, uint16_t minor) {
    if (!datosCampo.notifyEnabled()) return;
    uint8_t dato[] = { uint8_t(major >> 8), uint8_t(major), uint8_t(minor >> 8), uint8_t(minor) };
    datosCampo.notify(dato, sizeof(dato));
  }

  // --------------------------------------------------------------
  // # El anuncio continúa hasta detenerAnuncio(); el intervalo BLE se expresa en unidades de 0,625 ms.
  // # effects: configura y comienza la publicidad BLE.
  // + uuid: [N]_16, major: N, minor: N, rssi: Z
  //     -->
  //         emitirAnuncioIBeacon() -->
  // --------------------------------------------------------------
  void emitirAnuncioIBeacon( uint8_t * uuid, uint16_t major, uint16_t minor, int8_t rssi, bool campo ) {
    detenerAnuncio();

    Bluefruit.Advertising.clearData();
    Bluefruit.ScanResponse.clearData();

    BLEBeacon elBeacon( uuid, major, minor, rssi );
    elBeacon.setManufacturer( fabricanteID );

    Bluefruit.setTxPower( txPower );
    Bluefruit.setName( nombreEmisora );
    Bluefruit.ScanResponse.addName();

    Bluefruit.Advertising.setBeacon( elBeacon );
    if (campo) {
      notificarCampo(major, minor);
      Bluefruit.Advertising.setType(BLE_GAP_ADV_TYPE_CONNECTABLE_SCANNABLE_UNDIRECTED);
    }
    Bluefruit.Advertising.restartOnDisconnect( true );
    Bluefruit.Advertising.setInterval( 100, 100 ); // unidades de 0.625 ms

    Bluefruit.Advertising.start( 0 ); // 0 = anunciar hasta que se pare
  }
};

#endif
