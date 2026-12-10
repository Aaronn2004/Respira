# Ensayo de campo autónomo de RSP-4F7K

## Preparación

El perfil 5 de la SparkFun lee el DHT11 en P0.29 y el KY-037 en P0.28. El SPEC queda desconectado y desactivado. Arranca automáticamente al recibir alimentación. La salida serie se escribe si hay un terminal conectado.

La APK **Respira Campo** se instala como `com.nodia.respira.campo`, junto a la aplicación original. El ensayo local funciona sin sesión, portátil o conexión. **Cuenta y préstamo** abre el flujo normal de inicio de sesión y consulta del préstamo con la API HTTPS configurada. La cuenta y el préstamo del servicio son independientes del ensayo. El recorrido oficial conserva sus permisos, validación y cola.

Se consultaron dos direcciones el 10/12. `https://ablabla.upv.edu.es/respira/api/index.php/estado` respondió HTTP 200. La ruta de QA propuesta en `bxiang.upv.edu.es/respira-sprint3/api/index.php/estado` devolvió HTTP 404. El ensayo carece de destino remoto para estos datos experimentales. El CSV queda local hasta que el usuario decida dónde guardarlo.

## Señal y datos guardados

| Tipo y transporte | Qué indica el valor | Destino |
|---|---|---|
| 14 · iBeacon y GATT | Temperatura DHT11 bruta, décimas de °C, entre 0 y 50 °C | SQLite local de Respira Campo |
| 15 · iBeacon y GATT | RMS ponderado A del KY-037, 0,1 mV por unidad. Se excluyen capturas de cadencia inválida y saturadas | SQLite local de Respira Campo |
| 16 · GATT | Diferencia entre el máximo y el mínimo de voltaje observados, 0,1 mV por unidad. Diagnóstico de una captura sin saturación cuya cadencia impide usar el RMS A | SQLite local de Respira Campo |

El prefijo sigue siendo `RESPIRA-RSP-4F7K`. Al detectar ese iBeacon, la app se suscribe al servicio GATT de campo para seguir recibiendo datos si Android suspende el escaneo con la pantalla bloqueada. Las notificaciones llevan cuatro bytes, con el tipo, el contador y el valor de 16 bits en orden de red. La app conserva una copia por tipo y contador aunque reciba la misma lectura por ambos transportes. Los tipos 11, 12 y 13 siguen reservados para las magnitudes de la API. El ensayo registra la hora que recibe el móvil, contador, RSSI, unidad, procedencia y GPS si hay una posición reciente. Las filas sin GPS se conservan. Tras cerrar o reiniciar la app, el registro sigue en SQLite y el botón «Reanudar ensayo» recupera una sesión abierta si Android dejó de ejecutar el servicio.

La temperatura queda **sin corrección de desvío**. El KY-037 entrega **voltios de diagnóstico**. La radio puede introducir retrasos que invalidan el RMS ponderado. En esos ciclos, el archivo identifica el voltaje pico a pico observado como `ky037_vpp_observada`. Los extremos pueden omitir picos entre muestras. Sin referencias externas queda pendiente contrastar la temperatura y calibrar la medida acústica. El CSV etiqueta las filas como `fisica_experimental_sin_calibrar`. El ensayo guarda directamente en el móvil durante los cortes de internet.

## Repetir la compilación

```bash
arduino-cli compile --fqbn adafruit:nrf52:sparkfunnrf52840mini \
  --build-property 'compiler.cpp.extra_flags=-DRESPIRA_PERFIL=5' \
  --output-dir /tmp/respira-campo arduino/NodoRespira
(cd android && bash ./gradlew testDebugUnitTest assembleCampo)
```

La placa usa Adafruit nRF52 1.7.0 con la variante SparkFun. Para volver al montaje doble de diagnóstico, compilar el perfil predeterminado 4 o usar el paquete de recuperación. Los binarios y registros del 10/12 se guardan en `output/sprint03-firmware/campo-20261210/` de ProjBio.

## Verificaciones del 10 de diciembre

- `arr` y las ramas de contraseña segura, recuperación y gráficas ya estaban integradas. Se actualizó el seguimiento de todas las ramas remotas.
- SparkFun nRF52840 Mini y DHT11/KY-037 reales. Compilación y carga DFU correctas, con imagen UF2 y paquete de recuperación guardados. Las pruebas C++ dieron 74/74, 75/75 y 79/79 en los perfiles 5, 4 y 0. Se verificaron 19 configuraciones de pines.
- Android compiló `campo`, `debug` y el APK instrumentado. Las pruebas unitarias dieron 180/180 y pasaron 21/21 pruebas instrumentadas de cola y gráficas en el Android físico. `Respira Campo` quedó instalada junto a la app original.
- Web pasó 16/16 pruebas. PHP pasó 156/156 con SQLite temporal, peticiones HTTP locales y correo simulado, y 15/15 con MariaDB/InnoDB en una instancia desechable.
- El móvil abrió la API pública por HTTPS con datos móviles y sin `adb reverse`. Se comprobó el préstamo vigente de RSP-4F7K usando la sesión existente de la aplicación original. El ensayo local puede comenzar y cerrar sin iniciar sesión. No hay un recorrido experimental remoto que validar en la API de pruebas propuesta.
- En la preprueba, ambos USB quedaron desconectados durante 81 segundos. En los 39 segundos verificados con la pantalla bloqueada, el móvil guardó 11 temperaturas de 20,2 a 20,4 °C y 13 amplitudes de 0,0185 a 0,0237 V. Las 24 filas tenían GPS. El portátil solo observó la presencia de USB y anuncios de la placa para la verificación. `preprueba-sin-usb-verificada.txt` y `preprueba-bloqueo-sin-usb.txt` guardan los tiempos y los recuentos sin coordenadas.
- Con la SparkFun a batería, el móvil guardó cuatro temperaturas y cuatro amplitudes durante un intervalo sin ninguna conexión de red. Los datos móviles volvieron a validarse. El registro también se reanudó tras apagar y volver a activar Bluetooth. `recuperacion-red-y-ble-final.txt` recoge la secuencia.
- Tras cortar y restablecer la batería con la placa fuera del USB, se observó por iBeacon que el contador volvió a 1. Android recuperó el enlace directo y guardó nuevas lecturas de temperatura y voltaje en el mismo ensayo. `arranque-bateria-ble.txt` y `arranque-bateria-movil.txt` conservan la evidencia.
- Se cerró el ensayo desde la app y se exportó `respira-preprueba-RSP-4F7K-20261210.csv` a Descargas. Se verificaron 586 filas de una sesión cerrada, todas con origen experimental y GPS. El CSV con coordenadas quedó en el teléfono. `exportacion-csv.txt` contiene el recuento por magnitud y unidad.
- Queda por comprobar la duración total de la batería durante el recorrido. La prueba previa verifica el funcionamiento autónomo en el intervalo observado.

## Al salir

1. Alimentar la SparkFun con la batería. Abrir **Respira Campo → Empezar ensayo**. Conceder **Dispositivos cercanos** y **Ubicación precisa**. Permitir las notificaciones para ver el aviso de escucha.
2. Esperar a que aparezca **Guardando temperatura en el móvil** y comprobar que el contador sube. El indicador GPS corresponde a la última temperatura. Llevar el móvil cerca del nodo durante la ruta.
3. Al volver, tocar **Terminar ensayo → Exportar CSV de campo**, elegir Descargas y revisar el intervalo del recorrido, las temperaturas y la presencia de GPS. El archivo agrupa por hora de inicio e incluye los ensayos previos.
