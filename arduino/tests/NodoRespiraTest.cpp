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

// Los observadores de estas pruebas también deben poder comprobar NaN con -Ofast.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC optimize ("no-fast-math")
#endif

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

// Prueba con señal sintética, nunca se usa en el firmware real.
constexpr float PI_TEST = 3.14159265358979323846f;
float seno( float frecuencia, unsigned int i ) {
  return sinf(2.0f * PI_TEST * frecuencia * (i % Config::RUIDO_MUESTREO_HZ) / Config::RUIDO_MUESTREO_HZ);
}
std::function<int(int)> senoADC(float frecuencia, float amplitud, float centro = 1.65f) {
  return [=, i = 0u](int) mutable { return adc(centro + amplitud * seno(frecuencia, i++)); };
}
float rmsFiltro(float frecuencia) {
  FiltroPonderacionA f;
  float energia = 0;
  for (unsigned int i=0; i<2*Config::RUIDO_MUESTREO_HZ; ++i) {
    float x = f.filtrar(seno(frecuencia, i));
    if (i >= Config::RUIDO_MUESTREO_HZ) energia += x*x;
  }
  return sqrtf(energia/Config::RUIDO_MUESTREO_HZ);
}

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
  comprobar( cerca( decibelios( 0.20f, 0.10f, 60.0f ), 66.02f, 0.05f ), "dB: el doble de RMS son +6 dB" );
  comprobar( __builtin_isnan( decibelios( 0.0f, 0.10f, 60.0f ) ), "dB: sin señal se descarta" );
  comprobar( __builtin_isnan( decibelios( 0.10f, 0.0f, 60.0f ) ), "dB: referencia sin calibrar se descarta" );
  comprobar( __builtin_isnan( decibelios( 0.10f, 0.10f, NAN ) ), "dB: referencia NaN se descarta" );
  comprobar( __builtin_isnan( decibelios( 0.001f, 0.10f, 60.0f ) ), "dB: fuera de rango no se fuerza al mínimo" );
  comprobar( cerca( voltiosPorPpm( -42.54f, 499.0f ), -0.02122746f, 1e-7f ), "sensibilidad del SPEC en V/ppm" );
  comprobar( ppmO3( 1.0f, 1.0f, 0.0f, -0.0212f ) == 0.0f, "O3: sin diferencia, 0 ppm" );
  comprobar( __builtin_isnan( ppmO3( 1.0f, 1.0f, 0.0f, 0.0f ) ), "O3: sensibilidad sin configurar" );
  comprobar( __builtin_isnan( ppmO3( 1.0f, 1.0f, NAN, -0.0212f ) ), "O3: cero sin configurar" );
  comprobar( ppmO3( 1.1f, 1.0f, 0.0f, -0.0212f ) < 0.0f, "O3: la polaridad incorrecta no se oculta" );

  // ---- MedidorO3 con el ADC simulado ----
  {
    // Solo parámetros de prueba, no son los de la placa física.
    MedidorO3 o3( -42.54f, -0.010f, 0.05f );
    o3.iniciar();
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 1.490f - 0.02123f ) : adc( 1.500f ); };
    bool bien = false;
    comprobar( __builtin_isnan( o3.medir( bien ) ) && !bien, "O3: no publica durante estabilización" );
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
    comprobar( __builtin_isnan( sinCalibrar.medir( bien ) ) && !bien, "O3: sin parámetros no publica tras estabilización" );
    mock::analogico = []( int ) { return 0; };
    comprobar( __builtin_isnan( o3.medir( bien ) ) && !bien, "O3: entrada a cero no es una medida válida" );
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 1.7f ) : adc( 1.5f ); };
    comprobar( __builtin_isnan( o3.medir( bien ) ) && !bien, "O3: concentración negativa no se publica como cero" );
    mock::analogico = []( int pin ) { return pin == Config::PIN_O3_VGAS ? adc( 0.5f ) : adc( 1.5f ); };
    comprobar( __builtin_isnan( o3.medir( bien ) ) && !bien, "O3: valor fuera del rango de API se descarta" );
    mock::analogico = [i=0](int pin) mutable {
      return pin == Config::PIN_O3_VGAS ? adc((i++ % 2) ? 1.42f : 1.48f) : adc(1.50f);
    };
    comprobar( __builtin_isnan(o3.medir(bien)) && !bien && o3.getUltimaExcursion() > 0.05f,
               "O3: una diferencia inestable excede el margen verificado" );
    MedidorO3 sinMargen(-42.54f, 0.0f);
    sinMargen.iniciar();
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    mock::analogico = [](int pin) { return adc(pin == Config::PIN_O3_VGAS ? 1.49f : 1.5f); };
    comprobar( __builtin_isnan(sinMargen.medir(bien)) && !bien, "O3: requiere verificar el margen de estabilidad" );
  }

  // ---- MedidorTemperatura (DHT11) ----
  {
    MedidorTemperatura t(0.0f);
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

  // Ajuste de referencia y conservación del valor bruto.
  {
    bool bien = false;
    MedidorTemperatura corregida(1.2f), sinCalibrar, fuera(2.0f);
    mock::temperaturaDHT = 20.0f;
    comprobar(cerca(corregida.medir(bien), 21.2f, 0.01f) && bien, "DHT11: aplica offset verificado");
    comprobar(corregida.getUltimaBruta() == 20.0f, "DHT11: conserva el valor bruto");
    comprobar(__builtin_isnan(sinCalibrar.medir(bien)) && !bien && sinCalibrar.esBrutaValida(),
              "DHT11: sin calibrar solo muestra bruto");
    mock::temperaturaDHT = 49.0f;
    comprobar(__builtin_isnan(fuera.medir(bien)) && !bien, "DHT11: descarta corrección fuera de rango API");
    mock::temperaturaDHT = -1.0f;
    comprobar(__builtin_isnan(corregida.medir(bien)) && !bien, "DHT11: offset no rescata lectura bruta inválida");
  }

  // ---- Ponderación A: señal sintética (solo pruebas) ----
  {
    float ref = rmsFiltro(1000.0f);
    comprobar(cerca(ref, 0.707107f, 0.001f), "A: normalizado a 1 kHz");
    comprobar(cerca(20.0f*log10f(rmsFiltro(100.0f)/ref), -19.17f, 0.2f), "A: atenúa 100 Hz unos 19 dB");
    comprobar(cerca(20.0f*log10f(rmsFiltro(500.0f)/ref), -3.26f, 0.2f), "A: respuesta a 500 Hz");
    comprobar(cerca(20.0f*log10f(rmsFiltro(2000.0f)/ref), 1.20f, 0.2f), "A: respuesta a 2 kHz");
    FiltroPonderacionA dc;
    float v = 0;
    for (int i=0; i<10000; ++i) v = dc.filtrar(1.65f);
    comprobar(fabsf(v) < 1e-4f, "A: elimina continua");
  }

  // ---- MedidorRuido (KY-037): tono calibrado, diagnóstico y tiempos ----
  {
    MedidorRuido r(0.0353553f, 60.0f, 0.001f, 0.5f);
    mock::analogico = senoADC(1000.0f, 0.05f);
    bool bien = false;
    float db = r.medir(bien);
    comprobar(cerca(r.getUltimoVpp(), 0.10f, 0.002f), "ruido: conserva Vpp");
    comprobar(cerca(r.getUltimoVppMax(), 0.10f, 0.002f), "ruido: informa Vpp máximo por ventana");
    comprobar(cerca(r.getUltimoVmin(), 1.60f, 0.002f) && cerca(r.getUltimoVmax(),1.70f,0.002f),
              "ruido: informa extremos ADC");
    comprobar(bien && r.muestreoValido() && cerca(db,60.0f,0.3f), "ruido: RMS A en el punto de calibración");
    comprobar(cerca(r.getFrecuenciaMuestreoHz(), 20000.0f, 1.0f), "ruido: informa la cadencia efectiva de la captura");
    mock::analogico = senoADC(1000.0f,0.10f);
    comprobar(cerca(r.medir(bien),66.02f,0.3f) && bien, "ruido: doble RMS A aumenta 6 dB");
    MedidorRuido sinCalibrar;
    mock::analogico = senoADC(1000.0f,0.05f);
    comprobar(__builtin_isnan(sinCalibrar.medir(bien)) && !bien, "ruido: sin referencias no publica dB(A)");
    comprobar(cerca(sinCalibrar.getUltimoVpp(),0.10f,0.002f), "ruido: diagnóstico conserva Vpp");
    MedidorRuido rango(0.0353553f,60.0f,0.03f,0.05f);
    mock::analogico = senoADC(1000.0f,0.10f);
    comprobar(__builtin_isnan(rango.medir(bien)) && !bien, "ruido: no extrapola por encima del intervalo validado");
    mock::analogico = senoADC(1000.0f,0.8f,0.8f);
    comprobar(__builtin_isnan(r.medir(bien)) && !bien && r.haySaturacion(), "ruido: saturación inferior");
    mock::analogico = senoADC(1000.0f,0.2f,3.2f);
    comprobar(__builtin_isnan(r.medir(bien)) && !bien && r.haySaturacion(), "ruido: saturación superior");
    mock::analogico = []( int ) { return adc(1.65f); };
    comprobar(__builtin_isnan(r.medir(bien)) && !bien, "ruido: señal plana se descarta");
    mock::analogico = senoADC(1000.0f,0.05f);
    mock::tiempoLecturaADC = 80;
    comprobar(__builtin_isnan(r.medir(bien)) && !bien && !r.muestreoValido() && r.getMuestrasRetrasadas() > 0,
              "ruido: si el hardware no alcanza la cadencia se bloquean dB(A)");
    comprobar(r.getFrecuenciaMuestreoHz() < Config::RUIDO_MUESTREO_HZ, "ruido: la cadencia refleja el ADC lento");
    mock::tiempoLecturaADC = 0;
    mock::relojMicro = UINT32_MAX-1000;
    mock::analogico = senoADC(1000.0f,0.05f);
    comprobar(cerca(r.medir(bien),60.0f,0.3f) && bien, "ruido: tolera desbordamiento de micros()");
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
    MedidorTemperatura t(0.0f);
    MedidorRuido r;
    t.iniciar();
    auto cicloTemperatura = [&]() {
      ejecutarCiclo( o3, t, r, Config::ModoSensor::Desactivado, Config::ModoSensor::Publicacion, Config::ModoSensor::Desactivado );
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

  // ---- Ciclo del perfil integrado, con tres entradas ADC distintas ----
  if (Config::PERFIL == Config::Perfil::Integrado) {
    using Config::ModoSensor;
    MedidorO3 o3( -42.54f, 0.0f, 0.05f );
    MedidorTemperatura t(0.0f);
    MedidorRuido r(0.07f,60.0f,0.001f,0.5f);
    o3.iniciar();
    t.iniciar();
    mock::reloj += Config::O3_ESTABILIZACION_MS;
    mock::temperaturaDHT = 23.4f;
    mock::analogico = []( int pin ) {
      static int i = 0;
      if ( pin == Config::PIN_O3_VGAS ) return adc( 1.48f );
      if ( pin == Config::PIN_O3_VREF ) return adc( 1.50f );
      return adc(1.65f + 0.10f * seno(1000.0f, i++));
    };
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Diagnostico, ModoSensor::Publicacion, ModoSensor::Diagnostico );
    comprobar( historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA,
                "diagnóstico: ni el ruido ni el ozono calibrados llegan a BLE" );
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, ModoSensor::Publicacion, ModoSensor::Publicacion );
    comprobar( historial.size() == 3, "publicación: las tres medidas válidas llegan a BLE" );
    if ( historial.size() == 3 ) {
      comprobar( historial[0].major >> 8 == TIPO_O3 && historial[1].major >> 8 == TIPO_TEMPERATURA
                  && historial[2].major >> 8 == TIPO_RUIDO, "cada magnitud conserva su tipo" );
      comprobar( ( historial[0].major & 0xFF ) == ( historial[2].major & 0xFF ), "las tres magnitudes comparten contador" );
    }
    historial.clear();
    ejecutarCiclo(o3, t, r, ModoSensor::Diagnostico, ModoSensor::Diagnostico, ModoSensor::Diagnostico);
    comprobar(historial.empty(), "diagnóstico: no anuncia ninguna magnitud aunque sea válida");
    MedidorTemperatura sinAjuste;
    historial.clear();
    ejecutarCiclo(o3, sinAjuste, r, ModoSensor::Desactivado, ModoSensor::Publicacion, ModoSensor::Desactivado);
    comprobar(historial.empty(), "publicación: temperatura sin calibración bloqueada");
    mock::analogico = []( int ) { return 0; };
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, ModoSensor::Publicacion, ModoSensor::Publicacion );
    comprobar( historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA,
                "publicación: entradas analógicas inválidas no se anuncian" );
    mock::temperaturaDHT = NAN;
    historial.clear();
    ejecutarCiclo( o3, t, r, ModoSensor::Publicacion, ModoSensor::Publicacion, ModoSensor::Publicacion );
    comprobar( historial.empty(), "publicación: ciclo con las tres magnitudes inválidas no emite" );
  }

  // Comprobación de los modos de diagnóstico del montaje real.
  historial.clear();
  mock::temperaturaDHT = 23.0f;
  int lecturasADC = 0;
  bool pinesRuido = true;
  mock::analogico = [&](int pin) {
    pinesRuido = pinesRuido && pin == Config::PIN_RUIDO_AO;
    return adc(1.65f + 0.05f * seno(1000.0f, lecturasADC++));
  };
  loop();
  if (Config::PERFIL == Config::Perfil::Campo) {
    comprobar(historial.size() == 2 &&
              historial[0].major >> 8 == TIPO_TEMPERATURA_CAMPO && historial[0].minor == 230 &&
              historial[1].major >> 8 == TIPO_RMS_A_CAMPO && historial[1].minor >= 350 && historial[1].minor <= 357,
              "campo: envía temperatura bruta y RMS en voltios, con códigos distintos de la API");
    historial.clear();
    suscriptorCampo = true;
    mock::tiempoLecturaADC = 80;
    loop();
    comprobar(historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA_CAMPO &&
              notificacionesCampo.size() == 2 && notificacionesCampo[0][0] == TIPO_TEMPERATURA_CAMPO &&
              notificacionesCampo[1][0] == TIPO_VPP_CAMPO && notificacionesCampo[0][1] == notificacionesCampo[1][1] &&
              ((notificacionesCampo[1][2] << 8) | notificacionesCampo[1][3]) >= 990 &&
              ((notificacionesCampo[1][2] << 8) | notificacionesCampo[1][3]) <= 1010,
              "campo: la cadencia inválida excluye RMS y conserva solo la amplitud observada por GATT");
    mock::tiempoLecturaADC = 0;
    suscriptorCampo = false;
    historial.clear();
    mock::analogico = [](int) { return 0; };
    loop();
    comprobar(historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA_CAMPO,
              "campo: el RMS saturado se descarta sin perder temperatura");
    historial.clear();
    mock::temperaturaDHT = NAN;
    loop();
    comprobar(historial.empty(), "campo: un fallo DHT11 y un ADC inválido no emiten valores");
  } else {
    comprobar(historial.empty(), "configuración de diagnóstico: los sensores no calibrados no publican");
  }
  if (Config::PERFIL == Config::Perfil::TemperaturaRuido) {
    constexpr int muestras = Config::RUIDO_MUESTRAS_VENTANA * (Config::RUIDO_VENTANAS + 1);
    comprobar(pinesRuido && lecturasADC == muestras, "montaje Sprint 03: solo se lee el ADC del KY-037");
    comprobar(Globales::laTemperatura.esBrutaValida() && Globales::laTemperatura.getUltimaBruta() == 23.0f &&
              cerca(Globales::elRuido.getUltimoVpp(), 0.10f, 0.002f),
              "montaje Sprint 03: el mismo ciclo adquiere DHT11 y KY-037");

    MedidorTemperatura conAjusteDePrueba(0.5f);
    MedidorRuido sinCalibrar;
    conAjusteDePrueba.iniciar();
    ejecutarCiclo(Globales::elOzono, conAjusteDePrueba, sinCalibrar, Config::MODO_O3,
                  Config::ModoSensor::Publicacion, Config::MODO_RUIDO);
    comprobar(historial.size() == 1 && historial[0].major >> 8 == TIPO_TEMPERATURA && historial[0].minor == 235,
              "montaje Sprint 03: publica la temperatura calibrada mientras adquiere ruido");
    mock::temperaturaDHT = NAN;
    historial.clear();
    lecturasADC = 0;
    ejecutarCiclo(Globales::elOzono, conAjusteDePrueba, sinCalibrar, Config::MODO_O3,
                  Config::ModoSensor::Publicacion, Config::MODO_RUIDO);
    comprobar(historial.empty() && lecturasADC == muestras,
              "montaje Sprint 03: un fallo DHT11 se descarta y el KY-037 sigue adquiriendo");
  }
  printf( "\n%d de %d tests correctos\n", ok, ok + fallos );
  return fallos ? 1 : 0;
}
