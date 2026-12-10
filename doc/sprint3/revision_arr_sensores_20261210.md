# Validación de arr con los sensores — 10/12/2026

- Base de sensores: `a9ca702`, rama `sprint03/sensores-reales`.
- Cambios revisados: `origin/arr` en `58f9dde`.
- Integración local aislada: `revision/arr-sensores-20261210`. No despliegue, push ni flasheo.

## Compatibilidad
El firmware y las fuentes específicas de Respira Campo no cambian. Se conserva el perfil 5:
DHT11 P0.29, KY-037 AO P0.28, SPEC desactivado, alimentación a 3,3 V y masa común.
El servicio BLE separa el modo campo de la cola de publicación. Campo guarda los tipos
14–16 con GPS y valores experimentales, sin enviar a la API. El nuevo trazado de
ruta de arr se anota en el flujo normal de tipos 11–13, no en el ensayo de campo.
NO₂, SO₂ y CO solo se simulan; no se aceptan desde los nodos.

## Conflictos resueltos y correcciones
- Siete archivos con conflictos al fusionar, incluidos cuatro con marcadores ya presentes en arr.
- Se conserva la gráfica Android validada, sus controles y el contrato temporal estricto;
  los picos del servidor nuevo son medias de tramos, se dibujan en su centro
  y se muestra la franja; compatibilidad con picos instantáneos anteriores.
- Se conserva la recuperación de contraseña y se integra la baja de trabajadores
  y los cambios web de arr.
- Mapa de calor: las medias se calculan por celda, magnitud y origen; el filtro
  de dos nodos o antigüedad se aplica antes de preferir la lectura real publicable.
  Prueba de regresión: valores reales 20 y 21 °C y simulados 40 °C; no permitir
  que un nodo simulado habilite la celda reciente de un único sensor físico.

## Pruebas finales sin hardware
- Android: 191/191 pruebas unitarias; assembleDebug y assembleCampo correctas.
- Firmware: perfiles 5, 4, 0: 74/74, 75/75, 79/79; 19/19 configuraciones.
- Web: 16/16 pruebas de npm test; sintaxis JS de los archivos en conflicto correcta.
- PHP: 167/167 pruebas en SQLite usando PHP portátil y PHPRC heredado por los
  procesos hijos. Todos los PHP del proyecto pasaron la comprobación de sintaxis.
- MariaDB: intento de instancia aislada bloqueado por la sesión (socket UNIX no
  permitido). Pendiente validar migración actualizar_gases.sql y mapa de calor en
  el motor MariaDB. No ejecutar sobre producción antes de verificar migración y copia.

## Pendiente imprescindible para validar físicamente
Con Codex CLI Full Access, exportar primero cualquier ensayo existente del móvil.
Compilar con la clave de firma local y actualizar sin borrar datos. Si falla la
firma, no desinstalar. Mantener el firmware perfil 5 instalado y verificar
ambos tipos de datos con GPS, en batería, con pantalla bloqueada, reconexión BLE
y exportación CSV. Los voltios no son dB ni la temperatura bruta está contrastada.
Validar también el flujo normal contra una API aislada con lecturas de prueba
etiquetadas, no enviar diagnósticos como datos ambientales reales.
