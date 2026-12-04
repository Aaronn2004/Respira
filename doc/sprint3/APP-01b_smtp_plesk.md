# APP-01b · Fase 3: SMTP y entorno personal de pruebas

Estado: implementación local, sin despliegue ni envío a Gmail. Fecha: 4 de diciembre de 2026.
Rama: `feature/APP-01b-recuperar-contrasena`. Fase 4 pendiente.

## 1. Arquitectura y alcance

`POST /recuperaciones` valida el formato, aplica los límites de Fase 2 y añade una solicitud a una cola privada. No consulta si el correo existe, no crea un token y no abre una conexión SMTP durante la respuesta HTTP. Devuelve el mismo `202` para cualquier correo válido aceptado. Así los tiempos de autenticación o timeout de Gmail no dependen de la existencia de una cuenta en la respuesta pública.

El worker CLI `servidor/bin/procesar_recuperaciones.php` retira solicitudes y llama a `Recuperacion::procesarSolicitud()`. Este método reutiliza la generación de tokens de Fase 2. Solo para una cuenta existente crea un token, guarda su hash, prepara HTML/texto y llama al emisor inyectado. La cola contiene exclusivamente correo normalizado y fecha de entrada; nunca contiene tokens ni contraseñas.

`CorreoRecuperacionSmtp` configura PHPMailer. `CorreoRecuperacionPrueba` conserva el emisor de artefactos privados. La URL procede de configuración privada, nunca de `Host`. El token sigue en `#token=...`: la futura página lo enviará mediante POST. Esa página todavía no existe y los enlaces de ejemplo NO constituyen un flujo web funcional.

No se cambia el esquema SQL. Se conserva `token.tipo = recuperar`, hash SHA-256, token aleatorio de 32 bytes, uso único, bloqueo concurrente, política de contraseña por rol y revocación de sesiones. `Recuperacion::DURACION_TOKEN_MS` mantiene 60 minutos y alimenta tanto la caducidad SQL como la plantilla del correo. La espera en cola no consume ese periodo.

### Decisión de cola y límites operativos

- Almacenamiento local fuera de todos los directorios públicos; no requiere Redis, otra tabla ni otra dependencia.
- Máximo 200 solicitudes pendientes; solicitudes de 15 minutos o más se descartan. Cola llena o almacenamiento fallido produce un error genérico, independiente de si existe el correo.
- Un worker por directorio, con `flock`; cada ejecución procesa hasta 10 trabajos. Los límites de Fase 2 se aplican al entrar, no otra vez al ejecutar.
- Entrega como máximo una vez: el trabajo se retira antes de enviarlo. Si PHP termina inesperadamente, puede perderse una solicitud. El usuario podrá solicitar otra respetando los límites. No hay reintento automático que pueda duplicar correos.
- Un envío fallido revoca solo el token recién creado. Conserva contraseña, sesiones y otros enlaces anteriores. Si Gmail aceptó el mensaje pero se perdió la confirmación, podría llegar un enlace ya revocado: se deberá solicitar otro.
- Un crash después de crear el token puede dejar un hash sin correo enviado; caduca normalmente. Ningún token original queda en la cola.
- Restablecer revoca los tokens ya emitidos; no cancela solicitudes que todavía estén en cola y puedan generar un enlace posteriormente. Para terminar una prueba sin nuevos envíos, desactivar el worker y vaciar sus solicitudes pendientes según el apartado 11.
- El timeout es de conexión/lectura/comando, no un plazo absoluto para toda la operación. PHPMailer puede ampliar el plazo de la confirmación de DATA. Un lote completo puede tardar varios minutos; el bloqueo evita workers solapados.
- Los archivos de cola contienen correos: protegerlos como datos personales, no incluirlos en copias públicas ni conservarlos después de las pruebas.
- Esta solución está diseñada para un solo servidor y disco local. NFS, varios hosts o gran volumen requieren revisar coordinación, almacenamiento y cuotas.
- La separación de SMTP evita el canal temporal obvio; no constituye una auditoría estadística completa de todos los canales laterales.

## 2. Dependencias y versiones

`servidor/composer.json` declara PHP >= 8.2, OpenSSL, mbstring y PDO. El entorno de MariaDB también necesita `pdo_mysql`. El PHP de CLI/planificador y el PHP de la web deben ser compatibles. La prueba local usa PHP 8.2.12.

Se utiliza **PHPMailer 7.3.0**, fijado por `servidor/composer.lock`; única biblioteca instalada. Composer resolvió la restricción `^7.0`. No se añade OAuth, framework ni biblioteca de colas. La contraseña de aplicación se configurará manualmente más adelante. PHPMailer prepara MIME multipart y SMTP autenticado con STARTTLS; evita implementar un cliente SMTP propio.

Instalación reproducible, desde el directorio que contiene `composer.json`:

```sh
composer install --no-dev --no-plugins --no-scripts --prefer-dist --optimize-autoloader
composer check-platform-reqs --no-dev
composer audit
```

Conservar el lock; no ejecutar `update` en el servidor ni borrar el lock para resolver un error. No usar `--ignore-platform-reqs`. `vendor/` no se versiona, pero sí se debe desplegar. La herramienta descargada para desarrollo está en `servidor/.tools/`, ignorada por Git; no se sube a Plesk.

## 3. Correo y seguridad de SMTP

Asunto: **Restablece tu contraseña de Respira**.

> Hola,
>
> Hemos recibido una solicitud para restablecer la contraseña de tu cuenta de Respira.
>
> Pulsa el siguiente enlace para establecer una nueva contraseña.
>
> [Restablecer contraseña — enlace de ejemplo, no operativo]
>
> Este enlace caduca en 60 minutos y solo puede utilizarse una vez.
>
> Si no has solicitado este cambio, puedes ignorar este correo. Tu contraseña actual seguirá siendo válida.
>
> Un saludo,
>
> El equipo de Respira · Nodia

La plantilla usa el primario `#0A6C74`, tinta `#12282B`, fondo `#EEF4F4` y superficie blanca de Respira. HTML de ancho flexible, botón y enlace alternativo, fuentes del sistema y texto plano. No incluye imágenes, píxeles de seguimiento ni recursos externos. El contenido dinámico se escapa en HTML.

Configuración prevista: `smtp.gmail.com`, puerto `587`, `starttls`, remitente y usuario `nodiarespira@gmail.com`, nombre `Respira · Nodia`. Este proyecto exige que remitente y usuario SMTP coincidan. No se admiten SMTP sin cifrar ni certificados autofirmados. La verificación de certificado y de nombre permanece activada. `SMTPDebug = 0`; nunca registrar `ErrorInfo`, diálogo SMTP, cuerpos, enlaces, tokens o contraseñas.

Timeout predeterminado: 10 segundos por operación, configurable de 1 a 30. Autenticación rechazada, desconexión y timeout devuelven `false` al servicio, que revoca el nuevo token. El worker solo informa contadores de procesadas/fallos/descartadas. No hay fallback a `mail()` ni a un transporte inseguro.

## 4. Configuración privada y apagado por defecto

Ejemplo versionable: `servidor/config/recuperacion.example.php`. Solo contiene valores ficticios/vacíos y `activa = false`. Copiarlo manualmente **fuera de httpdocs** como `recuperacion.config.php` y rellenar la copia privada. Nunca editar el ejemplo con secretos.

Claves: `activa`, `modo` (`prueba`/`smtp`), `publico` (document root real), `url`, `limites_dir`, `cola_dir`, `prueba_dir`, `bd` y `smtp`. El bloque `bd` reutiliza los nombres `host`, `bd`, `usuario`, `clave`, `prefijo` del proyecto. `smtp` contiene `host`, `puerto`, `cifrado`, `usuario`, `clave`, `remitente`, `nombre`, `timeout`.

- `RESPIRA_RECUPERACION_CONFIG`: ruta absoluta del archivo privado.
- `RESPIRA_RECUPERACION_ACTIVA=0`: interruptor de emergencia tanto para API como worker.
- Sin archivo configurado o con `activa=false`: `503`, sin envío. La variable ACTIVA no fuerza la activación de un archivo desactivado.
- Configuración incompleta: API `503` genérico; worker termina con error genérico. Directorios privados y URL HTTPS son obligatorios.
- El modo `prueba` escribe mensajes privados que contienen enlaces de prueba; no son logs de producción. Utilizar solo cuentas/datos de prueba y eliminarlos al finalizar. Nunca mantener ese modo expuesto a usuarios reales.
- Las variables antiguas `RESPIRA_DSN`, `RESPIRA_RECUPERACION_MODO=prueba`, `RESPIRA_RECUPERACION_PRUEBA_DIR`, `RESPIRA_RECUPERACION_URL` siguen disponibles exclusivamente para las pruebas locales de Fase 2; no constituyen la configuración de despliegue.

## 5. Comprobaciones previas en Gmail y Plesk

No se ha comprobado ni accedido al alojamiento universitario. Los siguientes pasos son para una intervención manual posterior.

1. En Gmail, comprobar que el equipo controla `nodiarespira@gmail.com`. Activar verificación en dos pasos. Comprobar si aparece **Contraseñas de aplicaciones**. Algunas políticas de organización, Advanced Protection o configuraciones de llaves impiden usarla. Si no está disponible, detener la configuración y consultar al administrador; OAuth requiere otra implementación, no está incluido aquí.
2. Solo cuando vaya a probarse SMTP, crear una contraseña de aplicación identificada para Respira en el entorno personal. Guardarla directamente en la configuración privada. No compartirla por chat, Git, capturas ni comandos que queden en el historial. No utilizar la contraseña habitual de Gmail.
3. En Plesk, seleccionar `bxiang.upv.edu.es` y comprobar **Configuración de PHP**: versión >= 8.2, extensiones OpenSSL, mbstring, PDO/pdo_mysql, CA confiables y funciones necesarias para archivos y `flock`. Confirmar también el PHP del planificador.
4. Comprobar si están disponibles **PHP Composer**, **Acceso SSH**, **Tareas programadas**, **Bases de datos**, phpMyAdmin y directorios privados fuera de `httpdocs`. `open_basedir` debe permitir las rutas privadas necesarias; no desactivarlo globalmente.
5. Preguntar al alojamiento si permite DNS y conexiones salientes a `smtp.gmail.com:587`. No asumir que tener PHP o Composer implica permiso SMTP.
6. Confirmar con el equipo el riesgo de las mediciones descrito al final antes de cualquier activación compartida.

## 6. Base de datos aislada y phpMyAdmin

1. En Plesk → Bases de datos → Añadir base de datos, crear una nueva, por ejemplo `bxiang_sprint3_recuperacion` (el nombre final puede llevar prefijo impuesto por Plesk). **No elegir `bxiang_sprint2` ni ninguna BD de Aaron.**
2. Crear un usuario exclusivo para esa BD, con acceso local y permisos necesarios solo en ella. Registrar el host/nombre/usuario reales en la copia privada, nunca en el repositorio.
3. Abrir phpMyAdmin desde esa nueva BD y comprobar visualmente que está vacía y que el nombre corresponde a Sprint 3.
4. Preparar una copia temporal de importación con `SET NAMES utf8mb4;`, `SET time_zone = '+00:00';` y las secciones delimitadas por `@@TABLAS:INICIO/FIN` y `@@BASE:INICIO/FIN` de `servidor/bd/esquema.sql`. No modificar el esquema versionado. No copiar los DROP iniciales ni `@@DEMO`, que incluye cuentas de demostración. Importar únicamente en la nueva BD vacía.
5. Comprobar tablas InnoDB, claves foráneas y `token` con `token_hash`, `usuario_id`, `tipo` incluyendo `recuperar` y `caduca`. No hace falta ninguna migración de Fase 3.
6. Para la prueba controlada, crear una cuenta ficticia en `usuario` con ID único válido, rol `vecino`, nombre de prueba, el correo receptor expresamente autorizado, `alta` en UTC y `clave_hash` generado con `password_hash()` en un PHP privado/local. No guardar la contraseña en texto plano ni usar funciones SQL MD5/SHA para contraseñas. No reutilizar contraseñas personales ni las cuentas de demostración.
7. El usuario de aplicación necesita SELECT/INSERT/UPDATE/DELETE en las tablas utilizadas. Las operaciones de importación requieren permisos de creación; no conceder acceso a otras bases.

No se ha importado SQL ni creado una base real durante esta fase.

## 7. Directorios y archivos que se subirán posteriormente

Estructura propuesta (las rutas físicas reales las muestra Plesk; no confundirlas con URLs):

```text
<raíz de la suscripción>/
  private/respira-sprint3/
    app/                         contenido necesario de servidor/
      api/index.php
      api/recuperacion.php
      logica/                    todos los PHP, por sus require_once existentes
      bin/procesar_recuperaciones.php
      composer.json
      composer.lock
      vendor/                    generado desde el lock
    recuperacion.config.php      configuración privada real
    ejecutar-cola.php            wrapper privado del planificador
    limites/
    cola/
    mensajes-prueba/
  httpdocs/respira-sprint3/
    api/index.php                pequeño punto de entrada, sin secretos
    restablecer.html             NO crear todavía; corresponde a Fase 4
```

No subir `.git`, `.tools`, `tests`, bases SQLite, mensajes de pruebas locales, configuración Android/Web, backups ni el ejemplo con valores reales. Los SQL se importan desde el equipo, no necesitan estar en el directorio público. Mantener el despliegue anterior `/respira/` intacto.

Crear los directorios privados manualmente. Preferir permisos `0700` para directorios y `0600` para configuración y datos, pertenecientes al usuario que ejecuta PHP web y el worker. Si los usuarios difieren, pedir al administrador un grupo/ACL limitado; no usar `0777`. En Windows revisar ACL: `chmod` no sustituye permisos NTFS.

El punto público puede limitarse a las rutas de recuperación y cargar el código privado. Adaptar **las rutas ficticias** de este ejemplo al servidor:

```php
<?php
$ruta = parse_url($_SERVER['REQUEST_URI'] ?? '', PHP_URL_PATH);
$ruta = isset($_GET['ruta']) ? $_GET['ruta'] : substr($ruta, strpos($ruta, 'index.php') + strlen('index.php'));
if (!in_array($ruta, ['/recuperaciones', '/recuperaciones/validar', '/recuperaciones/restablecer'], true)) {
    http_response_code(404);
    exit;
}
putenv('RESPIRA_RECUPERACION_CONFIG=/ruta/privada/respira-sprint3/recuperacion.config.php');
require '/ruta/privada/respira-sprint3/app/api/index.php';
```

Este punto de entrada es solo para recuperación; no conecta el resto de la app ni necesita cargar el antiguo `api/config.php`. Las credenciales MariaDB quedan en la nueva configuración privada. Si el proveedor permite definir variables de entorno para PHP, usar ese mecanismo en vez de `putenv`. La ruta del archivo no es una credencial. No introducir contraseñas en ese wrapper público.

Verificar por navegador que las rutas privadas, `vendor/`, configuración y pruebas no son accesibles. Mantener la recuperación desactivada durante estas comprobaciones.

## 8. Composer con o sin SSH

- **SSH disponible:** ejecutar los comandos del apartado 2 en `private/respira-sprint3/app`, con el binario PHP de Plesk correspondiente a la web, no necesariamente el `php` predeterminado del sistema. El proveedor debe indicar su ruta. No ejecutar como root.
- **Extensión PHP Composer disponible:** seleccionar el proyecto y ejecutar Install desde el lock. La extensión puede no permitir proyectos fuera del document root. Si ocurre, no mover secretos al directorio público: utilizar instalación local y subida de `vendor/`.
- **Sin Composer ni SSH:** ejecutar `composer install` en un equipo local con una versión de PHP compatible con el destino y subir `vendor/` completo, junto con JSON/lock. PHPMailer no necesita compilar binarios. Comprobar en Plesk extensiones y versión; no omitir la comprobación de plataforma. No subir `.tools/composer-home` ni cachés.
- **PHP/extensiones insuficientes:** solicitar al proveedor un PHP compatible. No eludir requisitos ni desactivar TLS para conseguir que instale.

## 9. Planificador y comprobación sin enviar correos

Crear primero un wrapper **privado** `ejecutar-cola.php`:

```php
<?php
putenv('RESPIRA_RECUPERACION_CONFIG=/ruta/privada/respira-sprint3/recuperacion.config.php');
require '/ruta/privada/respira-sprint3/app/bin/procesar_recuperaciones.php';
```

En Plesk → Sitios web y dominios → Tareas programadas → Añadir tarea, elegir **Ejecutar un script PHP**, seleccionar ese wrapper privado y la versión de PHP compatible. Configurar, por ejemplo, cada minuto. El worker exige PHP CLI: no usar «Obtener una URL» ni crear un endpoint público para ejecutarlo. Comprobar que la tarea puede acceder a la BD y directorios privados. Los entornos chroot pueden necesitar rutas relativas a la suscripción.

Con `activa=false`, «Ejecutar ahora» solo debe indicar recuperación desactivada. Posteriormente, en un entorno restringido a ti y con datos ficticios, configurar `modo=prueba` y activar temporalmente: pedir recuperación, ejecutar el worker y revisar el archivo privado HTML/texto. No mostrar el enlace completo en logs ni compartirlo. Eliminar estos mensajes al finalizar. La página de destino seguirá pendiente de Fase 4.

Si no hay tareas programadas ni ejecución privada de PHP, solicitar al proveedor esa capacidad. Puede hacerse una prueba manual del worker si existe CLI, pero no habrá envío automático. No sustituirlo por SMTP síncrono expuesto ni por un cron público sin autenticación.

## 10. Conectividad y envío real controlado: solo después de autorización

Antes de enviar: verificar certificados/CA y conectividad. Con SSH y OpenSSL disponibles, se puede comprobar únicamente la negociación TLS:

```sh
openssl s_client -starttls smtp -connect smtp.gmail.com:587 -servername smtp.gmail.com -verify_hostname smtp.gmail.com -verify_return_error
```

No introducir AUTH, contraseñas, destinatarios ni DATA en esa sesión. Sin SSH, solicitar esta comprobación al administrador o mediante una herramienta privada autorizada. Si el puerto está bloqueado, pedir que habiliten la salida o acordar otro proveedor con el equipo; no cambiar a SMTP sin cifrar. El adaptador actual exige 587/STARTTLS y no se cambia a 465 automáticamente.

Para un envío posterior expresamente autorizado:

1. Restringir el endpoint de pruebas a tu acceso (controles de hosting) y elegir una sola dirección receptora que hayas autorizado. No usar cuentas del equipo sin permiso.
2. Verificar que la cuenta ficticia de la BD aislada usa exactamente ese correo y que no hay trabajos de pruebas anteriores en la cola.
3. En la copia privada, poner `modo=smtp`, host `smtp.gmail.com`, puerto `587`, `cifrado=starttls`, usuario/remitente `nodiarespira@gmail.com`, nombre `Respira · Nodia` y la contraseña de aplicación guardada manualmente. Mantener `activa=false` hasta el momento de la prueba.
4. Reservar la URL `https://bxiang.upv.edu.es/respira-sprint3/restablecer.html` solo si será la URL autorizada de Fase 4. Ahora puede no existir; la prueba evalúa recepción y enlace, no un cambio de contraseña vía web.
5. Activar temporalmente, hacer UNA petición POST con JSON `email` a `https://bxiang.upv.edu.es/respira-sprint3/api/index.php/recuperaciones`, ejecutar el worker privado y comprobar recepción del correo. `202` significa aceptación en cola, no entrega. Revisar también Spam.
6. Verificar remitente, asunto, HTML/texto y dominio HTTPS del enlace sin publicar su token. Abrir el enlace no debe consumirlo. No afirmar que la página funciona hasta Fase 4.
7. Si falla, revisar los contadores, permisos, configuración, CA y política de Gmail de forma privada. No activar SMTPDebug ni imprimir ErrorInfo o el archivo de configuración. No reintentar en bucle.
8. Desactivar inmediatamente y limpiar los artefactos de esa prueba. La prueba real de Gmail no se ha ejecutado durante esta fase.

## 11. Desactivar y restaurar sin afectar otros entornos

1. Poner `activa=false` en la copia privada o `RESPIRA_RECUPERACION_ACTIVA=0` tanto en web como en el wrapper del worker; desactivar la tarea programada.
2. El interruptor evita nuevas ejecuciones, pero no interrumpe una conexión SMTP ya en marcha. Esperar a que termine el worker antes de limpiar. Revocar la contraseña de aplicación si se requiere cortar futuras conexiones.
3. Retirar únicamente los archivos `solicitud-*.json` y mensajes de prueba del directorio privado de ESTE despliegue. No borrar archivos de bloqueo mientras exista un proceso activo. No tocar `/respira/`, `bxiang_sprint2` ni BD compartidas.
4. Si necesitas invalidar enlaces emitidos, hacerlo manualmente solo en la BD de prueba verificada, para las cuentas de prueba y `tipo=recuperar`; no basta con borrar la cola. Nunca ejecutar una limpieza sobre la BD de Aaron.
5. Restaurar configuración/código propios desde una copia segura manteniendo la activación apagada. Revisar BD, tareas, permisos y dependencias antes de reactivar. No restaurar un backup que reintroduzca tokens de prueba antiguos.
6. Limpiar o revocar credenciales temporales de Gmail al acabar; conservar el ejemplo versionado vacío. No es necesario alterar las ramas ni el despliegue de compañeros.

## 12. Pruebas y verificaciones pendientes

Los tests locales usan exclusivamente SQLite aislada, cuentas ficticias, archivos privados temporales y HTTP loopback. `CorreoRecuperacionTest.php` utiliza PHPMailer real para construir MIME, pero sustituye `send()`: fallos de autenticación/conexión/timeout son inyectados. Esto NO prueba una conexión TLS real ni entrega a Gmail. `RecuperacionColaApiTest.php` ejecuta HTTP y el worker CLI reales con emisor de archivos de prueba. No se ha usado un servidor SMTP local ni enviado correo real.

Ejemplo de ejecución local con el PHP existente de XAMPP, sin leer su php.ini:

```powershell
& C:\xampp\php\php.exe -n -d extension_dir=C:\xampp\php\ext -d extension=pdo_sqlite -d extension=mbstring -d extension=openssl servidor/tests/CorreoRecuperacionTest.php
& C:\xampp\php\php.exe -n -d extension_dir=C:\xampp\php\ext -d extension=pdo_sqlite -d extension=mbstring -d extension=openssl servidor/tests/RecuperacionColaApiTest.php
```

También deben seguir pasando los ocho suites de Fase 2 (112 casos). Los nuevos tests cubren contenido y MIME, TLS configurado, secretos ausentes del resultado, errores de transporte, conservación de contraseña/sesión, revocación del enlace nuevo, cola acotada/caducidad, bloqueo de worker, configuración privada, desactivación y flujo HTTP/CLI.

Resultados ejecutados el 4 de diciembre de 2026:

| Suite | Resultado |
| --- | --- |
| CuentasTest | 13/13 |
| ApiTest | 24/24 |
| RecuperacionTest (incluye cuatro escenarios multiproceso) | 18/18 |
| RecuperacionApiTest | 5/5 |
| LogicaTest | 19/19 |
| PuntosTest | 12/12 |
| ComunidadFlotaTest | 15/15 |
| SimuladorTest | 6/6 |
| CorreoRecuperacionTest | 10/10 |
| RecuperacionColaApiTest | 3/3 |
| **Total** | **125/125** |

Composer validó JSON/lock y los requisitos de plataforma locales. `validate` avisa que el proyecto raíz no declara una licencia: debe decidirlo el equipo, no se ha inventado una licencia. La auditoría ejecutada al instalar no encontró avisos de vulnerabilidad para la dependencia fijada. Esto no sustituye futuras auditorías ni comprobar `pdo_mysql` en el destino.

Pendiente: repetir en MariaDB aislada los bloqueos InnoDB, dos resets simultáneos, login/reset en ambos órdenes, rollback y claves foráneas. SQLite serializa escrituras y no reproduce todos esos comportamientos. Pendientes también conectividad universitaria, certificado/TLS real, SMTP AUTH, entrega/Spam y renderizado en Gmail/Outlook/móvil. Los mensajes HTML se han comprobado por contenido/MIME, no en esos clientes.

## 13. Coordinación con Aaron y Fase 4

Se conserva el riesgo comprobado en Fase 2: `/mediciones` acepta una sesión revocada como ausencia de usuario y puede guardar `portador_id=null` con respuesta `201`. `EnvioMediciones` puede confirmar la entrega local y perderse la atribución para puntos. No se ha modificado ningún componente de sensores/BLE, préstamos o puntos. Coordinar con Aaron antes de activar la recuperación compartida.

La nueva configuración es exclusiva de recuperación. No cambia la configuración habitual de otras rutas. La limpieza de sesiones por usuario y el bloqueo de login son los cambios previos de Fase 2, que siguen pendientes de integrar con el equipo. La cola y su planificador constituyen un nuevo requisito operativo que debe revisar quien mantiene Plesk.

Fase 4: página HTTPS definitiva que lea el fragmento, valide por POST sin consumir y permita restablecer; eliminación del token del historial del navegador cuando corresponda; integración Android y habilitación del botón; pruebas end-to-end y manejo de sesión revocada coordinado. No se modifica `local.properties`, `LoginActivity`, `CuentaActivity` ni el botón en esta fase.

## Fuentes oficiales consultadas

- [PHPMailer: instalación y características](https://github.com/PHPMailer/PHPMailer).
- [Composer: install desde lock y opciones](https://getcomposer.org/doc/03-cli.md#install-i).
- [Google: contraseñas de aplicación y restricciones](https://support.google.com/accounts/answer/185833?hl=es).
- [Gmail: SMTP, puertos y TLS](https://developers.google.com/workspace/gmail/imap/imap-smtp).
- [Plesk: instalar dependencias con Composer](https://support.plesk.com/hc/en-us/articles/12377342764823-How-to-install-PHP-dependencies-using-Composer-in-Plesk).
- [Plesk: tareas programadas, PHP y chroot](https://docs.plesk.com/en-US/obsidian/customer-guide/scheduling-tasks.65207/).
