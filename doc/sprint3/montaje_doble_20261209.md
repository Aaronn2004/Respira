# Validación del montaje DHT11 y KY-037

## Validación con acceso local (09/12/2026)

Se cargó por DFU el perfil 4 en la SparkFun. El montaje doble registró **185 ciclos** en tres capturas con los dos sensores y sin mensajes de error del DHT11, saturación ni retrasos de muestreo. Se recompiló el mismo código con Arduino CLI 1.5.1 para el FQBN de la SparkFun y se cargó también ese paquete. La placa quedó operativa con ambos sensores en diagnóstico.

| Comprobación física | Resultado |
|---|---|
| DHT11 en P0.29 | Entre 19,8 y 20,1 °C en bruto. Temperatura estable en las capturas. Quedan por comprobar la respuesta a un cambio térmico controlado, la desconexión de DATA en la placa y el desvío frente a un termómetro. |
| KY-037 en P0.28 | Vpp de 17,3 a 31,1 mV por ciclo, Vpp máximo de ventana de 36,0 mV y RMS ponderado A de 2,18 a 2,60 mV. La señal bajó hasta 51,9 mV, cerca del umbral inferior de 50 mV. El máximo absoluto fue 94,9 mV. |
| Cadencia y estímulos | Las tres primeras capturas indicaron 20 000,0 Hz y cero retrasos. Tras reinstalar desde Arduino CLI se marcaron inválidos dos ciclos al abrir las capturas, a 19 974,6 Hz (38 muestras retrasadas) y 19 997,3 Hz (dos muestras retrasadas). Se reprodujeron dos niveles de tono de 1 kHz por el altavoz local. Las medianas de RMS_A fueron 2,24 mV de fondo, 2,24 mV durante el tono suave y 2,22 mV durante el tono medio. En estas condiciones la respuesta se solapó con el fondo. La respuesta en frecuencia del filtro se comprobó con tonos generados en las pruebas C++; falta el contraste acústico con sonómetro. |
| BLE del montaje doble | BlueZ observó 23 eventos de fabricante de otros dispositivos y cero tramas de `RSP-4F7K` en la escucha de 32 s. Es el comportamiento previsto del perfil de diagnóstico. |

### Recorrido con temperatura física en el entorno de pruebas

Se usó temporalmente el binario DHT11 individual de recuperación para ejercitar la ruta de publicación con la lectura bruta de un sensor físico. Se instaló una APK de la rama con identificador independiente `com.nodia.respira.app01bqa`, API local por ADB reverse y cuenta de demostración en una base SQLite desechable. La aplicación principal del móvil y sus datos quedaron intactos. Se restauró al final el binario del perfil 4.

1. BlueZ recibió cuatro tramas únicas de tipo 12, UUID `RESPIRA-RSP-4F7K`, valor 19,8 °C. En el móvil se verificaron el inicio de sesión, el préstamo vigente, el inicio de recorrido y la recepción del nodo.
2. Android registró 27 rechazos al medir fuera de la cobertura de las zonas originales. Al interrumpir el túnel se observaron ocho lecturas pendientes en la cola. Se usó el GPS real para comprobar la cobertura y se ajustó el perímetro de la zona de ensayo en la base desechable. El túnel se restableció y la cola se vació.
3. Al apagar Bluetooth la app mostró el envío en pausa. Al reactivarlo se recuperó la recepción y aumentó el número de confirmaciones y de filas nuevas en la API.
4. Al terminar el recorrido la cola de Android registró 46 envíos confirmados, cero pendientes y 27 rechazados. El servidor persistió 11 lecturas físicas nuevas de 19,8 °C con `origen=real`, asignadas a la zona de ensayo. Las confirmaciones incluyen duplicados aceptados. El resumen mostró dos minutos válidos en parque y cero puntos provisionales en este ensayo prácticamente estacionario.
5. Se comprobaron `/nodos/RSP-4F7K`, el origen de la temperatura en la serie y el trazado de temperatura física junto con tramos simulados en Chromium. El mapa web identificó la presencia de simulaciones. Android mostró el valor y el resumen del sensor. En «Mis parques» se abrió el historial de temperatura del Clot de la Mota, se comprobó su etiqueta «Datos simulados» y se amplió la gráfica de 1× a 2×. La API guardó y devolvió la preferencia de alerta de la cuenta de QA. Quedan pendientes la emisión de una alerta con lectura física y las teselas de Google Maps, ya que el APK de QA se compiló sin clave.

El recorrido valida la cadena de envío con el DHT11 individual y la separación de procedencias. La calibración de la temperatura y el ruido del montaje doble sigue pendiente por falta de instrumentos de referencia. Los valores del KY-037 se conservan en voltios de diagnóstico.

### Pruebas automáticas con acceso local

- Gradle completó `testDebugUnitTest assembleDebug assembleDebugAndroidTest`. Pasaron las 176 pruebas unitarias, incluidas las que abren sockets locales.
- Android físico: 30 pruebas instrumentadas pasaron y dos del mapa se omitieron por una precondición de sesión. El primer intento detectó tres fallos en `GestosGraficaTest`. Se corrigió el estímulo de prueba, apuntando a la serie dibujada y ampliando el recorrido de la pinza para superar el umbral nativo. El trazado y los gestos de la aplicación conservaron su implementación.
- PHP 8.5.13 pasó 156 pruebas, incluidas API HTTP, recuperación, simulación, estadísticas y puntos. MariaDB 13.1.2 pasó 15/15 casos con InnoDB en una instancia desechable. PHP, MariaDB y dependencias de correo se ejecutaron desde carpetas temporales. Las pruebas SMTP construyeron mensajes sin enviarlos.
- Web: pasaron las pruebas de series y de contraseñas y los ocho casos de la suite local de recuperación con Chromium. El mapa y el historial también se ejercitaron con la API local y quedan sus capturas.

## Sesión inicial con acceso restringido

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

En `output/sprint03-firmware/montaje-doble-20261209/` de ProjBio se guardan `Respira-doble-cli-1.5.1-dfu.zip` y `Respira-doble-cli-1.5.1.uf2`, los paquetes del primer ensayo, los registros de serie y ADB, la evidencia web, las APK y `SHA256SUMS`. `Respira-recuperacion-dht11-pin29-dfu.zip` conserva el paquete individual del 07/12 con la huella original comprobada. Los binarios se mantienen fuera de Git.

## Secuencia para repetir las pruebas tras calibrar

1. Verificar los pines e identificar la SparkFun por USB. Cargar el perfil 4 y capturar serie a 115200. Guardar arranque y al menos diez ciclos consecutivos del DHT11 y el KY-037. Comprobar estabilidad térmica, un cambio suave de temperatura y el rechazo de fallos de lectura. Con termómetro, registrar el ajuste en condiciones estables antes de compilar el binario de publicación.
2. Registrar el fondo, voz y un sonido estable en varios niveles a distancia fija, además de un transitorio. Guardar `Vpp`, `VppMax`, `Vmin`, `Vmax`, `RMS_A`, frecuencia y retrasos. Alinear los estímulos con la hora de la captura. Con sonómetro, comparar varios niveles y espectros y aplicar el criterio de ±5 dB de SEN-03. Hasta entonces, el ruido físico queda en voltios y la aplicación usa el origen que entregue el servidor.
3. Compilar la APK de la rama para el entorno de pruebas e instalarla sobre la existente únicamente si la firma es compatible. Iniciar sesión con la cuenta de demostración autorizada y verificar que el préstamo de `RSP-4F7K` esté vigente. Confirmar el UUID y el tipo 12 al publicar temperatura. Si el KY-037 permanece en diagnóstico, verificar la ausencia del tipo 13 y no esperar anuncios del SPEC.
4. Iniciar un recorrido en una zona incluida en el mapa de Android y web. Comparar valor e instante en la serie USB, BLE, la app, `/nodos/RSP-4F7K`, `/zonas` y `/zonas/{id}/serie`. Comprobar `origen=real` para las muestras nuevas y la etiqueta «Simulado» cuando corresponda para las otras magnitudes.
5. Interrumpir Bluetooth y conectividad por separado. Tras recuperar BLE, confirmar lecturas nuevas. Tras recuperar conectividad, comprobar la conciliación de la cola, los duplicados y los rechazos mediante el entorno aislado. Terminar el recorrido y comparar el resumen, estadísticas, alertas y puntos con los datos del servidor y las reglas vigentes.
6. En el entorno de pruebas, verificar inicio de sesión existente, política de nuevas contraseñas y recuperación, y recorrer las gráficas interactivas de Android y web con históricos y eventos.
