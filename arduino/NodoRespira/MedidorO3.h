// -*- mode: c++ -*-
// ==============================================================
// Fichero:     MedidorO3.h
// Descripción: Adquisición de Vgas y Vref (con búfer) del SPEC ULPSM-O3.
//              Solo convierte a ppm con parámetros verificados y después
//              de la estabilización; no calibra el cero en cada arranque.
// Diseño:      doc/arduino.md
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#ifndef MEDIDOR_O3_H_INCLUIDO
#define MEDIDOR_O3_H_INCLUIDO

#include "Configuracion.h"
#include "Conversiones.h"

class MedidorO3 {
private:
  const float offsetCero;
  const float m;
  unsigned long inicio = 0;
  bool estabilizado = false;
  float ultimoVgas = NAN;
  float ultimoVref = NAN;
  float ultimaExcursion = NAN;
  const float excursionMax;

public:
  // sensibilidad: R, cero: R --> MedidorO3()
  MedidorO3( float sensibilidad = Config::O3_SENSIBILIDAD_NA_PPM,
             float cero = Config::O3_OFFSET_CERO_V,
             float maxExcursion = Config::O3_MAX_EXCURSION_V )
    : offsetCero( cero ),
      m( Conversiones::voltiosPorPpm( sensibilidad, Config::O3_GANANCIA_TIA_KV_A ) ),
      excursionMax(maxExcursion) {}

  // # effects: registra el instante de arranque (sin calibración automática).
  // iniciar()
  void iniciar() {
    inicio = millis();
    estabilizado = false;
  }

  // # effects: adquiere y conserva las tensiones; comprueba estabilización y rango.
  // medir() --> (ppm: R, ok: B)
  float medir( bool & ok ) {
    float sumaGas = 0.0f, sumaRef = 0.0f;
    bool adcValido = true;
    int minimoDelta = Config::ADC_MAXIMO, maximoDelta = -Config::ADC_MAXIMO;
    for ( int i = 0; i < Config::O3_MUESTRAS_MEDIDA; i++ ) {
      int gas = analogRead( Config::PIN_O3_VGAS );
      int ref = analogRead( Config::PIN_O3_VREF );
      if ( gas <= 0 || gas >= Config::ADC_MAXIMO || ref <= 0 || ref >= Config::ADC_MAXIMO ) {
        adcValido = false;
      }
      int delta = gas - ref;
      if ( delta < minimoDelta ) minimoDelta = delta;
      if ( delta > maximoDelta ) maximoDelta = delta;
      sumaGas += gas;
      sumaRef += ref;
      delay( 5 );
    }
    ultimoVgas = Conversiones::voltios( sumaGas / Config::O3_MUESTRAS_MEDIDA,
                                         Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO );
    ultimoVref = Conversiones::voltios( sumaRef / Config::O3_MUESTRAS_MEDIDA,
                                         Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO );
    ultimaExcursion = Conversiones::voltios(maximoDelta - minimoDelta, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO);
    // Vref debe estar cerca de V+/2. Banda amplia de diagnóstico, no
    // sustituye a comprobar físicamente alimentación, búfer y cableado.
    bool referenciaValida = ultimoVref >= 1.2f && ultimoVref <= 1.8f;
    if ( !estabilizado && millis() - inicio >= Config::O3_ESTABILIZACION_MS ) {
      estabilizado = true;
    }
    float ppm = Conversiones::ppmO3( ultimoVgas, ultimoVref, offsetCero, m );
    ok = adcValido && referenciaValida && estabilizado && Conversiones::esFinito(excursionMax) &&
         excursionMax > 0.0f && ultimaExcursion <= excursionMax && Conversiones::esFinito( ppm )
         && ppm >= 0.0f && ppm <= Config::O3_MAX_PPM;
    return ok ? ppm : NAN;
  }

  // getUltimoVgas() --> R
  float getUltimoVgas() const { return ultimoVgas; }
  // getUltimoVref() --> R
  float getUltimoVref() const { return ultimoVref; }
  // getUltimaExcursion() --> R
  float getUltimaExcursion() const { return ultimaExcursion; }
  // estaEstabilizado() --> B
  bool estaEstabilizado() const { return estabilizado; }
};

#endif
