// ==============================================================
// Fichero:     NodoRespiraTest.cpp
// Descripción: Tests del nodo sensor en el PC (g++ con mocks de Arduino,
//              Bluefruit y DHT). Prueban las conversiones, los tres
//              medidores con entradas analógicas fijadas y el loop()
//              completo (qué iBeacons salen y con qué major/minor).
//              Ejecutar desde la carpeta arduino:
//   g++ -std=c++17 -I tests/mocks -I NodoRespira -x c++ tests/NodoRespiraTest.cpp -o tests/nodo && tests/nodo
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
#include <cstdio>
#include <cstring>
#include <cmath>
#include "NodoRespira.ino"

static int ok = 0, fallos = 0;
// --------------------------------------------------------------
// # effects: actualiza los contadores de pruebas y escribe el resultado.
// c: B, nombre: Text --> comprobar()
// --------------------------------------------------------------
void comprobar( bool c, const char * nombre ) {
  if ( c ) { ok++; printf( "ok     - %s\n", nombre ); }
  else { fallos++; printf( "FALLO  - %s\n", nombre ); }
}
// --------------------------------------------------------------
// a: R, b: R, tol: R --> cerca() --> B
// --------------------------------------------------------------
bool cerca( float a, float b, float tol ) { return fabsf( a - b ) <= tol; }
// --------------------------------------------------------------
// # Reconstruye una lectura ADC de 12 bits con fondo de escala de 3,6 V.
// v: R --> adc() --> Z
// --------------------------------------------------------------
int adc( float v ) { return (int) lroundf( v * 4095.0f / 3.6f ); }

// --------------------------------------------------------------
// # Devuelve cero si pasan todas las comprobaciones.
// # effects: ejecuta las pruebas con periféricos simulados y escribe el resultado.
// main() --> Z
// --------------------------------------------------------------
int main() {
  using namespace Conversiones;

  // ---- Conversiones ----
  comprobar( minorO3( 0.0425f ) == 43, "O3: ppm x 1000 redondeado" );
  comprobar( minorO3( -1.0f ) == 0 && minorO3( 99.0f ) == 32767, "O3: acotado a 0..32767" );
  comprobar( minorTemperatura( 21.46f ) == 215, "temperatura: décimas de grado" );
  comprobar( minorTemperatura( -5.5f ) == -55, "temperatura negativa" );
  comprobar( minorRuido( 63.27f ) == 633, "ruido: décimas de dB" );
  comprobar( major( TIPO_TEMPERATURA, 200 ) == ( 12 << 8 ) + 200, "major = (tipo << 8) + contador" );
  comprobar( cerca( decibelios( 0.10f, 0.10f, 60.0f ), 60.0f, 0.01f ), "dB: en el punto de calibración da el valor de referencia" );
  comprobar( cerca( decibelios( 0.20f, 0.10f, 60.0f ), 66.02f, 0.05f ), "dB: el doble de Vpp son +6 dB" );
  comprobar( isnan( decibelios( 0.0f, 0.10f, 60.0f ) ), "dB: sin señal se descarta" );
  comprobar( isnan( decibelios( 0.10f, 0.0f, 60.0f ) ), "dB: referencia sin calibrar se descarta" );
  comprobar( isnan( decibelios( 0.10f, 0.10f, NAN ) ), "dB: referencia NaN se descarta" );
  comprobar( isnan( decibelios( 0.001f, 0.10f, 60.0f ) ), "dB: fuera de rango no se fuerza al mínimo" );
  comprobar( cerca( voltiosPorPpm( -42.54f, 499.0f ), -0.02122746f, 1e-7f ), "sensibilidad del SPEC en V/ppm" );
  comprobar( ppmO3( 1.0f, 1.0f, 0.0f, -0.0212f ) == 0.0f, "O3: sin diferencia, 0 ppm" );
  comprobar( isnan( ppmO3( 1.0f, 1.0f, 0.0f, 0.0f ) ), "O3: sensibilidad sin configurar" );
  comprobar( isnan( ppmO3( 1.0f, 1.0f, NAN, -0.0212f ) ), "O3: cero sin configurar" );
  comprobar( ppmO3( 1.1f, 1.0f, 0.0f, -0.0212f ) < 0.0f, "O3: la polaridad incorrecta no se oculta" );

  // ---- MedidorO3 con el ADC simulado ----
  {
    // Solo parámetros de prueba, no son los de la placa física.
    MedidorO3 o3( -42.54f, -0.010f );
    o3.iniciar();
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 1.490f - 0.02123f ) : adc( 1.500f ); };
    bool bien = false;
    comprobar( isnan( o3.medir( bien ) ) && !bien, "O3: no publica durante estabilización" );
    comprobar( cerca( o3.getUltimoVref(), 1.500f, 0.002f ), "O3: conserva Vref durante diagnóstico" );
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    comprobar( cerca( o3.medir( bien ), 1.0f, 0.05f ) && bien, "O3: ~21 mV por debajo del cero son ~1 ppm" );
    // El arranque no recalibra ni borra la concentración real.
    o3.iniciar();
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    comprobar( cerca( o3.medir( bien ), 1.0f, 0.05f ) && bien, "O3: el offset no cambia al reiniciar" );
    MedidorO3 sinCalibrar( 0.0f, NAN );
    sinCalibrar.iniciar();
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    comprobar( isnan( sinCalibrar.medir( bien ) ) && !bien, "O3: sin parámetros no publica tras estabilización" );
    mock::analogico = []( int ) { return 0; };
    comprobar( isnan( o3.medir( bien ) ) && !bien, "O3: entrada a cero no es una medida válida" );
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 1.7f ) : adc( 1.5f ); };
    comprobar( isnan( o3.medir( bien ) ) && !bien, "O3: concentración negativa no se publica como cero" );
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 0.5f ) : adc( 1.5f ); };
    comprobar( isnan( o3.medir( bien ) ) && !bien, "O3: valor fuera del rango de API se descarta" );
  }

  // ---- MedidorTemperatura (DHT11) ----
  {
    MedidorTemperatura t;
    t.iniciar();
    bool bien = false;
    mock::temperaturaDHT = 21.5f;
    comprobar( t.medir( bien ) == 21.5f && bien, "DHT11: lee la temperatura" );
    mock::temperaturaDHT = NAN;
    t.medir( bien );
    comprobar( !bien, "DHT11: si falla lo dice (no inventa un valor)" );
    mock::temperaturaDHT = INFINITY;
    t.medir( bien );
    comprobar( !bien, "DHT11: descarta una lectura infinita" );
    mock::temperaturaDHT = 51.0f;
    t.medir( bien );
    comprobar( !bien, "DHT11: descarta lectura fuera del rango" );
    mock::temperaturaDHT = 0.0f;
    comprobar( t.medir( bien ) == 0.0f && bien, "DHT11: 0 grados es válido" );
  }

  // ---- MedidorRuido (KY-037): onda cuadrada de Vpp conocido ----
  {
    MedidorRuido r( 0.10f, 60.0f );
    mock::analogico = []( int ) { static int i = 0; return ( i++ % 2 ) ? adc( 1.65f + 0.05f ) : adc( 1.65f - 0.05f ); };
    bool bien = false;
    float db = r.medir( bien );
    comprobar( cerca( r.getUltimoVpp(), 0.10f, 0.002f ), "ruido: mide 0.10 V pico a pico" );
    comprobar( bien && cerca( db, 60.0f, 0.3f ), "ruido: en el Vpp de calibración da los dB de referencia" );
    MedidorRuido sinCalibrar( 0.0f, NAN );
    comprobar( isnan( sinCalibrar.medir( bien ) ) && !bien, "ruido: sin referencia no publica dB" );
    comprobar( cerca( sinCalibrar.getUltimoVpp(), 0.10f, 0.002f ), "ruido: diagnóstico recoge Vpp sin calibración" );
    mock::analogico = []( int ) { static int i = 0; return ( i++ % 2 ) ? adc( 3.3f ) : adc( 1.5f ); };
    comprobar( isnan( r.medir( bien ) ) && !bien && r.haySaturacion(), "ruido: saturación cerca de la alimentación" );
    mock::analogico = []( int ) { return adc( 1.65f ); };
    comprobar( isnan( r.medir( bien ) ) && !bien, "ruido: señal plana se descarta" );
  }

  // ---- Formato de las tres magnitudes con el publicador real ----
  {
    Publicador p;
    p.encenderEmisora();
    historial.clear();
    p.publicar( TIPO_O3, minorO3( 0.042f ), 7, 2000 );
    p.publicar( TIPO_TEMPERATURA, minorTemperatura( 23.4f ), 7, 2000 );
    p.publicar( TIPO_RUIDO, minorRuido( 66.0f ), 7, 2000 );
    comprobar( historial.size() == 3, "publicador: anuncia las tres magnitudes" );
    comprobar( memcmp( historial[0].uuid, "RESPIRA-RSP-4F7K", 16 ) == 0, "UUID = RESPIRA- + código del nodo" );
    comprobar( historial[0].major == ( ( 11 << 8 ) + 7 ) && historial[0].minor == 42, "O3: tipo 11, contador 7 y 42 milésimas de ppm" );
    comprobar( historial[1].major == ( ( 12 << 8 ) + 7 ) && historial[1].minor == 234, "temperatura: tipo 12 y 234 décimas de grado" );
    comprobar( historial[2].major == ( ( 13 << 8 ) + 7 ) && historial[2].minor == 660, "ruido: tipo 13 y 660 décimas de dB" );
    comprobar( historial[0].fabricante == 0x004c, "fabricante Apple (0x004C), obligatorio en iBeacon" );
    comprobar( !ultimoBeacon.anunciando, "al acabar deja de anunciar" );
  }

  // ---- loop() completo, sin conectar entradas analógicas ----
  // Perfil explícito de puesta en marcha, independiente de la calibración del nodo.
  {
    int lecturasADC = 0;
    mock::analogico = [&lecturasADC]( int ) { lecturasADC++; return 0; };
    mock::temperaturaDHT = 23.4f;
    setup();
    MedidorO3 o3( 0.0f, NAN );
    MedidorTemperatura t;
    MedidorRuido r( 0.0f, NAN );
    t.iniciar();
    auto cicloTemperatura = [&]() {
      ejecutarCiclo( o3, t, r, Config::ModoSensor::Desactivado, true, Config::ModoSensor::Desactivado );
    };
    historial.clear();
    cicloTemperatura();
    comprobar( historial.size() == 1, "loop(): solo anuncia DHT11 en puesta en marcha" );
    if ( historial.size() == 1 ) {
      comprobar( historial[0].major == ( ( 12 << 8 ) + 1 ) && historial[0].minor == 234,
                  "loop(): conserva tipo, contador y valor de temperatura" );
    }
    comprobar( lecturasADC == 0, "loop(): no lee sensores analógicos desactivados" );
    mock::temperaturaDHT = NAN;
    historial.clear();
    unsigned long antes = mock::reloj;
    cicloTemperatura();
    comprobar( historial.empty(), "loop(): si falla DHT11 no anuncia ninguna magnitud" );
    comprobar( mock::reloj - antes >= Config::CICLO_MINIMO_MS, "loop(): respeta intervalo sin anuncios" );
    mock::temperaturaDHT = 24.0f;
    historial.clear();
    cicloTemperatura();
    comprobar( historial.size() == 1 && ( historial[0].major & 0xFF ) == 3, "contador avanza tras lectura fallida" );
  }

  // ---- Ciclo con los sensores calibrados, diagnóstico y datos inválidos ----
  {
    using Config::ModoSensor;
    MedidorO3 o3( -42.54f, 0.0f );
    MedidorTemperatura t;
    MedidorRuido r( 0.10f, 60.0f );
    o3.iniciar();
    t.iniciar();
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    mock::temperaturaDHT = 23.4f;
    mock::analogico = []( int pin ) {
      static int i = 0;
      if ( pin == Config::PIN_O3_VGAS ) return adc( 1.48f );
      if ( pin == Config::PIN_O3_VREF ) return adc( 1.50f );
      return ( i++ % 2 ) ? adc( 1.75f ) : adc( 1.55f );
    };
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Diagnostico, true, ModoSensor::Diagnostico );
    comprobar( historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA,
                "diagnóstico: ni el ruido ni el ozono calibrados llegan a BLE" );
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, true, ModoSensor::Publicacion );
    comprobar( historial.size() == 3, "publicación: las tres medidas válidas llegan a BLE" );
    if ( historial.size() == 3 ) {
      comprobar( historial[0].major >> 8 == TIPO_O3 && historial[1].major >> 8 == TIPO_TEMPERATURA
                  && historial[2].major >> 8 == TIPO_RUIDO, "cada magnitud conserva su tipo" );
      comprobar( ( historial[0].major & 0xFF ) == ( historial[2].major & 0xFF ), "las tres magnitudes comparten contador" );
    }
    mock::analogico = []( int ) { return 0; };
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, true, ModoSensor::Publicacion );
    comprobar( historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA,
                "publicación: entradas analógicas inválidas no se anuncian" );
    mock::temperaturaDHT = NAN;
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, true, ModoSensor::Publicacion );
    comprobar( historial.empty(), "publicación: ciclo con las tres magnitudes inválidas no emite" );
  }

  printf( "\n%d de %d tests correctos\n", ok, ok + fallos );
  return fallos ? 1 : 0;
}
