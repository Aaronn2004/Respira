# APP-01b · Fase 4.2 · Integración Android

## Alcance y Git

`integration/APP-01b-correo` empezó limpia en `3bbbfe6`, commit de Fase 4.1 sobre `080a95b`. Tras `git fetch origin`, `origin/arr` continuó en `20edc44`. La entrega conserva la misma rama y HEAD, con cambios locales sin preparar ni confirmar.

Esta fase integra la **solicitud** de recuperación desde Android. La nueva contraseña se establece en el navegador mediante la página Web aprobada. Android sigue utilizando la URL configurada en `BuildConfig.URL_SERVIDOR`. La activación en producción sigue pendiente y la recuperación continúa desactivada por defecto en el backend.

## De la pantalla a la API

`RecuperarActivity` valida el campo y entrega el correo a `SolicitudRecuperacion`. El ViewModel publica su estado como `LiveData` y llama a `Repositorio.solicitarRecuperacion()`. `ApiRespira.solicitarRecuperacion()` envía `POST /recuperaciones` con un objeto JSON que solo contiene `email`. La variante pública de `PeticionarioREST` utiliza el ejecutor actual de red. `Repositorio` devuelve el resultado al hilo principal con su `Handler`.

El POST público no incorpora el token del login. Android nunca maneja el token de cambio de contraseña ni las credenciales de correo. La petición no sigue redirecciones ni incorpora reintentos automáticos. Recuperación requiere HTTPS, con excepción para `127.0.0.1` en debug. El manifiesto del proyecto se conserva, y la copia QA aplica además una política de HTTP limitada a loopback. Los métodos que utiliza el resto de la aplicación conservan su contrato de red.

La respuesta se convierte en `ResultadoRecuperacion`. No se muestran cuerpos de respuesta, excepciones, direcciones internas ni datos devueltos por el servidor. Un 202 indica aceptación y se muestra el mismo texto a todos los correos. El worker genera y envía el enlace, cuyo plazo de 60 minutos empieza al emitirse.

| Respuesta | Interfaz Android |
|---|---|
| 202 | Confirmación genérica. Invita a revisar el correo y el spam. El mismo correo queda confirmado en esa pantalla y no admite otro toque inmediato |
| 400 con error de email | Error junto al campo. El usuario puede corregirlo y repetir |
| Otro 400 | Aviso general de solicitud inválida |
| 429 | Aviso de límite. Si hay `Retry-After` válido, deshabilita el botón hasta el plazo indicado |
| 503 | Aviso de servicio no disponible y opción de reintentar manualmente |
| Conexión o timeout | Mensajes diferenciados. Tras timeout se recomienda revisar correo antes de repetir |
| Otros códigos | Aviso general de error de servidor |

El backend actual no emite `Retry-After` para este endpoint. El cliente admite segundos y fecha HTTP si se incorpora esa cabecera, y evita inventar una espera cuando falta.

## Entradas, estado y experiencia

- **Iniciar sesión**. El enlace «¿Has olvidado tu contraseña?» pasa el correo escrito y permite editarlo. Volver conserva el formulario de login en la actividad anterior.
- **Mi cuenta**. El correo se obtiene del usuario en sesión y el campo queda de solo lectura. Se revalida la identidad al retomar la pantalla y antes de enviar. Solicitar el enlace conserva la cuenta y su sesión. Si el usuario cambia la contraseña en el navegador, el servidor revoca las sesiones anteriores.
- El botón requiere correo válido. La longitud máxima coincide con los 120 bytes UTF-8 del backend. Durante el envío se deshabilita el botón, se muestra un indicador de progreso y se anuncia el estado mediante una región de accesibilidad.
- El ViewModel conserva el envío durante rotación sin iniciar otro. Al salir, el observador de la pantalla anterior deja de recibir resultados. La solicitud ya entregada al servidor puede terminar aunque el usuario vuelva atrás. Si Android elimina el proceso, abrir de nuevo el formulario no dispara un POST.
- Se conservan el scroll, los componentes Material, el tema y el botón «Volver». El formulario explica que el cambio se hace en el navegador. No se añade pantalla Android de nueva contraseña ni App Links.

## Archivos

| Archivo | Cambio |
|---|---|
| `android/app/src/main/java/com/nodia/respira/ui/RecuperarActivity.java` | Activa el envío, enlaza estado y controla validación, espera y avisos |
| `android/app/src/main/java/com/nodia/respira/ui/SolicitudRecuperacion.java` (nuevo) | ViewModel que conserva una petición y su resultado durante recreaciones |
| `android/app/src/main/java/com/nodia/respira/ui/FormularioRecuperacion.java` | Valida el máximo en bytes UTF-8 |
| `android/app/src/main/java/com/nodia/respira/datos/ApiRespira.java` | Construye la petición, aplica la política de destino y traduce el resultado |
| `android/app/src/main/java/com/nodia/respira/datos/Repositorio.java` | Delega el POST público y retorna al hilo principal sin intervenir en la sesión |
| `android/app/src/main/java/com/nodia/respira/datos/ResultadoRecuperacion.java` (nuevo) | Estados de respuesta y cálculo de Retry-After |
| `android/app/src/main/java/com/nodia/respira/ble/PeticionarioREST.java` | Transporte compartido. Variante pública sin redirección, con cabecera Retry-After y distinción de timeout |
| `android/app/src/main/res/values/recuperacion.xml` | Instrucciones, espera y mensajes de resultado |
| `android/app/src/test/java/com/nodia/respira/ui/FormularioRecuperacionTest.java` | Límite UTF-8 |
| `android/app/src/test/java/com/nodia/respira/datos/ResultadoRecuperacionTest.java`, `PeticionarioRecuperacionTest.java` (nuevos) | Contrato de estados, destino, cabecera, POST/JSON, ausencia de token, redirección y timeout |
| `android/app/src/androidTest/java/com/nodia/respira/ui/RecuperarActivityTest.java` | Entradas, sesión, POST real a mock local, doble toque, recreación, salida y recuperación del botón |
| `android/preparar_app01b_qa.ps1` (nuevo) | Copia para Android Studio con ID independiente, URL local, Maps vacío y HTTP restringido |
| `web/tests/restablecimiento.test.js`, `web/tests/restablecimiento-fixture.php` | Modo Android local con cola real y worker de archivo |
| `doc/sprint3/APP-01b_integracion_android.md` (nuevo) | Este informe |

`LoginActivity`, `CuentaActivity`, `AccesoSesion` y `AndroidManifest.xml` ya ofrecían las entradas y permisos necesarios. Se conservan. El componente de restablecimiento, la cola de producción, el envío de alta, Web de producción, SQL y la lógica de sensores siguen como en el commit base.

## Prueba manual aislada en Android Studio y por USB

Usar Windows, Node.js 22, PHP local con SQLite y Android Studio. PHP de XAMPP se detecta en `C:/xampp/php/php.exe` por defecto. Si está instalado en otra ruta, definir `RESPIRA_PHP` y `RESPIRA_PHP_EXT` antes de iniciar la fixture. La consola del servidor incluye exclusivamente datos ficticios.

1. Abrir PowerShell en la raíz del repositorio y arrancar la fixture.

   ```powershell
   node web/tests/restablecimiento.test.js --android
   ```

   Mantener esta consola abierta. Anotar el puerto que imprime. El servidor escucha en `127.0.0.1` del ordenador y usa SQLite nuevo en TEMP. El modo Android activa solo la configuración privada de prueba que genera este proceso. El worker escribe los mensajes en el directorio que imprime como `Correo simulado`, con archivos `mensaje-*.json`.

2. En otro PowerShell, crear la copia aislada y conectar el puerto. Sustituir `<PUERTO>` por el número anterior y `<SERIAL>` por el dispositivo elegido de `adb devices`.

   ```powershell
   $Puerto = <PUERTO>
   $Adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
   $Serial = '<SERIAL>'
   & $Adb devices
   & $Adb -s $Serial reverse --no-rebind "tcp:$Puerto" "tcp:$Puerto"
   & $Adb -s $Serial reverse --list
   $Proyecto = powershell.exe -NoProfile -ExecutionPolicy Bypass -File android/preparar_app01b_qa.ps1 -Puerto $Puerto
   $Proyecto
   ```

   En un emulador usar su serial `emulator-…` con el mismo `adb reverse`. En el teléfono se necesita depuración USB autorizada para ese ordenador. La API para el APK será `http://127.0.0.1:<PUERTO>/api/index.php`. El túnel conecta el loopback del dispositivo al del PC. No se necesita exponer PHP en la red local ni usar `10.0.2.2`. Si el SDK está en otra ruta, proporcionar `-Sdk` al script y ajustar `$Adb`. La excepción de ExecutionPolicy solo afecta a ese proceso.

3. Abrir **el proyecto que imprime `$Proyecto`** en Android Studio y ejecutar la variante **debug** de **Respira QA** en el dispositivo elegido. Su identificador es `com.nodia.respira.app01bqa`, distinto al de tu app. La copia crea su propio `local.properties` con Maps vacío y la URL local. En una instalación QA reutilizada de otro ensayo, desinstalar solo ese identificador antes de volver a instalarlo para empezar con estado limpio.
4. Desde **Iniciar sesión**, escribir `vecina@example.test` y abrir «¿Has olvidado tu contraseña?». Comprobar el correo precargado y editable. Pulsar **Enviar enlace**, comprobar el texto genérico y confirmar que al volver permanece el correo. Para probar **Mi cuenta**, entrar con `trabajador-android@example.test` y la contraseña inicial ficticia `InicioQA2026!`. Abrir recuperación desde Mi cuenta, comprobar que el correo es de solo lectura y verificar que solicitar el enlace conserva la sesión. La cuenta vecina tiene la misma contraseña inicial ficticia y se pueden intercambiar los roles para probar ambas entradas.
5. Volver a la primera consola y pulsar **Enter** para ejecutar el worker real en modo archivo. La consola imprime los enlaces locales de los mensajes nuevos. Abrir el enlace de la cuenta en un navegador del PC, o en el del teléfono con el túnel aún activo. El correo guardado usa el dominio ficticio HTTPS requerido por la configuración del worker. La consola sustituye únicamente el origen por el loopback de la prueba y conserva el fragmento exacto.
6. Establecer `CambioQA2027!` en la Web. Cerrar sesión si todavía se presenta una pantalla abierta y volver a Login. Comprobar que la contraseña inicial falla y la nueva permite entrar. Reabrir el mismo enlace para comprobar su uso único. Repetir con otra instancia de la fixture si hacen falta cuentas y enlaces nuevos.
7. Escribir `salir` en la consola del servidor para detenerlo y limpiar su SQLite, cola y correos. En el segundo PowerShell, quitar solo este túnel y, si ya no se necesita la instalación, desinstalar solo Respira QA.

   ```powershell
   & $Adb -s $Serial reverse --remove "tcp:$Puerto"
   & $Adb -s $Serial uninstall com.nodia.respira.app01bqa
   ```

   Volver a abrir el proyecto Android original en Android Studio. Su `local.properties` y su instalación conservan la configuración normal. La copia QA queda bajo `android/build/app01b-qa-…`, ignorada por Git. Puede eliminarse cuando se cierre el proyecto de prueba.

La prueba instrumentada usa el puerto fijo **19092** y un servidor simulado dentro del propio emulador. Para ese uso, crear la copia QA con el puerto por defecto y no establecer `adb reverse` para 19092.

## Resultados y límites de verificación

Se ejecutaron `assembleDebug`, `testDebugUnitTest`, `compileDebugAndroidTestJavaWithJavac` y `assembleDebugAndroidTest` en una copia QA offline. Pasaron **38/38** pruebas JVM, incluidas las tres pruebas de transporte HTTP con sockets locales. La primera compilación del fixture intentó usar un módulo HTTP del JDK que Gradle Android no expone. Se sustituyó por un ServerSocket estándar y se repitió el build.

- `node web/tests/restablecimiento.test.js --android-smoke` ejercitó el backend real en localhost. Verificó la igualdad de los dos 202, ausencia de correo hasta ejecutar el worker, un solo correo para las dos solicitudes, enlace válido, cambio de contraseña, rechazo de segundo uso, revocación y login con la contraseña nueva. Este ensayo HTTP usa Node como cliente.
- `node web/tests/restablecimiento.test.js --browser` pasó **8/8** grupos, siete con Microsoft Edge real headless. `npm.cmd test --prefix web` pasó **8/8** pruebas de series.
- Se ejecutaron **9/9 pruebas instrumentadas** de `RecuperarActivityTest` y `AccesoSesionTest` en un AVD nuevo API 36, con el mock HTTP dentro del emulador. Incluyen entrada por Login y Mi cuenta, ambos roles, conservación de sesión, rotación con envío en curso, doble toque, respuesta 503 y salida durante la solicitud. El emulador tuvo un fallo de animación en SystemUI y se desactivaron sus animaciones para el resto del ensayo. El runner terminó con `OK (9 tests)` y se detuvo el AVD propio. No se instaló nada en el teléfono conectado.
- Las suites PHP de regresión dieron **154/154** en SQLite temporal, con peticiones locales y correo simulado. Se conservan las pruebas de login, registro, cierre de sesión, alta y enlaces de trabajadores, concurrencia, separación de propósitos y revocación. Esta fase dejó el backend intacto y no volvió a ejecutar MariaDB.
- Pasaron `git diff --check` y el control de espacios de archivos nuevos, además de la comprobación de sintaxis de las dos fixtures Web.
- Lector de pantalla, tamaños de fuente grandes y recorrido completo en un teléfono por USB quedan para aceptación. El ensayo instrumentado y el ensayo con PHP verifican por separado los dos extremos del flujo.

## Riesgos conservados, Web pendiente y Fase 5

Después de un cambio de contraseña, `/mediciones` puede aceptar una sesión revocada como solicitud anónima y guardar `portador_id=null`. Esto sigue afectando a los dos flujos. El envío del enlace por sí solo no revoca la sesión. Coordinar con Álvaro y el equipo antes de tocar mediciones, BLE, puntos o recorridos.

Mejoras Web registradas para revisión posterior:

- Ajustar el grosor del texto del logotipo Respira a la cabecera principal.
- Reducir el tamaño del título de restablecimiento.
- Mejorar el aprovechamiento del espacio en escritorio.
- Valorar un icono de ojo para mostrar u ocultar contraseña.
- Mejorar la jerarquía visual de los estados de éxito y error.

Antes de Fase 5 quedan la aceptación manual del flujo Android y Web, la autorización explícita del usuario y la coordinación del equipo sobre históricos, retirada del endpoint legado, versión y rollback de Plesk, HTTPS y filtrado de logs, directorios privados, worker y envío de correo. También quedan pendientes el riesgo de mediciones y la posible diferencia de tiempos entre cuentas conocidas o desconocidas. La recuperación pública seguirá desactivada hasta aprobar las condiciones de activación.
