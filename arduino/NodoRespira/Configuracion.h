// -*- mode: c++ -*-
// ==============================================================
// Fichero:     Configuracion.h
// Descripción: Todo lo que hay que tocar para montar un nodo: código
//              del sensor, pines y calibración. El resto del código no
//              se toca.
// Diseño:      doc/arduino.md
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#ifndef CONFIGURACION_H_INCLUIDO
#define CONFIGURACION_H_INCLUIDO

#include <Arduino.h>

// Perfil y pines pueden cambiarse aquí o con -DRESPIRA_PERFIL / -DRESPIRA_PIN_...
// 0 = montaje completo; 1 = solo DHT11; 2 = solo SPEC; 3 = solo KY-037;
// 4 = montaje doble de diagnóstico; 5 = ensayo de campo del montaje doble.
#ifndef RESPIRA_PERFIL
#define RESPIRA_PERFIL 4
#endif
#ifndef RESPIRA_PIN_O3_VGAS
#define RESPIRA_PIN_O3_VGAS 5
#endif
#ifndef RESPIRA_PIN_O3_VREF
#define RESPIRA_PIN_O3_VREF 28
#endif
#ifndef RESPIRA_PIN_DHT11
#define RESPIRA_PIN_DHT11 29
#endif
#ifndef RESPIRA_PIN_RUIDO_AO
#define RESPIRA_PIN_RUIDO_AO (RESPIRA_PERFIL >= 3 ? 28 : 4)
#endif

namespace Config {
  // Publicacion es el visto bueno explícito del técnico DESPUÉS de
  // comprobar físicamente el montaje y completar la calibración.
  // Los parámetros ausentes siguen bloqueando el envío incluso si se elige Publicacion.
  enum class ModoSensor { Desactivado, Diagnostico, Publicacion, Campo };
  enum class Perfil { Integrado, Temperatura, Ozono, Ruido, TemperaturaRuido, Campo };
  static_assert( RESPIRA_PERFIL >= 0 && RESPIRA_PERFIL <= 5, "Perfil Respira desconocido" );
  constexpr Perfil PERFIL = static_cast<Perfil>( RESPIRA_PERFIL );

  // El DHT11 ya viajó físicamente a Android/API con el perfil individual.
  // Una compilación con RESPIRA_TEMP_OFFSET_C declara el ajuste ya verificado.
  constexpr ModoSensor AJUSTE_O3 = ModoSensor::Diagnostico;
#ifdef RESPIRA_TEMP_OFFSET_C
  static_assert(PERFIL != Perfil::Campo, "El ensayo de campo usa solo lecturas brutas");
  constexpr ModoSensor AJUSTE_TEMPERATURA = ModoSensor::Publicacion;
#else
  constexpr ModoSensor AJUSTE_TEMPERATURA = ModoSensor::Diagnostico;
#endif
  constexpr ModoSensor AJUSTE_RUIDO = ModoSensor::Diagnostico;

  constexpr ModoSensor MODO_O3 = PERFIL == Perfil::Integrado || PERFIL == Perfil::Ozono
    ? AJUSTE_O3 : ModoSensor::Desactivado;
  constexpr bool sensorEnCampo = PERFIL == Perfil::Campo;
  constexpr ModoSensor MODO_TEMPERATURA = sensorEnCampo ? ModoSensor::Campo :
    (PERFIL == Perfil::Integrado || PERFIL == Perfil::Temperatura || PERFIL == Perfil::TemperaturaRuido
      ? AJUSTE_TEMPERATURA : ModoSensor::Desactivado);
  constexpr ModoSensor MODO_RUIDO = sensorEnCampo ? ModoSensor::Campo :
    (PERFIL == Perfil::Integrado || PERFIL == Perfil::Ruido || PERFIL == Perfil::TemperaturaRuido
      ? AJUSTE_RUIDO : ModoSensor::Desactivado);

  constexpr bool activo( ModoSensor modo ) { return modo != ModoSensor::Desactivado; }

  // ---- Identidad del nodo ----
  // Debe existir en la BD. UUID = RESPIRA- + el código de 8 caracteres.
  constexpr char CODIGO_NODO[] = "RSP-4F7K";
  constexpr bool caracterCodigo( char c ) {
    return ( c >= 'A' && c <= 'Z' ) || ( c >= '0' && c <= '9' );
  }
  static_assert( sizeof(CODIGO_NODO) == 9 && CODIGO_NODO[0] == 'R' &&
                 CODIGO_NODO[1] == 'S' && CODIGO_NODO[2] == 'P' && CODIGO_NODO[3] == '-' &&
                 caracterCodigo( CODIGO_NODO[4] ) && caracterCodigo( CODIGO_NODO[5] ) &&
                 caracterCodigo( CODIGO_NODO[6] ) && caracterCodigo( CODIGO_NODO[7] ),
                 "El codigo del nodo debe ser RSP- y 4 letras mayusculas o digitos" );

  // ---- Pines (SparkFun Pro nRF52840 Mini: pin N de Arduino = P0.N) ----
  // SPEC: Vgas -> 5 (A3), Vref con seguidor de tensión -> 28 (A4).
  // DHT11: DATA -> 29; pull-up de 4,7..10 kΩ a 3V3 si el módulo no lo lleva.
  // KY-037: AO -> 4 (A2), + -> 3V3, G -> GND; nunca 5 V en GPIO.
  // Los perfiles Ruido y TemperaturaRuido usan 28 con SPEC desactivado y desconectado.
  constexpr int PIN_O3_VGAS = RESPIRA_PIN_O3_VGAS;
  constexpr int PIN_O3_VREF = RESPIRA_PIN_O3_VREF;
  constexpr int PIN_DHT11 = RESPIRA_PIN_DHT11;
  constexpr int PIN_RUIDO_AO = RESPIRA_PIN_RUIDO_AO;

  // Entradas ADC de la variante SparkFun, excluido P0.02:
  // mantenerlo a nivel bajo durante reset puede borrar la aplicación.
  constexpr bool pinAnalogicoSeguro( int p ) {
    return p == 3 || p == 4 || p == 5 || ( p >= 28 && p <= 31 );
  }
  // GPIO expuestos de P0, sin botones, LEDs, NFC, Qwiic ni pin de borrado.
  constexpr bool pinDigitalSeguro( int p ) {
    return pinAnalogicoSeguro( p ) || p == 15 || p == 17 || ( p >= 19 && p <= 23 );
  }
  constexpr bool compatibles( ModoSensor a, int pa, ModoSensor b, int pb ) {
    return !activo(a) || !activo(b) || pa != pb;
  }

  static_assert( !activo(MODO_O3) || ( pinAnalogicoSeguro(PIN_O3_VGAS) &&
                 pinAnalogicoSeguro(PIN_O3_VREF) && PIN_O3_VGAS != PIN_O3_VREF ),
                 "SPEC: pines ADC seguros y distintos" );
  static_assert( !activo(MODO_TEMPERATURA) || pinDigitalSeguro(PIN_DHT11),
                 "DHT11: GPIO no disponible o reservado" );
  static_assert( !activo(MODO_RUIDO) || pinAnalogicoSeguro(PIN_RUIDO_AO),
                 "KY-037: se necesita un pin ADC seguro" );
  static_assert( compatibles(MODO_O3,PIN_O3_VGAS,MODO_TEMPERATURA,PIN_DHT11) &&
                 compatibles(MODO_O3,PIN_O3_VREF,MODO_TEMPERATURA,PIN_DHT11) &&
                 compatibles(MODO_O3,PIN_O3_VGAS,MODO_RUIDO,PIN_RUIDO_AO) &&
                 compatibles(MODO_O3,PIN_O3_VREF,MODO_RUIDO,PIN_RUIDO_AO) &&
                 compatibles(MODO_TEMPERATURA,PIN_DHT11,MODO_RUIDO,PIN_RUIDO_AO),
                 "Dos sensores activos no pueden compartir un pin de senal" );

  // ---- ADC ----
  // AR_DEFAULT: referencia interna (fondo 3,6 V, no es el límite eléctrico GPIO).
  const float ADC_VOLTIOS_FONDO = 3.6f;
  constexpr int ADC_MAXIMO = 4095;

  // ---- Ozono (SPEC ULPSM-O3 968-046) ----
  // Calibrar el cero con referencia sin ozono y la sensibilidad de la etiqueta.
  // No cambiar a Publicacion hasta verificar el montaje y la comparación SEN-01.
  const float O3_SENSIBILIDAD_NA_PPM = 0.0f;
  const float O3_OFFSET_CERO_V = NAN;
  const float O3_MAX_EXCURSION_V = NAN; // máximo Vpp de Vgas-Vref aceptado tras verificar estabilidad
  const float O3_GANANCIA_TIA_KV_A = 499.0f;
  const unsigned long O3_ESTABILIZACION_MS = 60UL * 60UL * 1000UL;
  const float O3_MAX_PPM = 5.0f; // límite del sensor/API, no precisión
  constexpr int O3_MUESTRAS_MEDIDA = 20;

  // ---- Temperatura (DHT11) ----
  // T corregida = T bruta + (T referencia - T bruta).
  // El contrato de API efectivo y el DHT11 limitan a 0..50 °C, más estricto que SEN-02.
#ifdef RESPIRA_TEMP_OFFSET_C
  const float TEMP_OFFSET_C = RESPIRA_TEMP_OFFSET_C;
#else
  const float TEMP_OFFSET_C = NAN;
#endif
  const float TEMP_MIN_C = 0.0f;
  const float TEMP_MAX_C = 50.0f;

  // ---- Ruido (KY-037, estimación dB(A)) ----
  // Calibrar VrmsA con un sonómetro de referencia y validar el error en
  // varios niveles y espectros. No es un sonómetro homologado.
  const float RUIDO_DB_REF = NAN;
  const float RUIDO_RMS_A_REF = 0.0f;
  // Intervalo de amplitudes ponderadas contrastadas (incluido el punto de referencia).
  const float RUIDO_RMS_A_MIN = NAN;
  const float RUIDO_RMS_A_MAX = NAN;
  const float RUIDO_TENSION_ALIMENTACION_V = 3.3f;
  const float RUIDO_MARGEN_RAIL_V = 0.05f;
  constexpr unsigned long RUIDO_MUESTREO_HZ = 20000;
  constexpr unsigned long RUIDO_PERIODO_US = 1000000UL / RUIDO_MUESTREO_HZ;
  constexpr unsigned long RUIDO_MAX_RETRASO_US = 10;
  constexpr unsigned long RUIDO_VENTANA_MS = 125;
  constexpr int RUIDO_VENTANAS = 8;
  constexpr unsigned long RUIDO_MUESTRAS_VENTANA = RUIDO_MUESTREO_HZ * RUIDO_VENTANA_MS / 1000;
  static_assert( RUIDO_MUESTREO_HZ == 20000, "Los coeficientes A requieren 20 kHz" );

  // ---- Envío ----
  const long TIEMPO_ANUNCIO_MS = 2000;
  const unsigned long CICLO_MINIMO_MS = 2500;
  const int8_t POTENCIA_TX_DBM = 4;
  const int8_t RSSI_A_1_METRO = -53;
}

#endif
