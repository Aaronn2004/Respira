# Validación del montaje DHT11 y KY-037

## Resultados del 9 de diciembre de 2026

El perfil 4 de `RSP-4F7K` adquiere DHT11 en P0.29 y KY-037 en P0.28 con el mismo contador de ciclo. El SPEC queda desconectado. Se conserva el formato iBeacon y la publicación de las magnitudes queda condicionada a la calibración y a la validez de cada lectura. El paquete de esta revisión es de diagnóstico.

| Comprobación | Resultado |
|---|---|
| Ramas de GitHub | Verificadas las 12 referencias remotas. El transporte Git no resolvía GitHub. Se recuperó a través de su API el único objeto nuevo y se comprobó su SHA completo antes de actualizar las referencias locales. `arr` (20edc44), recuperación (d3e22ca) y gráficas (acc4420, 0145f14) ya estaban integrados. Se hizo merge del commit original de contraseñas `40745db`. |
| Firmware C++ | 75/75 para el montaje doble y 79/79 para el integrado de tres sensores, ambos con `-O2` y `-Ofast`. Pasaron 16 comprobaciones de perfiles y pines. Las señales, la hora y el ADC de estas pruebas son simulados. |
| Compilación SparkFun | Los cinco perfiles se compilaron y enlazaron para Cortex-M4 con GNU Arm 9-2019q4, nRF52 1.7.0, s140 6.1.1, DHT 1.4.7 y Unified Sensor 1.1.15. Sin `arduino-cli` disponible, se reutilizaron la receta y los objetos de núcleo, variante y Bluefruit de una compilación Arduino de la misma placa. Se recompilaron el sketch y las bibliotecas DHT. El perfil 4 generó ELF, BIN, UF2 y ZIP DFU. |
| Android | 168 pruebas sin sockets pasaron por JUnit directo, recompilando las fuentes de los tests y `FormularioRegistro` contra las clases y recursos compilados el 07/12. Las suites con servidor local quedaron bloqueadas por permisos de sockets. Gradle no pudo iniciar su servicio de bloqueo, por lo que faltan APK nueva y pruebas instrumentadas. |
| Web | 8 pruebas de series y la suite de validación de contraseñas pasaron con `npm test`. La prueba aislada de recuperación no pudo abrir el puerto local. El host de automatización del navegador estaba indisponible. |
| PHP, API y base de datos | Se revisó la integración de lecturas, ubicación, deduplicación, préstamos y origen en el código. Los ejecutables PHP y MariaDB no estaban disponibles y el entorno bloqueaba los sockets, por lo que quedan por ejecutar las pruebas de API y persistencia aisladas. |
| Hardware | El kernel identificó la SparkFun (`1b4f:5284`), el móvil (`18d1:4ee7`) y el adaptador Bluetooth (`13d3:3530`). El proceso carecía de acceso al puerto serie y a BlueZ y ADB no podía abrir su socket. Quedan pendientes carga, captura USB, BLE y recorrido físico con la APK actualizada. |

El [ensayo individual del 07/12](../arduino.md#temperatura-real-en-android-api-e-historial-07122026) sí registró DHT11 en USB, BLE, Android y API. El ensayo individual del KY-037 mostró respuesta en voltios a un transitorio durante el tramo estimado de palmadas. La adquisición doble, la cadencia efectiva y la calibración de este montaje aún requieren mediciones físicas.

## Archivos de trabajo

En `output/sprint03-firmware/montaje-doble-20261209/` de ProjBio se guardan `Respira-doble-diagnostico-dfu.zip`, `Respira-doble-diagnostico.uf2`, los binarios BIN y ELF, `SHA256SUMS` y los registros del 09/12. `Respira-recuperacion-dht11-pin29-dfu.zip` conserva el paquete individual del 07/12 con la huella original comprobada. Esos binarios se mantienen fuera del repositorio.

## Prueba pendiente en el montaje real

1. Verificar los pines e identificar la SparkFun por USB. Cargar el perfil 4 y capturar serie a 115200. Guardar arranque y al menos diez ciclos consecutivos del DHT11 y el KY-037. Comprobar estabilidad térmica, un cambio suave de temperatura y el rechazo de fallos de lectura. Con termómetro, registrar el ajuste en condiciones estables antes de compilar el binario de publicación.
2. Registrar el fondo, voz y un sonido estable en varios niveles a distancia fija, además de un transitorio. Guardar `Vpp`, `VppMax`, `Vmin`, `Vmax`, `RMS_A`, frecuencia y retrasos. Alinear los estímulos con la hora de la captura. Con sonómetro, comparar varios niveles y espectros y aplicar el criterio de ±5 dB de SEN-03. Hasta entonces, el ruido físico queda en voltios y la aplicación usa el origen que entregue el servidor.
3. Compilar la APK de la rama para el entorno de pruebas e instalarla sobre la existente únicamente si la firma es compatible. Iniciar sesión con la cuenta de demostración autorizada y verificar que el préstamo de `RSP-4F7K` esté vigente. Confirmar el UUID y el tipo 12 al publicar temperatura. Si el KY-037 permanece en diagnóstico, verificar la ausencia del tipo 13 y no esperar anuncios del SPEC.
4. Iniciar un recorrido en una zona incluida en el mapa de Android y web. Comparar valor e instante en la serie USB, BLE, la app, `/nodos/RSP-4F7K`, `/zonas` y `/zonas/{id}/serie`. Comprobar `origen=real` para las muestras nuevas y la etiqueta «Simulado» cuando corresponda para las otras magnitudes.
5. Interrumpir Bluetooth y conectividad por separado. Tras recuperar BLE, confirmar lecturas nuevas. Tras recuperar conectividad, comprobar la conciliación de la cola, los duplicados y los rechazos mediante el entorno aislado. Terminar el recorrido y comparar el resumen, estadísticas, alertas y puntos con los datos del servidor y las reglas vigentes.
6. En el entorno de pruebas, verificar inicio de sesión existente, política de nuevas contraseñas y recuperación, y recorrer las gráficas interactivas de Android y web con históricos y eventos.
