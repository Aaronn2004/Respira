// -*- mode: c++ -*-
// ==============================================================
// Fichero: FiltroPonderacionA.h
// Descripción: Aproximación digital de ponderación A a 20 kHz.
// Modelo de cuatro ceros en DC y seis polos (ANSI S1.42, tabla 1),
// transformada bilineal y ganancia normalizada a 1 kHz. No acredita
// cumplimiento de IEC 61672: el micrófono, ADC y ancho de banda
// requieren comprobarse contra un sonómetro real.
// ==============================================================

#ifndef FILTRO_PONDERACION_A_H_INCLUIDO
#define FILTRO_PONDERACION_A_H_INCLUIDO

class FiltroPonderacionA {
private:
  // y[n] = b*(x[n] +/- x[n-1]) + p*y[n-1].
  // Separar secciones de primer orden evita un polinomio de orden 6 mal condicionado.
  struct Seccion {
    float b, p, signo;
    float xAnterior = 0.0f, yAnterior = 0.0f;
    Seccion( float ganancia, float polo, float s ) : b(ganancia), p(polo), signo(s) {}
    float filtrar( float x ) {
      float y = b * ( x + signo * xAnterior ) + p * yAnterior;
      xAnterior = x;
      yAnterior = y;
      return y;
    }
  };

  Seccion etapas[6] = {
    {0.996774753f,  0.993549506f, -1.0f}, // 20,599 Hz, doble
    {0.996774753f,  0.993549506f, -1.0f},
    {0.983371156f,  0.966742311f, -1.0f}, // 107,653 Hz
    {0.896135135f,  0.792270269f, -1.0f}, // 737,862 Hz
    {0.657001321f, -0.314002643f,  1.0f}, // 12194,217 Hz, doble
    {0.657001321f, -0.314002643f,  1.0f}
  };

public:
  // # effects: actualiza los estados de todas las secciones.
  // x: R --> filtrar() --> R
  float filtrar( float x ) {
    for ( Seccion & etapa : etapas ) x = etapa.filtrar(x);
    return 1.255242497f * x; // ganancia unitaria a 1 kHz
  }
};

#endif
