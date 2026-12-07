# Nodo sensor de Respira (Arduino)

Sketch: `arduino/NodoRespira/`. Placa: **SparkFun Pro nRF52840 Mini** (Adafruit nRF52 1.7.0, variante local SparkFun). Un único dispositivo: `RSP-4F7K`, conservando el contrato existente con Android y la API.

## Estado de puesta en marcha (07/12/2026)

El firmware está compilado para la placa y verificado con pruebas de software. El perfil cargado es **prueba individual de temperatura**, con SPEC y ruido desactivados. Las temperaturas físicas del DHT11 se verificaron por USB, BLE, Android y en el historial de la API. Del SPEC se comprobó la adquisición por USB antes y después de los 60 minutos de estabilización. Siguen pendientes su verificación eléctrica y su calibración.

En `Configuracion.h`:

| Magnitud | Estado inicial | Para validarla |
|---|---|---|
| Ozono | `ModoSensor::Desactivado` | Confirmar el circuito, las tensiones, estabilización y calibración |
| Temperatura | `TEMPERATURA_ACTIVA = true` | Conectar DHT11 y comparar con referencia |
| Ruido | `ModoSensor::Desactivado` | Conectar KY-037, usar diagnóstico y calibrar |

Los modos analógicos son `Desactivado` (no lectura ni anuncio), `Diagnostico` (señal USB, no anuncio) y `Publicacion` (solo anuncia valores válidos y calibrados). Una entrada analógica flotante puede parecer válida; un modo en publicación requiere haber comprobado el montaje. No atribuir una señal de diagnóstico, valores de prueba o entradas desconectadas a una medida real.

## Cableado previsto

Desconectar USB y cualquier batería antes de modificar conexiones. Confirmar siempre los rótulos de los módulos, en particular el conector del SPEC y el orden de pines del DHT11.

| Sensor | Pin del sensor | Pin de la SparkFun |
|---|---|---|
| SPEC ULPSM-O3 968-046 | Vgas | A3 (P0.05) |
| | Vref | A4 (P0.28), **mediante un búfer de ganancia unitaria** |
| | V+ / GND | Alimentación medida de 2,7–3,3 V (recomendada 3,0 V) / GND |
| DHT11 | DATA | 29 (P0.29), pull-up de 10 kΩ a 3V3 si no está incorporada |
| | VCC / GND | 3V3 / GND |
| KY-037 | AO | A2 (P0.04), pendiente de habilitar físicamente un conector |
| | + / G | 3V3 / GND |

En la placa física fotografiada el 07/12/2026, el pin 29 es accesible y queda separado de 5 y 28, reservados para el SPEC. El pin 4 no tiene conector soldado; evitar usar el pin 2 para el micrófono, pues su nivel bajo durante el reset puede activar el borrado de la aplicación en el bootloader SparkFun. Las filas externas de la placa son GND.

No alimentar la señal de un GPIO de la SparkFun a 5 V. El rango de escala del ADC (3,6 V) no equivale a una tensión máxima admisible en los GPIO. El fabricante del SPEC indica que Vref es de alta impedancia y debe medirse mediante un seguidor; un resultado estable con Vref conectado directamente al ADC no demuestra que la medición sea exacta. Verificar la alimentación del SPEC, el búfer y su conexión antes de validar concentraciones.

## Herramientas y compilación

Librerías: **DHT sensor library** de Adafruit (1.4.7) y **Adafruit Unified Sensor** (1.1.15). Bluefruit y TinyUSB se incluyen con el núcleo instalado. En Arduino IDE se selecciona *SparkFun Pro nRF52840 Mini*.

FQBN de la variante instalada en el equipo: `adafruit:nrf52:sparkfunnrf52840mini`.

```bash
arduino-cli compile --fqbn adafruit:nrf52:sparkfunnrf52840mini arduino/NodoRespira
```

Si se usa un UF2 generado para esta placa, entrar en bootloader con dos pulsaciones rápidas de RESET y copiar el UF2 a la unidad del bootloader; si ofrece CURRENT.UF2, guardar antes una copia. Es una actualización de la aplicación, no del bootloader. Confirmar que se trata de la SparkFun antes de copiarlo. Si el método falla, usar la subida serie DFU habitual de Arduino IDE.

## Procedimiento de puesta en marcha

### 1. Ozono

- Confirmar que el módulo corresponde a 968-046, fotografiar el código de sensibilidad impreso y comprobar Vgas, Vref (con búfer) y alimentación.
- Configurar el modo `Diagnostico`; abrir el monitor serie a 115200. El programa imprime las tensiones medias de Vgas y Vref, sin inventar un valor de ppm.
- El fabricante recomienda 60 minutos de estabilización tras alimentar el sensor. Mantener alimentación sin interrupciones. Las otras magnitudes pueden seguir funcionando durante ese periodo.
- Para calibrar el cero, usar una referencia de aire sin el analito adecuada (preferiblemente de laboratorio) y medir las tensiones una vez estabilizadas. No asumir que el aire exterior o interior tiene cero ozono.
- `O3_OFFSET_CERO_V` se obtiene de Vgas − Vref en esas condiciones; `O3_SENSIBILIDAD_NA_PPM` es el valor con signo de la etiqueta física, no el ejemplo del fabricante. No recalibrar automáticamente en cada encendido.
- Con los parámetros verificados, volver a probar en modo diagnóstico. Si no se dispone de referencia fiable de cero y sensibilidad, conservar las tensiones como evidencia de adquisición y mantener el ozono sin publicar.
- Cambiar a `Publicacion` solo una vez completado lo anterior. El firmware rechaza valores negativos, no finitos, fuera del rango de la API (0–5 ppm), saturación de ADC, Vref fuera de una banda plausible, o medidas durante estabilización. Las comprobaciones no aseguran por sí solas que el módulo esté conectado correctamente.

Conversión: `M = sensibilidad (nA/ppm) × 499 kV/A × 10⁻⁶` en V/ppm; `C = (Vgas − Vref − offset) / M`. La resolución nominal de la cadena ADC no equivale a exactitud; no presentar milésimas de ppm del protocolo como precisión metrológica. No usar el prototipo como alarma de seguridad ni generar ozono para ensayarlo fuera de un laboratorio supervisado.

### 2. Temperatura

Activar `TEMPERATURA_ACTIVA` con el DHT11 conectado. Esperar valores coherentes en USB y compararlos con un termómetro. El sensor solo anuncia lecturas finitas entre 0 y 50 °C, con separación mínima de 2,5 s entre ciclos de medida. Verificar que desconectar el sensor, con el nodo apagado antes de manipular el cableado, provoca un fallo de lectura al reiniciar y no un valor inventado.

### 3. Ruido

Configurar el modo `Diagnostico`. Comprobar que Vpp cambia con diferentes niveles de sonido y no se satura. La adquisición calcula la media cuadrática de los valores pico a pico de 8 ventanas de 125 ms.

El KY-037 no es un sonómetro. Con una referencia acústica disponible, tomar pares simultáneos de Vpp y dB en varios niveles (con el mismo montaje y ajuste físico). Configurar `RUIDO_VPP_REF` y `RUIDO_DB_REF` con un punto de referencia y comprobar el resto de niveles. La estimación usa `dB = dB_ref + 20·log10(Vpp/Vpp_ref)`. Si no existe referencia válida, no publicar dB. Los valores fuera del rango 30–130 dB, señal plana, calibración ausente o saturación cerca de los raíles se descartan; esta última comprobación no detecta todos los tipos de recorte. Documentar error y límites. Asegurar que las aberturas de la cápsula no cambian la calibración.

## Qué anuncia (iBeacon)

| Campo | Valor |
|---|---|
| UUID (16 bytes) | `RESPIRA-` + código del nodo, p. ej. `RESPIRA-RSP-4F7K` |
| major | `(tipo << 8) + contador` · 11 = O₃, 12 = temperatura, 13 = ruido |
| minor | entero de 16 bits: O₃ en ppm × 1000 · temperatura en °C × 10 con signo · ruido en dB × 10 |
| TX power | −53 dBm a 1 m |

Cada magnitud válida se anuncia 2 s. Si las tres son válidas se comparten contador, con unos 6 s de anuncios más adquisición. La app escucha el UUID del dispositivo prestado. Una magnitud desactivada, de diagnóstico o inválida no genera anuncio.

## Pruebas y evidencias

Pruebas automáticas reproducibles sin placa:

```bash
g++ -std=c++17 -Wall -Wextra -Werror -I arduino/tests/mocks -I arduino/NodoRespira arduino/tests/NodoRespiraTest.cpp -o /tmp/respira-nodo-test
/tmp/respira-nodo-test
```

55 comprobaciones de conversión y adquisición simulada, rechazo de medidas inválidas, estabilización de ozono, calibración ausente, modos de diagnóstico y publicación, intervalo y formato iBeacon. No sustituyen la comprobación con el dispositivo físico.

En los ensayos físicos se registran el perfil del firmware, las conexiones, las lecturas, los fallos y la fecha. La validación de la temperatura en Android y la API se detalla más abajo. El firmware anterior de Sprint 0, inspeccionado por USB el 06/12/2026, imprimía explícitamente `MEDIDA FICTICIA` y enviaba 0,333 ppm.

### Primera adquisición física del SPEC (06/12/2026)

Firmware de diagnóstico, cargado en la SparkFun. Monitor serie USB a 115200; seis ciclos consecutivos (#85–#90), todavía durante la estabilización. Registro: `output/sprint03-firmware/serie-ozono.txt` (en la carpeta de trabajo ProjBio).

| Señal | Mínimo (V) | Máximo (V) | Excursión (mV) |
|---|---:|---:|---:|
| Vgas | 1,50312 | 1,63657 | 133,45 |
| Vref | 1,56356 | 1,57556 | 12,00 |
| Vgas − Vref | −0,06044 | 0,06101 | 121,45 |

La salida serie demuestra que se ejecuta la adquisición ADC. Vgas es muy variable; no permite todavía cuantificar ozono ni ajustar el cero. Verificar cableado y búfer de Vref, comprobar sensibilidad física y repetir el ensayo tras estabilización. Las seis muestras no se enviaron por BLE.

### Seguimiento del SPEC por USB (06/12/2026)

La SparkFun abrió en `/dev/ttyACM0` a 115200 baudios con los permisos del grupo `uucp`. Se registraron las líneas del perfil `O3 … [solo USB]` con hora local del equipo en `output/sprint03-firmware/serie-ozono-20261206-180056.txt` (en ProjBio). La captura se reanudó tras un hueco de 47,5 s durante el calentamiento. El contador avanzó de #34 a #53, en consonancia con el intervalo de 2,5 s por ciclo.

Se registraron 996 ciclos durante el calentamiento. A las 18:43:14 el firmware pasó de `(estabilizando)` a `(sin medida valida)` y siguió entregando las dos tensiones por USB. El tramo posterior terminó a las 18:48:11 con 120 ciclos consecutivos (#161–#24, contador de 8 bits).

| Señal | Excursión en los 120 ciclos previos (mV) | Mínimo posterior (V) | Máximo posterior (V) | Excursión posterior (mV) |
|---|---:|---:|---:|---:|
| Vgas | 148,62 | 1,51319 | 1,65859 | 145,40 |
| Vref | 13,89 | 1,56387 | 1,57767 | 13,80 |
| Vgas − Vref | 136,76 | −0,05292 | 0,08136 | 134,28 |

La oscilación de Vgas − Vref persistió tras cumplirse el tiempo de calentamiento. Para localizar su origen queda comparar las lecturas del ADC con medidas externas de Vgas y de la salida del búfer de Vref, y comprobar la alimentación y el cableado. El SPEC sigue en diagnóstico con el cero y la sensibilidad de la etiqueta pendientes. Las pruebas del DHT11 y del KY-037 estaban pendientes al cerrar este ensayo.

La recompilación local para `adafruit:nrf52:sparkfunnrf52840mini` reprodujo el binario del paquete `Respira-ozono-diagnostico-dfu.zip` (SHA-256 del `.bin`: `1258c051b2d70535cb304624aecebba74a1ea19fa88b19feebcabce79d11c44c`). Las 55 comprobaciones C++ pasaron al recompilar el banco de pruebas con `-Wall -Wextra -Werror`.

Durante el calentamiento, una escucha BLE de 45 s con BlueZ recibió anuncios de otros equipos con datos de fabricante y no detectó el UUID `RESPIRA-RSP-4F7K`. Quedan pendientes las pruebas de publicación en Android y la API.

### Primera adquisición física del DHT11 (07/12/2026)

Conexiones VCC → 3V3, DATA → P0.29 y GND → GND. Firmware individual de temperatura, paquete `Respira-temperatura-pin29-dfu.zip`; los otros dos sensores están desactivados. El registro USB está en `output/sprint03-firmware/serie-dht11-20261207-132045.txt`.

- Captura a 115200 baudios: ciclos #3–#16.
- Tres errores iniciales (#3–#5), descartados sin publicación.
- Once lecturas válidas consecutivas (#6–#16), todas 24,2 °C.
- La recepción BLE se comprobó en el ensayo siguiente. Resta contrastar el DHT11 con un termómetro.

### Recepción BLE física y compatibilidad del parser de Android (07/12/2026)

Escucha activa durante 25 s con BlueZ en el ordenador, con el perfil DHT11/P0.29 ejecutándose. El registro `output/sprint03-firmware/ble-dht11-20261207-132305.txt` contiene tres anuncios únicos cuyo fabricante es 0x004C, UUID ASCII `RESPIRA-RSP-4F7K` y tipo 12.

| Hora local | Contador | Minor | Temperatura |
|---|---:|---:|---:|
| 13:23:05.900 | 58 | 242 | 24,2 °C |
| 13:23:16.874 | 63 | 242 | 24,2 °C |
| 13:23:27.155 | 67 | 346 | 34,6 °C |

La variación observada confirma que no se trata de un valor constante emitido artificialmente. No acredita por sí sola la exactitud de la medida, el origen del cambio térmico ni la recepción de todos los ciclos.

Las tres cargas de fabricante capturadas se reprodujeron contra las clases Java reales `TramaIBeacon` y `Medicion` (añadiendo los bytes 4C 00 del fabricante que BlueZ presenta por separado). Las tres pasaron el parser local con UUID, tipo, contador y temperaturas correctos. Evidencia: `output/sprint03-firmware/replay-android-dht11-20261207.txt`. La prueba con el móvil y la API se documenta más abajo.

### Autorización del nodo para la prueba en Android (07/12/2026)

El diagnóstico por ADB ejecutado desde el ordenador confirmó la APK instalada de Respira (versión 0.1.0, actualizada el 19/11/2026) y la URL operativa de la API. El préstamo de demostración nº 3 del nodo RSP-4F7K a Lucía había caducado el 26/11. Se cerró mediante el procedimiento normal de devolución y se emitió el préstamo nº 6, válido hasta el 17/12/2026 a las 13:34 (hora peninsular). La comprobación de `POST /yo/sensor` confirmó la autorización del nodo. Registro: `output/sprint03-firmware/prestamo-dht11.txt`.

Tras renovar el préstamo se preparó `output/sprint03-firmware/verificar-recepcion-dht11.py`, que consulta el nodo, el origen de la temperatura por zona y el historial durante un recorrido real.

### Temperatura real en Android, API e historial (07/12/2026)

Al llegar a «Mi sensor», la APK mostraba el préstamo vigente y el botón «Empezar recorrido». La cola SQLite estaba vacía y el servicio BLE estaba detenido. La API devolvía 18 °C y una última señal de hacía 31 802 minutos. Renovar el préstamo habilita el nodo, y el escaneo comienza al iniciar el recorrido desde la app.

| Comprobación | Resultado |
|---|---|
| USB de la SparkFun y DHT11 | `/dev/ttyACM0`, 115200 baudios. 15 lecturas válidas entre 26,1 y 26,5 °C en los ciclos #19–#33. |
| Bluetooth del ordenador | BlueZ recibió el iBeacon `RESPIRA-RSP-4F7K`, tipo 12. Antes del recorrido registró 26,8 y 26,5 °C. Durante el recorrido registró 25,7 y 25,3 °C. |
| APK y recepción en el móvil | ADB autorizado, Android 15, APK 0.1.0 del 19/11. Tras pulsar «Empezar recorrido» a las 13:44, el servicio en primer plano inició el escaneo del UUID correcto y la app mostró el sensor al alcance y 25,7 °C. |
| Ubicación y cobertura | Bluetooth y ubicación activados, con permisos de escaneo, conexión y ubicación precisa concedidos. La API asignó las lecturas al Campus UPV de Gandia (`campus`). |
| Cola y respuestas de la API | Al terminar quedaron 59 envíos conciliados como confirmados por Android, con 0 pendientes y 0 rechazados. La confirmación agrupa lecturas nuevas y repetidas. El servidor aplica una ventana de ±10 s para lecturas con el mismo nodo, magnitud y valor. |
| Persistencia e historial | Tras cerrar el recorrido, `/nodos/RSP-4F7K` dio 24,9 °C como última lectura, después de 25,7 y 25,3 °C durante la prueba. `/zonas` dio 25,3 °C en el Campus con `origen=real` y hora `2026-12-07T12:46:30.085Z`, igual a la última confirmación local. `/zonas/campus/serie?magnitud=temp&periodo=24h` devolvió el tramo correspondiente con 25,3 °C y `origen=real`. Las consultas respondieron HTTP 200. |
| Resumen del recorrido | Al pulsar «Terminar recorrido» la app mostró el resumen del servidor con 18 lecturas recibidas, 2 minutos válidos y el Campus UPV de Gandia, de 13:44 a 13:46 (hora peninsular). |

Las temperaturas de 24,2 y 34,6 °C corresponden a la captura BLE anterior al recorrido. Las consultas de verificación fueron de solo lectura y las mediciones del nuevo ensayo salieron del DHT11 por la ruta normal de Android. El mapa de la APK instalada muestra las ocho zonas de `ZonasCosta`, cuyo catálogo excluye `campus`. La serie del Campus se comprobó en la API y su resumen de recorrido en «Mi sensor». Queda pendiente contrastar el DHT11 con un termómetro de referencia.

Registros en `output/sprint03-firmware/` de ProjBio: `serie-dht11-20261207-134246.txt`, `ble-dht11-20261207-134212.txt`, `ble-dht11-20261207-134401.txt`, `ble-dht11-20261207-134510.txt`, `api-dht11-20261207-1344.txt` y `android-api-dht11-20261207.txt`.

### Diagnóstico provisional del KY-037 en P0.28 (07/12/2026)

Montaje de ensayo con alimentación a 3,3 V, masa común y AO en P0.28 (`A4` en la variante SparkFun). P0.28 está reservado para Vref del SPEC en el montaje definitivo. Durante este ensayo solo se conecta AO a ese pin.

Se compiló una copia del sketch con el KY-037 en `Diagnostico`, el ozono desactivado y la temperatura desactivada. La copia mantiene vacíos los parámetros de calibración del ruido. Por USB a 115200 baudios registra `Vmin` y `Vmax` de cada ciclo, `Vpp` como media cuadrática de ocho ventanas de 125 ms y `VppMax` como pico a pico máximo de una ventana. El indicador de saturación se activa si alguna ventana llega a 0,05 V o menos, o a 3,25 V o más. Para detectar un posible recorte interno también se compara cómo cambian los extremos al aumentar el estímulo.

El paquete `Respira-KY037-diagnostico-pin28-dfu.zip` y el parche reproducible `ky037-diagnostico-pin28.patch` están en `output/sprint03-firmware/` de ProjBio. El perfil original `Respira-temperatura-pin29-dfu.zip` se comprobó contra `SHA256SUMS` antes del ensayo. Los 55 tests C++ del nodo pasaron.

Para el ensayo de respuesta se pidieron 8 s de silencio, unos 10 s de voz normal a 20–30 cm, otros 8 s de silencio y tres palmadas moderadas a la misma distancia, separadas unos 3 s. Durante la secuencia se deja fijo el potenciómetro y se evita tocar el micrófono. La hora de inicio permite alinear cada estímulo con las muestras USB. Esta prueba evalúa la respuesta relativa. La calibración acústica requiere niveles de referencia medidos junto al micrófono.

| Captura (hora peninsular) | Ciclos | Vpp por ciclo (V) | Mayor Vpp de una ventana (V) | Extremos de AO (V) |
|---|---:|---:|---:|---:|
| Ambiente, 14:00:12–14:00:29 | 8 | 0,0276–0,0307 | 0,0369 | 0,2523–0,3024 |
| Captura principal, 14:01:39–14:05:07 | 84 | 0,0343–0,3249 | 0,9125 | 0,1714–1,3925 |

El máximo de 0,9125 V pico a pico se registró a las 14:03:42. En reposo aparente, la señal pasó de estar centrada aproximadamente en 0,32 V a estarlo en 0,52 V alrededor de las 14:03:22. Falta confirmar la hora de los estímulos y si cambió el ajuste o el montaje para atribuir los picos y el cambio de nivel a una causa. Hubo 0 marcas de saturación cerca de los raíles en las dos capturas. Con estos extremos queda por comprobar si hay recorte interno con otros estímulos.

La primera captura USB imprimió el marcador `nan` en el campo acústico. La compilación de la captura principal suprimió ese campo en diagnóstico y registró solo voltios y la marca de saturación. BlueZ escuchó durante 25 s en torno al pico y recibió 0 anuncios del UUID `RESPIRA-RSP-4F7K`.

Registros en `output/sprint03-firmware/` de ProjBio: `serie-ky037-silencio-20261207-140010.txt`, `serie-ky037-sonidos-20261207-140137.txt` y `ble-ky037-20261207-140320.txt`.

Al cerrar la captura restauré `Respira-temperatura-pin29-dfu.zip` con la misma huella SHA-256 validada. La placa volvió al puerto de aplicación y ejecutó el perfil DHT11. El sensor devolvió cuatro errores de lectura antes del ensayo y cuatro después de la restauración, tal como muestran `serie-dht11-antes-ky037-20261207-135759.txt` y `serie-dht11-restaurado-20261207-140610.txt`.

#### Repetición con voz y palmadas en un aula ocupada

El usuario confirmó la secuencia completa y señaló que había otras personas y más ruido durante el habla. El primer tramo es el fondo del aula. Los tramos de los estímulos se estimaron a partir del aviso de inicio y la confirmación de fin. La captura USB contiene 30 ciclos, de 14:08:00 a 14:09:12.

| Tramo (hora peninsular) | Ciclos | Vpp por ciclo (mV) | Mayor Vpp de una ventana (mV) |
|---|---:|---:|---:|
| Fondo inicial, 14:08:00–14:08:07 | 4 | 24,0–25,9 | 32,5 |
| Tramo aproximado de voz, 14:08:15–14:08:27 | 6 | 23,5–26,9 | 30,8 |
| Transitorio durante el tramo estimado de palmadas, 14:08:37.858 | 1 | 79,7 | 214,5 |
| Vuelta al fondo, 14:08:40–14:08:45 | 3 | 24,7–25,3 | 29,0 |

El transitorio elevó el Vpp del ciclo a unas 3,2 veces la mediana del fondo inicial (25,3 mV). El tramo de voz se solapó con el fondo. El ADC muestrea durante 1 s de cada ciclo de 2,5 s, por lo que puede perder sonidos breves entre ciclos. El margen inferior fue pequeño: el mínimo de 53,6 mV quedó a 3,6 mV del umbral de saturación de 50 mV. El máximo absoluto de AO fue 268,1 mV y hubo 0 marcas de saturación. Queda por comprobar si se produce recorte interno con otros estímulos y por obtener una referencia acústica para calibrar.

Captura `output/sprint03-firmware/serie-ky037-sonidos-20261207-140758.txt` en ProjBio. El perfil de ensayo registró solo voltios por USB. Tras la captura se volvió a cargar el paquete original del DHT11 con su huella verificada. El puerto USB confirmó que el perfil arrancó y siguió devolviendo errores de lectura en los cinco ciclos del registro `serie-dht11-restaurado-20261207-140951.txt`.

## Referencias del hardware

- SparkFun Pro nRF52840 Mini: https://learn.sparkfun.com/tutorials/sparkfun-pro-nrf52840-mini-hookup-guide/all
- SPEC Sensors ULPSM-O3 968-046 (ficha del fabricante, pp. 1–3 y 7): https://www.interlinkelectronics.com/downloads/subsidiary-docs/spec-sensors/ULPSM-O3-968-046_8-25-17.pdf
- DHT11 (Adafruit): https://learn.adafruit.com/dht/connecting-to-a-dhtxx-sensor
