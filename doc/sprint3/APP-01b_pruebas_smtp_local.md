# APP-01b · Fase 5.2b · Correo real en QA local

Prueba de aceptación manual comunicada el 7 de diciembre de 2026. Se utilizó el entorno QA local aislado con MariaDB, PHP y HTTPS, en la rama `integration/APP-01b-correo`. El flujo comenzó con la solicitud a la API y terminó en el navegador del ordenador. La prueba completa desde Android queda pendiente en la Fase 5.2c.

| Comprobación | Resultado observado |
| --- | --- |
| Registro de la cuenta de prueba (`POST /usuarios`) | `HTTP 201` |
| Solicitud de recuperación (`POST /recuperaciones`) | `HTTP 202` |
| Worker SMTP | `procesadas=1`, `fallos=0`, `descartadas=0` |
| Entrega real | Correo recibido desde la cuenta de Gmail del equipo |
| Presentación del mensaje | Plantilla HTML y enlace HTTPS correctos |
| Restablecimiento en el navegador del ordenador | Contraseña cambiada correctamente |
| Inicio de sesión con la contraseña anterior | `HTTP 401` |
| Inicio de sesión con la contraseña nueva | `HTTP 201` |
| Segundo uso del mismo enlace | Rechazado |

Al cerrar 5.2b, el responsable de la prueba confirmó que desactivó la recuperación, vació el campo de la contraseña SMTP y detuvo el entorno QA.

## Por qué el inicio de sesión devuelve `201`

[`POST /sesiones`](../../servidor/api/index.php#L249) responde explícitamente con `201 Created` al completar [`Cuentas::iniciarSesion()`](../../servidor/logica/Cuentas.php#L266). La función comprueba la contraseña y el tipo de cliente dentro de una transacción y devuelve el perfil junto con el identificador de la nueva sesión. [`Cuentas::abrirSesion()`](../../servidor/logica/Cuentas.php#L243) guarda el hash del identificador y su vencimiento en la tabla `token`. El recurso creado es la sesión. Si la contraseña no coincide, se lanza `NoAutorizadoException` y la [API responde `401`](../../servidor/api/index.php#L403).

La respuesta [`202 Accepted` de recuperación](../../servidor/api/recuperacion.php#L65) confirma que la solicitud se aceptó en la cola. La entrega se comprueba por separado en el buzón. Android [acepta respuestas `2xx`](../../android/app/src/main/java/com/nodia/respira/datos/ApiRespira.java#L150) para el inicio de sesión que realiza [`Repositorio.iniciarSesion()`](../../android/app/src/main/java/com/nodia/respira/datos/Repositorio.java#L994).

## Fase 5.2c · Preparación en un Android físico

**Objetivo.** Solicitar la recuperación desde Respira QA en Android, recibir un único correo real, restablecer la contraseña en el navegador del mismo teléfono, volver a la app y comprobar el acceso y el uso único del enlace. Reutilizar la cuenta de prueba autorizada, tomando la contraseña que quedó vigente en 5.2b como punto de partida.

### Entorno y comprobaciones previas al envío

En la preparación se detectó un teléfono físico autorizado con Android 13 (API 33). Se dejó configurado el túnel ADB `tcp:53217` → `tcp:53217`. Una sonda HTTPS recorrió ese túnel, validó la CA y la IP y obtuvo `200` en la Web y la API y `503` en recuperación con el servicio apagado. El servidor QA se detuvo al terminar la comprobación. `assembleDebug` se completó sin red y se verificó la firma del APK. La instalación del APK y de la CA de usuario, la prueba en el navegador del teléfono y el envío real siguen pendientes. [Manual de ADB](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/docs/user/adb.1.md).

1. Reutilizar el QA local, su base y el certificado para `127.0.0.1`. En una consola PowerShell, recuperar el túnel si se desconectó el USB. El script conserva las reglas existentes. Arrancar QA en `Apagado` para probar conectividad antes de autorizar correo. Comprobar que la cola está vacía contando solicitudes, sin abrirlas.

   ```powershell
   $qa = Join-Path $env:LOCALAPPDATA 'Temp/respira-app01b-smtp-qa-7a2c91'
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$qa/Conectar-Android-QA.ps1"
   @(Get-ChildItem -LiteralPath "$qa/privado/cola" -File -Filter 'solicitud-*.json').Count
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$qa/Iniciar-QA.ps1" -Modo Apagado
   ```

2. Instalar exclusivamente `android/Respira-QA-SMTP-debug.apk` del entorno temporal. El nombre visible es **Respira QA SMTP**, con ID `com.nodia.respira.app01bqasmtp`. La app usa `https://127.0.0.1:53217/api/index.php`, tiene Maps vacío y bloquea HTTP. La variante `debug` confía en la CA de QA únicamente para `127.0.0.1`. `Preparar-Android-QA.ps1`, en la raíz de QA, regenera el APK fuera del repositorio. [Configuración de seguridad de red de Android](https://developer.android.com/privacy-and-security/security-config).

3. El navegador valida HTTPS por separado. Cuando se autorice, transferir únicamente `android/Respira-QA-CA.cer` al teléfono. En Ajustes, buscar **Instalar certificado** y elegir **Certificado de CA** dentro de **Cifrado y credenciales**. Los nombres de los menús pueden variar. Abrir en el navegador la ruta `/web/restablecer.html` del origen QA `https://127.0.0.1:53217`. La página debe cargar sin advertencias TLS y, si se abre sin el correo, debe invitar a abrir el enlace original. Si el dispositivo impide instalar la CA o el navegador muestra un error TLS, detener la prueba. [Gestión de certificados de Android](https://support.google.com/pixelphone/answer/2844832).

4. Con el servidor en `Apagado`, comprobar que **Respira QA SMTP** permite iniciar sesión con la contraseña vigente y cerrar sesión. Una vez aprobados estos pasos y autorizado el envío, detener el servidor apagado y reiniciarlo en SMTP.

### Recorrido de aceptación

Ejecutar dos recorridos consecutivos, uno por cada entrada de la app. Cada recorrido requiere su propia solicitud y un solo envío autorizado. Reutilizar la contraseña que acaba de quedar vigente como punto de partida del siguiente recorrido.

| Paso | Evidencia esperada |
| --- | --- |
| 1. **Login**: abrir **Iniciar sesión → ¿Has olvidado tu contraseña?**. **Mi cuenta**: iniciar sesión y abrir **Mi cuenta → Recuperar contraseña**. | En Login, el correo precargado es editable. En Mi cuenta es de solo lectura y solicitar el enlace mantiene la sesión. |
| 2. Pulsar **Enviar enlace** una vez desde Android. | Botón deshabilitado mientras se envía, confirmación genérica al recibir `202` y exactamente una solicitud en la cola. |
| 3. Ejecutar el worker una vez, en los primeros 15 minutos desde la solicitud. | El script comprueba que existe una única solicitud y que corresponde al buzón autorizado. Se esperan `procesadas=1`, `fallos=0`, `descartadas=0` y un único mensaje recibido. |
| 4. Abrir el enlace original del correo en el navegador del mismo teléfono, con el USB conectado. Elegir una contraseña nueva. | Origen de QA, HTTPS sin advertencias, formulario válido y confirmación de cambio. El enlace caduca a los 60 minutos desde su emisión. |
| 5. Volver a Respira QA SMTP. En el recorrido de Mi cuenta, comprobar una acción autenticada antes de cerrar sesión para observar la revocación. Si la app conserva la pantalla en caché, cerrar sesión desde la interfaz. Probar una vez la contraseña anterior y una vez la nueva. | Una consulta autenticada como `GET /yo` con la sesión previa debe recibir `401`. La contraseña anterior devuelve `401` y la nueva da acceso (`201`). |
| 6. Abrir de nuevo el enlace original. | El navegador indica que el enlace no es válido o ya se utilizó. |

Con la fase autorizada, revisar que la configuración privada tenga `activa` habilitada, `modo` en `smtp` y la contraseña de aplicación cargada manualmente. Mantener el servidor en una consola y ejecutar el worker desde otra, después del paso 2.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$qa/Iniciar-QA.ps1" -Modo SMTP
# En la segunda consola, usar la misma variable $qa.
$correo = Read-Host 'Correo de la cuenta de prueba autorizada'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$qa/Ejecutar-Worker-QA.ps1" -Enviar -CorreoAutorizado $correo
```

Ante `429`, falta de confirmación, caducidad de la solicitud o fallo del worker, detener el recorrido y revisar el estado de la cola y del buzón antes de decidir un reintento. Registrar modelo y versión Android, versión del navegador, códigos HTTP si están disponibles, contadores y resultado de cada paso. Omitir destinatario, contraseñas, cabeceras, cuerpos, enlaces y capturas que muestren esos datos.

**Cierre.** Volver a desactivar recuperación en la configuración privada, vaciar el campo de la contraseña de aplicación y detener la instancia al terminar. Retirar la CA de usuario instalada para la prueba, su copia pública transferida al teléfono y solo el túnel de QA (`adb -s <serial> reverse --remove tcp:53217`). Si se retira la app, desinstalar únicamente `com.nodia.respira.app01bqasmtp`. Usar los estados de la tabla como criterios pendientes hasta realizar la prueba en el dispositivo.
