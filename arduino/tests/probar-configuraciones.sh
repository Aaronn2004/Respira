#!/usr/bin/env bash
# Comprueba que se admiten perfiles y pines alternativos sin recompilar el firmware entero.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cat > "$tmp/config.cpp" <<'CPP'
#include "Configuracion.h"
#ifdef COMPROBAR_MONTAJE_CAMPO
static_assert(Config::PERFIL == Config::Perfil::Campo, "ensayo de campo");
static_assert(Config::MODO_TEMPERATURA == Config::ModoSensor::Campo &&
              Config::MODO_RUIDO == Config::ModoSensor::Campo, "canales de ensayo");
static_assert(Config::MODO_O3 == Config::ModoSensor::Desactivado, "SPEC desconectado");
static_assert(Config::PIN_DHT11 == 29 && Config::PIN_RUIDO_AO == 28, "pines del ensayo");
#endif
#ifdef COMPROBAR_MONTAJE_SPRINT03
static_assert(Config::PERFIL == Config::Perfil::TemperaturaRuido, "montaje Sprint 03");
static_assert(Config::MODO_O3 == Config::ModoSensor::Desactivado, "SPEC desconectado");
static_assert(Config::MODO_RUIDO == Config::ModoSensor::Diagnostico, "KY-037 en diagnóstico");
static_assert(Config::PIN_RUIDO_AO == 28 && Config::PIN_DHT11 == 29, "pines del montaje Sprint 03");
#ifdef RESPIRA_TEMP_OFFSET_C
static_assert(Config::MODO_TEMPERATURA == Config::ModoSensor::Publicacion, "DHT11 con ajuste verificado");
#else
static_assert(Config::MODO_TEMPERATURA == Config::ModoSensor::Diagnostico, "DHT11 en diagnóstico");
#endif
#endif
int main() { return 0; }
CPP
ok=0
compilar() {
    "${CXX:-g++}" -std=c++17 -Wall -Wextra -Werror -I NodoRespira -I tests/mocks "$tmp/config.cpp" -o "$tmp/config" "$@"
}
valido() {
    compilar "$@"
    printf 'ok - configuración válida: %s\n' "$*"
    ((ok+=1))
}
invalido() {
    if compilar "$@" >"$tmp/error.txt" 2>&1; then
        printf 'FALLO - se aceptó una configuración insegura: %s\n' "$*"
        exit 1
    fi
    grep -q 'static assertion failed' "$tmp/error.txt"
    printf 'ok - rechazo en compilación: %s\n' "$*"
    ((ok+=1))
}
valido -DRESPIRA_PERFIL=0
valido -DRESPIRA_PERFIL=1
valido -DRESPIRA_PERFIL=2
valido -DRESPIRA_PERFIL=3
valido -DCOMPROBAR_MONTAJE_SPRINT03
valido -DCOMPROBAR_MONTAJE_SPRINT03 -DRESPIRA_PERFIL=4 -DRESPIRA_TEMP_OFFSET_C=0.5f
valido -DRESPIRA_PERFIL=5 -DCOMPROBAR_MONTAJE_CAMPO
valido -DRESPIRA_PIN_O3_VGAS=30 -DRESPIRA_PIN_O3_VREF=31 -DRESPIRA_PIN_DHT11=17 -DRESPIRA_PIN_RUIDO_AO=3
invalido -DRESPIRA_PERFIL=9
invalido -DRESPIRA_PERFIL=5 -DRESPIRA_TEMP_OFFSET_C=0.0f
invalido -DRESPIRA_PERFIL=5 -DRESPIRA_PIN_DHT11=28
invalido -DRESPIRA_PERFIL=0 -DRESPIRA_PIN_O3_VREF=5
invalido -DRESPIRA_PERFIL=0 -DRESPIRA_PIN_RUIDO_AO=28
invalido -DRESPIRA_PERFIL=0 -DRESPIRA_PIN_DHT11=4
invalido -DRESPIRA_PIN_DHT11=28
invalido -DRESPIRA_PIN_DHT11=2
invalido -DRESPIRA_PIN_DHT11=7
invalido -DRESPIRA_PIN_RUIDO_AO=15
invalido -DRESPIRA_PERFIL=2 -DRESPIRA_PIN_O3_VGAS=2
printf '%s configuraciones comprobadas\n' "$ok"
