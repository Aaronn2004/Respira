// -*- mode: c++ -*-
// ==============================================================
// Fichero:     NodoRespira.ino
// Descripción: Nodo sensor de Respira (SparkFun Pro nRF52840 Mini).
//              Mide de verdad ozono (SPEC ULPSM-O3), temperatura (DHT11)
//              y ruido (KY-037) y anuncia cada dato como iBeacon para
//              que lo recoja la app.
//
//   Cableado (ver Configuracion.h y doc/arduino.md):
//     SPEC ULPSM-O3  Vgas -> A3   Vref -> búfer -> A4 (ver doc/arduino.md)
//     DHT11          DATA -> 29 (pull-up 10k a 3V3)   VCC -> 3V3   GND
//     KY-037         AO -> A2     + -> 3V3 (¡no 5 V!)   G -> GND
//
//   Librerías (Arduino IDE > Gestor de librerías):
//     «DHT sensor library» (Adafruit) + «Adafruit Unified Sensor»
//
//   Monitor serie a 115200 baudios: se ve cada medida y el Vpp del
//   micrófono para calibrar el ruido.
// Diseño:      doc/arduino.md
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================

#include <bluefruit.h>

#undef min
#undef max

#include "LED.h"
#include "PuertoSerie.h"
#include "Configuracion.h"
#include "Conversiones.h"
#include "MedidorO3.h"
#include "MedidorTemperatura.h"
#include "MedidorRuido.h"
#include "Publicador.h"

namespace Globales {
  LED elLED( LED_BUILTIN );
  PuertoSerie elPuerto( 115200 );
  Publicador elPublicador;
  MedidorO3 elOzono;
  MedidorTemperatura laTemperatura;
  MedidorRuido elRuido;
};

// --------------------------------------------------------------
// # No espera al monitor USB: permite arrancar el nodo alimentado por batería.
// # effects: inicializa BLE, ADC y sensores habilitados; escribe por USB.
// setup()
// --------------------------------------------------------------
void setup() {
  using namespace Globales;
  // No se espera al puerto serie: con batería y sin USB se quedaría parada.
  delay( 1500 );
  elPuerto.escribir( "\nRespira - nodo " );
  elPuerto.escribir( Config::CODIGO_NODO );
  elPuerto.escribir( "\n---- inicio ----\n" );

  analogReference( AR_DEFAULT );
  analogReadResolution( 12 );
  elPublicador.encenderEmisora();
  if ( Config::MODO_O3 != Config::ModoSensor::Desactivado ) {
    elOzono.iniciar();
    elPuerto.escribir( "O3: estabilizacion de 60 min; sin ajuste automatico de cero.\n" );
  }
  if ( Config::TEMPERATURA_ACTIVA ) laTemperatura.iniciar();

  elLED.brillar( 500 );
}

namespace Loop {
  uint8_t contador = 0;
};

// --------------------------------------------------------------
// # Las magnitudes válidas comparten contador; los sensores desactivados o en diagnóstico no se anuncian.
// # effects: lee sensores, actualiza el contador, acciona el LED y emite por BLE y serie.
// ozono: MedidorO3, temperatura: MedidorTemperatura, ruido: MedidorRuido
// modoO3: ModoSensor, tempActiva: B, modoRuido: ModoSensor --> ejecutarCiclo()
// --------------------------------------------------------------
void ejecutarCiclo( MedidorO3 & elOzono, MedidorTemperatura & laTemperatura, MedidorRuido & elRuido,
                    Config::ModoSensor modoO3, bool tempActiva, Config::ModoSensor modoRuido ) {
  using namespace Loop;
  using Globales::elPuerto;
  using Globales::elLED;
  using Globales::elPublicador;

  unsigned long inicioCiclo = millis();
  contador++;

  bool o3Ok = false, tempOk = false, ruidoOk = false;
  float ppm = NAN, grados = NAN, db = NAN;
  if ( modoO3 != Config::ModoSensor::Desactivado ) ppm = elOzono.medir( o3Ok );
  if ( tempActiva ) grados = laTemperatura.medir( tempOk );
  if ( modoRuido != Config::ModoSensor::Desactivado ) db = elRuido.medir( ruidoOk );

  elPuerto.escribir( "\n#" );
  elPuerto.escribir( contador );
  if ( modoO3 != Config::ModoSensor::Desactivado ) {
    elPuerto.escribir( "  O3 Vgas=" );
    elPuerto.escribir( elOzono.getUltimoVgas(), 5 );
    elPuerto.escribir( " V Vref=" );
    elPuerto.escribir( elOzono.getUltimoVref(), 5 );
    elPuerto.escribir( " V" );
    if ( !elOzono.estaEstabilizado() ) elPuerto.escribir( " (estabilizando)" );
    else if ( o3Ok ) {
      elPuerto.escribir( " O3=" );
      elPuerto.escribir( ppm, 3 );
      elPuerto.escribir( " ppm (estimacion)" );
    } else elPuerto.escribir( " (sin medida valida)" );
    if ( modoO3 == Config::ModoSensor::Diagnostico ) elPuerto.escribir( " [solo USB]" );
  }
  if ( tempActiva ) {
    elPuerto.escribir( "  T = " );
    if ( tempOk ) {
      elPuerto.escribir( grados, 1 );
      elPuerto.escribir( " C" );
    } else elPuerto.escribir( "ERROR DHT11 (no se envia)" );
  }
  if ( modoRuido != Config::ModoSensor::Desactivado ) {
    elPuerto.escribir( "  Ruido Vpp=" );
    elPuerto.escribir( elRuido.getUltimoVpp(), 4 );
    elPuerto.escribir( " V" );
    if ( elRuido.haySaturacion() ) elPuerto.escribir( " (saturacion)" );
    else if ( ruidoOk ) {
      elPuerto.escribir( " Ruido=" );
      elPuerto.escribir( db, 1 );
      elPuerto.escribir( " dB aprox." );
    } else elPuerto.escribir( " (sin medida valida)" );
    if ( modoRuido == Config::ModoSensor::Diagnostico ) elPuerto.escribir( " [solo USB]" );
  }
  elPuerto.escribir( "\n" );
  elLED.brillar( 50 );

  if ( o3Ok && modoO3 == Config::ModoSensor::Publicacion ) {
    elPublicador.publicar( Conversiones::TIPO_O3, Conversiones::minorO3( ppm ), contador, Config::TIEMPO_ANUNCIO_MS );
  }
  if ( tempOk ) {
    elPublicador.publicar( Conversiones::TIPO_TEMPERATURA, Conversiones::minorTemperatura( grados ), contador, Config::TIEMPO_ANUNCIO_MS );
  }
  if ( ruidoOk && modoRuido == Config::ModoSensor::Publicacion ) {
    elPublicador.publicar( Conversiones::TIPO_RUIDO, Conversiones::minorRuido( db ), contador, Config::TIEMPO_ANUNCIO_MS );
  }
  unsigned long duracion = millis() - inicioCiclo;
  if ( duracion < Config::CICLO_MINIMO_MS ) delay( Config::CICLO_MINIMO_MS - duracion );
}

// # effects: ejecuta un ciclo con los medidores y modos configurados del nodo.
// loop()
void loop() {
  using namespace Globales;
  ejecutarCiclo( elOzono, laTemperatura, elRuido, Config::MODO_O3,
                 Config::TEMPERATURA_ACTIVA, Config::MODO_RUIDO );
}
