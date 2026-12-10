// ==============================================================
// Fichero:     bluefruit.h  (MOCK para los tests en el PC)
// Descripción: En vez de emitir por radio, apunta cada iBeacon que se
//              habría anunciado (historial) para comprobarlo en el test.
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#pragma once
#include "Arduino.h"
#include <array>
#include <string.h>
#include <vector>
struct BeaconAnunciado {
  uint8_t uuid[16];
  uint16_t major;
  uint16_t minor;
  int8_t rssi;
  uint16_t fabricante;
  bool anunciando;
};
inline BeaconAnunciado ultimoBeacon = {};
inline std::vector<BeaconAnunciado> historial;
inline std::vector<std::array<uint8_t, 4>> notificacionesCampo;
inline bool suscriptorCampo = false;
constexpr int CHR_PROPS_NOTIFY = 1, SECMODE_OPEN = 1, SECMODE_NO_ACCESS = 0;
constexpr int BLE_GAP_ADV_TYPE_CONNECTABLE_SCANNABLE_UNDIRECTED = 1;

struct BLEService {
  explicit BLEService(const char *) {}
  void begin() {}
};
struct BLECharacteristic {
  explicit BLECharacteristic(const char *) {}
  void begin() { iniciada = true; }
  void setProperties(int) {}
  void setPermission(int, int) {}
  void setFixedLen(unsigned int) {}
  bool notifyEnabled() const { return iniciada && suscriptorCampo; }
  void notify(const uint8_t *datos, unsigned int longitud) {
    if (longitud == 4) notificacionesCampo.push_back({datos[0], datos[1], datos[2], datos[3]});
  }
private:
  bool iniciada = false;
};
struct BLEBeacon {
  BeaconAnunciado datos;
  BLEBeacon(uint8_t const uuid[16], uint16_t major, uint16_t minor, int8_t rssi) {
    memcpy(datos.uuid, uuid, 16);
    datos.major = major; datos.minor = minor; datos.rssi = rssi; datos.fabricante = 0;
  }
  void setManufacturer(uint16_t fabricante) { datos.fabricante = fabricante; }
};
struct DatosAnuncioMock { void clearData() {} void addName() {} };
struct AnuncioMock : DatosAnuncioMock {
  void stop() { ultimoBeacon.anunciando = false; }
  bool isRunning() { return ultimoBeacon.anunciando; }
  void setBeacon(BLEBeacon & beacon) { ultimoBeacon = beacon.datos; historial.push_back(beacon.datos); }
  void restartOnDisconnect(bool) {}
  void setInterval(int, int) {}
  void setType(int) {}
  void start(int) { ultimoBeacon.anunciando = true; }
};
struct BluefruitMock {
  AnuncioMock Advertising;
  DatosAnuncioMock ScanResponse;
  void begin(int, int) {}
  void setTxPower(int8_t) {}
  void setName(const char *) {}
};
inline BluefruitMock Bluefruit;
