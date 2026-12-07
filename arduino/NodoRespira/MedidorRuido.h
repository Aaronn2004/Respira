// -*- mode: c++ -*-
// ==============================================================
// Fichero:     MedidorRuido.h
// Descripción: Ruido con el KY-037 (salida analógica AO). Mide la
//              tensión pico a pico en ventanas cortas y la pasa a dB
//              con el punto de calibración de Configuracion.h.
//              Son dB APROXIMADOS: el KY-037 no es un sonómetro.
// Diseño:      doc/arduino.md
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#ifndef MEDIDOR_RUIDO_H_INCLUIDO
#define MEDIDOR_RUIDO_H_INCLUIDO

#include "Configuracion.h"
#include "Conversiones.h"

// # Estima el ruido y conserva la amplitud de la última medida.
class MedidorRuido {
private:
  float ultimoVpp = 0.0f;
  bool saturado = false;
  const float vppRef;
  const float dbRef;

  // --------------------------------------------------------------
  // # Devuelve la tensión pico a pico en voltios.
  // # effects: lee el ADC y el reloj durante la ventana de muestreo.
  // -       vppVentana() --x
  //     <--
  //     R
  // --------------------------------------------------------------
  float vppVentana() {
    int minimo = (int) Config::ADC_MAXIMO, maximo = 0;
    unsigned long inicio = millis();
    while ( millis() - inicio < Config::RUIDO_VENTANA_MS ) {
      int v = analogRead( Config::PIN_RUIDO_AO );
      if ( v < minimo ) minimo = v;
      if ( v > maximo ) maximo = v;
    }
    if ( maximo < minimo ) return 0.0f;
    float vMin = Conversiones::voltios( minimo, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO );
    float vMax = Conversiones::voltios( maximo, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO );
    if ( vMin <= Config::RUIDO_MARGEN_RAIL_V
         || vMax >= Config::RUIDO_TENSION_ALIMENTACION_V - Config::RUIDO_MARGEN_RAIL_V ) {
      saturado = true;
    }
    return vMax - vMin;
  }

public:
  // referenciaVpp: R, referenciaDb: R --> MedidorRuido()
  MedidorRuido( float referenciaVpp = Config::RUIDO_VPP_REF,
                float referenciaDb = Config::RUIDO_DB_REF )
    : vppRef( referenciaVpp ), dbRef( referenciaDb ) {}

  // --------------------------------------------------------------
  // # Promedia las ventanas en energía, no directamente en dB; el KY-037 proporciona una aproximación.
  // # effects: lee el ADC y actualiza la última amplitud medida.
  // +       medir() --> (db: R, ok: B)
  //     <--
  //     R
  // --------------------------------------------------------------
  float medir( bool & ok ) {
    saturado = false;
    float sumaCuadrados = 0.0f;
    for ( int i = 0; i < Config::RUIDO_VENTANAS; i++ ) {
      float vpp = vppVentana();
      sumaCuadrados += vpp * vpp;
    }
    ultimoVpp = sqrtf( sumaCuadrados / Config::RUIDO_VENTANAS );
    float db = Conversiones::decibelios( ultimoVpp, vppRef, dbRef );
    ok = !saturado && isfinite( db );
    return ok ? db : NAN;
  }

  // Para calibrar: el Vpp de la última medida (se escribe por el monitor serie)
  // --------------------------------------------------------------
  // # Amplitud de la última medida, útil para calibrar con el monitor serie.
  // +       getUltimoVpp() <--
  //     <--
  //     R
  // --------------------------------------------------------------
  float getUltimoVpp() const { return ultimoVpp; }

  // haySaturacion() --> B
  bool haySaturacion() const { return saturado; }
};

#endif
