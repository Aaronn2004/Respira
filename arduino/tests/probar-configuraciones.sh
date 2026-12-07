#!/usr/bin/env bash
# Comprueba que se admiten perfiles y pines alternativos sin recompilar el firmware entero.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cat > "$tmp/config.cpp" <<'CPP'
#include "Configuracion.h"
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
valido -DRESPIRA_PIN_O3_VGAS=30 -DRESPIRA_PIN_O3_VREF=31 -DRESPIRA_PIN_DHT11=17 -DRESPIRA_PIN_RUIDO_AO=3
invalido -DRESPIRA_PERFIL=9
invalido -DRESPIRA_PIN_O3_VREF=5
invalido -DRESPIRA_PIN_RUIDO_AO=28
invalido -DRESPIRA_PIN_DHT11=4
invalido -DRESPIRA_PIN_DHT11=2
invalido -DRESPIRA_PIN_DHT11=7
invalido -DRESPIRA_PIN_RUIDO_AO=15
invalido -DRESPIRA_PIN_O3_VGAS=2
printf '%s configuraciones comprobadas\n' "$ok"
