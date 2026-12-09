// -*- mode: c++ -*-
// ==============================================================
// Fichero: MedidorRuido.h
// Descripción: KY-037, adquisición analógica, Vpp de diagnóstico y
// RMS ponderado A (estimación calibrada contra sonómetro).
// Diseño: doc/arduino.md
// ==============================================================

#ifndef MEDIDOR_RUIDO_H_INCLUIDO
#define MEDIDOR_RUIDO_H_INCLUIDO

#include "Configuracion.h"
#include "Conversiones.h"
#include "FiltroPonderacionA.h"

class MedidorRuido {
private:
  const float rmsRef, dbRef, rmsMin, rmsMax;
  float ultimoVpp = NAN, ultimoVppMax = NAN, ultimoVmin = NAN, ultimoVmax = NAN, ultimoRmsA = NAN;
  float frecuenciaMuestreoHz = 0.0f;
  bool saturado = false, tiempoValido = false;
  unsigned long retrasadas = 0;

  // El núcleo Adafruit usa el contador de ciclos si DWT está activo;
  // micros() sin DWT tiene resolución de tick RTOS, insuficiente a 20 kHz.
  // Usamos CYCCNT directamente para que el desbordamiento de 32 bits
  // sea modular (micros() del núcleo divide CYCCNT y no conserva ese módulo).
#if defined(ARDUINO_ARCH_NRF52)
  static constexpr uint32_t TICKS_US = F_CPU / 1000000UL;
  static void iniciarReloj() { if (!dwt_enabled()) dwt_enable(); }
  static uint32_t relojMuestreo() { return DWT->CYCCNT; }
#else
  // Para las pruebas de software, el reloj simulado sí rebosa a 32 bits en µs.
  static constexpr uint32_t TICKS_US = 1;
  static void iniciarReloj() {}
  static uint32_t relojMuestreo() { return static_cast<uint32_t>(micros()); }
#endif
  static constexpr uint32_t PERIODO_TICKS = TICKS_US * Config::RUIDO_PERIODO_US;
  static constexpr uint32_t RETRASO_MAX_TICKS = TICKS_US * Config::RUIDO_MAX_RETRASO_US;

  // # Espera el siguiente instante; las muestras retrasadas se contabilizan.
  // # effects: consulta el reloj de alta resolución, lee una muestra ADC, actualiza la planificación.
  // proxima: N, ahora: N --> muestra() --> Z
  int muestra( uint32_t & proxima, uint32_t & ahora ) {
    do { ahora = relojMuestreo(); }
    while ( static_cast<int32_t>(ahora - proxima) < 0 );
    uint32_t atraso = ahora - proxima;
    if ( atraso > RETRASO_MAX_TICKS ) ++retrasadas;
    // No recuperar una muestra perdida con varias consecutivas sin separación.
    if ( atraso >= PERIODO_TICKS ) {
      tiempoValido = false;
      proxima = ahora;
    }
    proxima += PERIODO_TICKS;
    return analogRead(Config::PIN_RUIDO_AO);
  }

public:
  // rmsRef: R, dbRef: R, rmsMin: R, rmsMax: R --> MedidorRuido()
  MedidorRuido( float referenciaRms = Config::RUIDO_RMS_A_REF,
                float referenciaDb = Config::RUIDO_DB_REF,
                float minimo = Config::RUIDO_RMS_A_MIN,
                float maximo = Config::RUIDO_RMS_A_MAX )
    : rmsRef(referenciaRms), dbRef(referenciaDb), rmsMin(minimo), rmsMax(maximo) {}

  // # Captura 1 s en 8 ventanas de 125 ms, tras una ventana de asentamiento.
  // # Conserva Vpp (diagnóstico) y calcula RMS A para una estimación acústica.
  // # effects: lee ADC y reloj, actualiza las últimas métricas y validez.
  // medir() --> (db: R, ok: B)
  float medir( bool & ok ) {
    saturado = false;
    tiempoValido = true;
    retrasadas = 0;
    FiltroPonderacionA filtro;
    iniciarReloj();
    const uint32_t inicio = relojMuestreo();
    uint32_t proxima = inicio, instante = inicio;
    float sumaRms = 0.0f, sumaVpp2 = 0.0f;
    int globalMin = Config::ADC_MAXIMO, globalMax = 0;
    ultimoVppMax = 0.0f;

    // Desechar el transitorio inicial del filtro al eliminar la continua de AO.
    for ( unsigned long k = 0; k < Config::RUIDO_MUESTRAS_VENTANA; ++k ) {
      int cruda = muestra(proxima, instante);
      filtro.filtrar( Conversiones::voltios(cruda, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO) );
    }
    for ( int i = 0; i < Config::RUIDO_VENTANAS; ++i ) {
      int minimo = Config::ADC_MAXIMO, maximo = 0;
      for ( unsigned long k = 0; k < Config::RUIDO_MUESTRAS_VENTANA; ++k ) {
        int cruda = muestra(proxima, instante);
        if ( cruda < 0 || cruda > Config::ADC_MAXIMO ) saturado = true;
        if ( cruda < minimo ) minimo = cruda;
        if ( cruda > maximo ) maximo = cruda;
        float v = Conversiones::voltios(cruda, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO);
        float a = filtro.filtrar(v);
        sumaRms += a * a;
      }
      if ( minimo < globalMin ) globalMin = minimo;
      if ( maximo > globalMax ) globalMax = maximo;
      float vpp = Conversiones::voltios(maximo - minimo, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO);
      if ( vpp > ultimoVppMax ) ultimoVppMax = vpp;
      sumaVpp2 += vpp * vpp;
    }
    ultimoVmin = Conversiones::voltios(globalMin, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO);
    ultimoVmax = Conversiones::voltios(globalMax, Config::ADC_VOLTIOS_FONDO, Config::ADC_MAXIMO);
    ultimoVpp = sqrtf(sumaVpp2 / Config::RUIDO_VENTANAS);
    ultimoRmsA = sqrtf(sumaRms / (Config::RUIDO_MUESTRAS_VENTANA * Config::RUIDO_VENTANAS));
    saturado = saturado || ultimoVmin <= Config::RUIDO_MARGEN_RAIL_V ||
      ultimoVmax >= Config::RUIDO_TENSION_ALIMENTACION_V - Config::RUIDO_MARGEN_RAIL_V;

    // Un retraso de un periodo pierde la cadencia. También se excluye la
    // captura si más del 1% de muestras excede el margen de jitter.
    constexpr unsigned long muestras = Config::RUIDO_MUESTRAS_VENTANA * (Config::RUIDO_VENTANAS + 1);
    frecuenciaMuestreoHz = (muestras - 1) * (1000000.0f * TICKS_US) / (instante - inicio);
    tiempoValido = tiempoValido && retrasadas <= muestras / 100;
    bool calibrado = Conversiones::esFinito(rmsMin) && Conversiones::esFinito(rmsMax) && rmsMin > 0.0f &&
      rmsMin < rmsMax && rmsRef >= rmsMin && rmsRef <= rmsMax &&
      dbRef >= Conversiones::RUIDO_DB_MIN && dbRef <= Conversiones::RUIDO_DB_MAX;
    float db = Conversiones::decibelios(ultimoRmsA, rmsRef, dbRef);
    ok = tiempoValido && !saturado && ultimoVpp > 0.0f && calibrado &&
      ultimoRmsA >= rmsMin && ultimoRmsA <= rmsMax && Conversiones::esFinito(db);
    return ok ? db : NAN;
  }

  float getUltimoVpp() const { return ultimoVpp; }
  float getUltimoVppMax() const { return ultimoVppMax; }
  float getUltimoVmin() const { return ultimoVmin; }
  float getUltimoVmax() const { return ultimoVmax; }
  float getUltimoRmsA() const { return ultimoRmsA; }
  float getFrecuenciaMuestreoHz() const { return frecuenciaMuestreoHz; }
  bool haySaturacion() const { return saturado; }
  bool muestreoValido() const { return tiempoValido; }
  unsigned long getMuestrasRetrasadas() const { return retrasadas; }
};

#endif
