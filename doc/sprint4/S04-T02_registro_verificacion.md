# S04-T02 · Completar el registro y la verificación de ciudadanos

**Autor** Bowen Xiang · **Equipo** Nodia · **Proyecto** Respira · **Sprint** 4

## Objetivo y criterios de aceptación

Completar el alta ciudadana en Android y permitir el acceso una vez confirmado el correo. Antes del cambio, el formulario pedía la contraseña una vez y el registro abría directamente una sesión.

| Criterio | Resultado observado |
|---|---|
| Pedir la contraseña dos veces y comprobar que ambas entradas coinciden, manteniendo las reglas existentes. | Cumplido. La app marca el segundo campo y bloquea la petición si está vacío o difiere. Al corregirlo, el aviso desaparece. Se conserva la política de contraseña vigente. |
| Enviar un enlace de verificación, confirmar la cuenta y permitir iniciar sesión. | Cumplido en QA aislado. Se capturaron el correo inicial y el reenvío. La confirmación en Chrome Android habilitó el acceso y el ID apareció en «Más → Mi cuenta». |
| Probar con una cuenta nueva y comprobar el error si las contraseñas difieren. | Cumplido el 31/12/2026 en un PFCM00 con una cuenta ficticia. La prueba instrumentada también comprueba que la discrepancia no envía una petición. |

## Flujo y componentes

1. **Android.** `RegistroActivity` compara las dos contraseñas tal como se escribieron y mantiene las validaciones anteriores. La API sigue recibiendo cuatro campos. El alta muestra «Revisa tu correo electrónico» o informa de que la cuenta se creó y el correo no pudo enviarse. La pantalla de acceso puede recibir el correo como dato inicial. La contraseña queda en el formulario y en la petición durante el tiempo necesario.
2. **API.** Se crea un usuario `vecino` pendiente. Con credenciales correctas y permisos de cliente válidos, el acceso devuelve `CORREO_PENDIENTE` hasta confirmar. Android ofrece «Reenviar correo» en ese caso, aplica el enfriamiento local y muestra el resultado neutral del reenvío. El límite efectivo se aplica en el servidor.
3. **Web.** `verificar.html` retira el fragmento de la URL con `history.replaceState` y conserva el token en memoria mientras se necesita. El botón «Confirmar correo» envía la petición. La página presenta por separado el éxito, el enlace inválido o caducado y los fallos que permiten reintentar. Usa la URL configurada en `RESPIRA_CONFIG.API_URL`, también en despliegues bajo un subdirectorio.
4. **Acceso.** La confirmación habilita la cuenta. El usuario vuelve a Android e inicia sesión para obtener una sesión y consultar su ID.

| Endpoint | Contrato |
|---|---|
| `POST /usuarios` | `{nombre, email, clave, acepta}`. `201` con `estado: pendiente_verificacion` y `correo_enviado` booleano. Si el envío falla, la cuenta sigue pendiente. Los errores de campos devuelven `400`. |
| `POST /sesiones` | `201` con sesión en un acceso válido. `401` si fallan las credenciales. `403` con `codigo: CORREO_PENDIENTE` si corresponde, después de comprobar credenciales y permisos del cliente. |
| `POST /verificaciones` | `{token}`. `200 {"ok":true}` al confirmar. `400` si falta el token, caducó, ya se usó o no es válido. Confirmar no crea una sesión. |
| `POST /verificaciones/reenviar` | `{email, clave}`. `202` con `estado: solicitud_recibida` es una respuesta neutral. La entrega del mensaje se verifica por separado. |

Las rutas de verificación devuelven `429` por el límite de IP y `503` si falla el almacenamiento privado de límites. Véase el [contrato del servidor](../servidor.md).

## Base de datos, correo y compatibilidad

- `usuario.correo_pendiente_desde` marca las altas nuevas en UTC. Las cuentas anteriores conservan el valor `NULL` y su acceso habitual. `token.tipo` incorpora `verificar`. Solo se guarda el hash del token, vinculado al correo y al estado pendiente de la cuenta.
- El mensaje de bienvenida incluye HTML y texto alternativo. El enlace caduca a las **24 horas**. La confirmación consume el enlace y revoca los restantes del mismo usuario dentro de una transacción. El envío se realiza fuera de esa transacción.
- La cuenta admite un intento cada **60 segundos** y hasta **cinco por hora**, incluido el envío inicial. También hay límites por IP. Si el reenvío falla, el enlace anterior conserva su vigencia. Si se envía correctamente, el anterior se invalida. El bloqueo de envío y los contadores usan un directorio privado del servidor.
- **Alcance de Bowen Xiang.** Confirmación de contraseña en Android, alta pendiente, verificación y reenvío, página de confirmación y sus pruebas. Los flujos de recuperación **APP-01b**, alta de trabajadores **T01** e inicio con huella **T17** ya existían.
- Restablecer la contraseña con APP-01b conserva el estado pendiente y revoca las sesiones y enlaces de contraseña según el flujo existente. Los enlaces de confirmación tienen un propósito separado de los de recuperación y de primera contraseña de T01. La oferta de huella sigue ligada al inicio de sesión normal de Android.
- La página nueva utiliza `AbortController` con un temporizador. Las pruebas en Edge también se ejecutaron con `AbortSignal.any()` y `AbortSignal.timeout()` ausentes. La incompatibilidad conocida de APP-01b con Chrome 107 queda fuera de esta tarea.

## Pruebas y evidencias

La validación se realiza con cuentas ficticias, PHP sobre loopback, SQLite aislada y captura local del correo. Se comprobaron la coincidencia de contraseñas, el acceso previo y posterior a la confirmación, la captura del segundo mensaje, el consumo único, la caducidad, la concurrencia y el ID posterior al acceso. La tarjeta Android usa 16 dp de relleno y un título de 19 sp. Se mantuvo la barra fija y el desplazamiento del formulario.

| Comprobación | Resultado |
|---|---|
| Android | 233 pruebas unitarias y 11 pruebas de interfaz superadas en el entorno aislado. Compilación Debug y APK de instrumentación correctos. |
| Recorrido completo | Superado en el PFCM00 con el APK final y también en un emulador de 320 dp con el texto al 115 %. Se comprobaron dos mensajes capturados, la confirmación en Edge, el acceso y el ID de la cuenta. Una ejecución continua de la batería de interfaz en el PFCM00 se interrumpió por una falta de respuesta del proceso. El recorrido completo se volvió a ejecutar por separado y pasó. |
| Tarjeta de verificación | Revisada en tema claro en el PFCM00 y en modo oscuro de Respira con 320 dp y texto al 115 %. La prueba adicional confirmó el acceso pendiente y el reenvío en el emulador. |
| Web | 24 pruebas automáticas superadas. La verificación se comprobó también en Edge. Las 8 comprobaciones de navegador de APP-01b y T01 pasaron. |
| PHP e integración HTTP sobre SQLite | 191 pruebas superadas y 50 archivos PHP sin errores de sintaxis. Las dos nuevas suites de verificación responden `404` si se accede a ellas por HTTP. |
| MariaDB/InnoDB | 17 pruebas superadas en una instancia desechable, incluida la migración con tablas prefijadas. |

| Evidencia | Captura |
|---|---|
| Contraseñas distintas y corrección | [Error en el segundo campo](imagenes/S04-T02/android-contrasenas-distintas.png) · [Error corregido](imagenes/S04-T02/android-registro-valido.png) |
| Alta y acceso pendiente | [Aviso de alta](imagenes/S04-T02/android-registro-pendiente.png) · [Cuenta pendiente](imagenes/S04-T02/android-login-pendiente.png) · [Respuesta neutral y espera](imagenes/S04-T02/android-reenvio-verificacion.png) |
| Correo y confirmación | [Dos mensajes capturados en QA](imagenes/S04-T02/qa-buzon-verificacion.png) · [Botón de confirmación](imagenes/S04-T02/web-confirmar-correo.png) · [Correo confirmado](imagenes/S04-T02/web-correo-verificado.png) |
| Acceso e ID ciudadano | [«Mi cuenta» tras iniciar sesión](imagenes/S04-T02/android-cuenta-verificada.png) |

Las contraseñas visibles en las capturas del formulario se han cubierto con máscaras opacas. El buzón se ha recortado a los dos mensajes de la cuenta de prueba. Las dos imágenes de la tarjeta se volvieron a tomar con el diseño final en el PFCM00, con la contraseña oculta y otra cuenta ficticia.

## Despliegue y comprobaciones pendientes

1. Hacer copia de seguridad y aplicar [la migración incremental](../../servidor/bd/actualizar_s04_t02.sql) en MariaDB antes de activar la API nueva. Ajustar los nombres al prefijo de la instalación. El DDL hace *commit* implícito. En SQLite existente basta con añadir la columna de `usuario`, pues el tipo de token ya es `TEXT`. Usar `esquema.sql` únicamente para instalaciones nuevas.
2. Configurar explícitamente `url_web` con HTTPS y el subdirectorio de la Web. Preparar el bloque SMTP y un directorio escribible para `enlaces_limites_dir` fuera del *document root*. Instalar el transporte PHPMailer con las dependencias del servidor. Excluir `servidor/tests/`, `web/tests/`, datos de prueba y configuración local del paquete publicado.
3. Publicar la página Web y coordinar la activación de la API con la distribución del APK compatible. El APK anterior espera una sesión tras el registro, por lo que puede mostrar un error aunque la API nueva haya creado la cuenta. El APK nuevo detecta la respuesta de registro antigua como incompatible. Acordar con el equipo cómo gestionar las versiones antiguas durante el cambio.

Quedan pendientes la entrega por SMTP público, el despliegue en Plesk y la migración de la base de producción. En el PFCM00 la comprobación de biometría fuerte devolvió que no estaba disponible. La activación y el desbloqueo por huella requieren un dispositivo compatible.
