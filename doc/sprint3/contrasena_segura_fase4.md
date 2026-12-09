# App → contraseña segura · Fase 4

**8 de diciembre de 2026.** Rama `feature/contrasena-segura`, base `d3e22ca`, con los cambios locales de las fases 1–3. Verificación con cuentas ficticias, SQLite y MariaDB desechables, correo a archivos y un emulador Android aislado.

## Política y cambios

Las contraseñas nuevas deben tener al menos **10 caracteres** y como máximo **72 bytes UTF-8**, una letra ASCII y un dígito ASCII. Se rechazan NUL y la parte del correo anterior a `@`, ignorando únicamente la caja ASCII. Se admiten símbolos, Unicode y espacios. Las interfaces conservan la contraseña introducida. Las claves ya guardadas se siguen comprobando con la lógica de inicio de sesión existente.

- **PHP.** `Cuentas::errorClave()` se usa en el registro, el alta de trabajadores y ambos restablecimientos. Los endpoints de escritura rechazan claves que llegan como valores JSON no textuales. [Cuentas.php](../../servidor/logica/Cuentas.php#L118) · [Restablecimiento.php](../../servidor/logica/Restablecimiento.php#L65).
- **Android.** El registro informa y revalida al editar la contraseña o el correo. Login y Mi cuenta envían el correo y delegan el cambio en la Web. [RegistroActivity.java](../../android/app/src/main/java/com/nodia/respira/ui/RegistroActivity.java#L53) · [FormularioRegistro.java](../../android/app/src/main/java/com/nodia/respira/ui/FormularioRegistro.java#L16).
- **Web.** El panel y ambos formularios de enlace usan la misma ayuda y validación. En los enlaces, PHP comprueba la coincidencia con el correo sin incluirlo en la respuesta de validación. La confirmación se mantiene en ambos formularios. En recuperación también la exige PHP. [restablecimiento.js](../../web/js/restablecimiento.js#L99) · [app.js](../../web/js/app.js#L2722).

## Resultados automatizados

| Suite | Resultado |
| --- | --- |
| PHP y API en SQLite desechable | **156/156**, 11 suites |
| MariaDB 10.4.32/InnoDB aislada | **15/15**, incluidas carreras y rollback |
| Android | **46/46** JVM, `assembleDebug` y `assembleDebugAndroidTest` correctos. En el AVD API 36, **11 instrumentadas pasaron**, **2 de Maps** se omitieron por el requisito de sesión de su fixture y **2 adicionales** pasaron con la API local |
| Web | **16/16** unitarias, **8 grupos** con Edge/PHP y **1 smoke HTTP** con cola y worker simulado |

### Matriz

Se ejecutaron los tres validadores sobre las mismas 14 entradas de texto. Además, Web y PHP coincidieron en el rechazo de cinco tipos JSON que no corresponden a un campo de texto de Android.

| Caso | Resultado comprobado |
| --- | --- |
| Menos de 10 caracteres, solo números o solo letras | Rechazo |
| Letras y números, con o sin símbolos | Aceptación |
| Parte local del correo con distinta caja ASCII | Rechazo. En los enlaces reales responde PHP y la Web muestra el error en el campo |
| Espacios iniciales y finales | Aceptación si se cumplen las demás reglas. Edge verificó acceso con los espacios y rechazo de la variante recortada |
| Unicode | Se cuentan puntos de código. Pasan 10 puntos de código y 72 bytes UTF-8. Fallan 9 puntos de código, 73 bytes y sustituir una letra o un dígito ASCII por uno exclusivamente Unicode |
| NUL | Rechazo |
| Número, booleano, objeto, array o nulo en JSON | Rechazo del validador Web y PHP. Los tests HTTP verifican el rechazo en endpoints de escritura. Android entrega cadenas de sus campos |
| Confirmación distinta | La Web impide el envío en ambos formularios. La API de recuperación devuelve `400` y conserva el enlace. El registro Android carece de confirmación y la API de alta conserva su contrato de una sola clave |

### Regresión funcional

El APK registró una cuenta en PHP desde el formulario Android y solicitó dos recuperaciones en la cola privada, una desde **Login** y otra desde **Mi cuenta**. El worker simulado emitió dos mensajes. En ambos enlaces, la API rechazó una clave inválida y una confirmación distinta sin consumir el enlace, permitió el cambio posterior, revocó la sesión previa y rechazó el segundo uso. El APK volvió a iniciar sesión con la clave nueva. El primer intento del ensayo detectó una clave ficticia que contenía la parte local del correo. Se corrigieron los datos de prueba y pasó el recorrido en un QA nuevo.

Edge verificó de forma independiente el alta desde el panel, el cambio por enlace de alta y el restablecimiento voluntario en la interfaz Web. Las suites HTTP cubrieron las peticiones directas y comprobaron que una cuenta histórica de ocho dígitos sigue pudiendo iniciar sesión. El recorrido del APK usó la API para consumir los enlaces. La apertura del correo y el cambio en el navegador de un teléfono físico quedan pendientes.

## Resultado de la revisión manual en el teléfono

El responsable de la prueba confirmó que completó el registro en un dispositivo Android físico con el APK de QA. La ayuda mostraba los requisitos y cada rechazo indicaba su motivo en el campo **Contraseña**. Se usaron entradas y cuentas ficticias.

| Entrada de prueba | Resultado observado |
| --- | --- |
| `12345678` | Rechazo por longitud insuficiente |
| `abcdefghij` | Rechazo por falta de un dígito ASCII |
| `1234567890` | Rechazo por falta de una letra ASCII |
| `Persona1234`, con `persona@example.test` | Rechazo por contener la parte local del correo |
| Clave válida con letras y números | Aceptada |
| Clave válida con letras, números y `!` | Aceptada |

## Cómo repetir la revisión en el teléfono

El entorno preparado está en `%LOCALAPPDATA%\Temp\respira-contrasena-qa-f4-9472b6`. El APK `Respira-QA-Contrasena-debug.apk` tiene el identificador `com.nodia.respira.contrasenasegura.app01bqa` y su firma se ha verificado. El servidor escucha en el loopback del PC y el APK accede mediante USB. El entorno de revisión utiliza una base nueva con cada arranque y escribe el correo en archivos de prueba.

1. Abrir PowerShell y arrancar la fixture. Dejar esta consola abierta.

   ```powershell
   $qa = "$env:LOCALAPPDATA\Temp\respira-contrasena-qa-f4-9472b6"
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$qa\Iniciar-QA.ps1"
   ```

2. Conectar por USB el teléfono con depuración autorizada. En otra consola, seleccionar su serial y confirmar el túnel. Si ya existe la misma regla del mismo dispositivo, `reverse --list` permite verificarla antes de seguir.

   ```powershell
   $qa = "$env:LOCALAPPDATA\Temp\respira-contrasena-qa-f4-9472b6"
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb devices
   $serial = Read-Host 'Serial del teléfono de pruebas'
   & $adb -s $serial reverse --no-rebind tcp:19092 tcp:19092
   & $adb -s $serial reverse --list
   & $adb -s $serial install -r "$qa\Respira-QA-Contrasena-debug.apk"
   ```

3. Abrir **Respira QA Contraseña → Crear cuenta**. Comprobar la ayuda y los avisos al escribir `12345678` o `abcdefghij`. Con `persona@example.test` escribir `Persona1234`, cambiar el correo a otro ficticio y comprobar que el aviso se actualiza. Registrar con un nombre y un correo ficticios nuevos, aceptar los términos y comprobar que aparece **Cuenta creada**. Se puede usar ` abcd1234 ` con ambos espacios para comprobar el login posterior con esa misma clave. Con el correo ficticio `vecina@example.test`, una clave válida debe dejar que PHP muestre el error de correo ya registrado.
4. Si se ensaya también APP-01b, solicitar el enlace desde la app y pulsar **Enter** en la primera consola para ejecutar el worker simulado. Abrir el enlace de prueba en Edge del PC. Al terminar, escribir `salir` para detener el servidor y retirar solo el túnel de QA con `& $adb -s $serial reverse --remove tcp:19092`.

## Limitaciones conocidas

- **Chrome 107.** Sigue pendiente el recorrido de restablecimiento en ese navegador por su incompatibilidad con `AbortSignal.any()`. El diagnóstico y la corrección propuesta se documentan [por separado](APP-01b_compatibilidad_chrome107.md).
- **Maps.** Se omitieron dos pruebas instrumentadas porque su fixture requiere una sesión de Respira abierta. El alcance comprobado en el teléfono físico fue el formulario de registro.
- **Recuperación en móvil.** Las entradas de Login y Mi cuenta se probaron en el emulador con correo simulado. El consumo del enlace se verificó por API y en Edge de escritorio. La apertura del correo y el cambio en el navegador móvil quedaron fuera de la revisión física de esta fase.

## Revisión de entrega

La Fase 5 revisó los 21 archivos de la entrega frente a `d3e22ca`, incluidos los nuevos. El alcance se limita a validación, mensajes, pruebas y documentación. La matriz de 19 entradas y `git diff --check` volvieron a pasar. El inventario contiene únicamente código, pruebas y documentación de la tarea. Las claves y los enlaces de las pruebas son ficticios, y el APK y los datos de QA permanecen fuera del repositorio.
