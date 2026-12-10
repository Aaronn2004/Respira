# APP-01b · Fase 3.3: seguridad integrada de restablecimiento

Fecha: 6 de diciembre de 2026, Europe/Madrid. Trabajo exclusivamente local en `integration/APP-01b-correo`. No se ha iniciado Fase 4 ni Fase 5, publicado archivos, enviado correo real ni activado recuperación en producción.

## 1. Estado de Git y alcance

Estado inicial limpio, `HEAD=37f7d7ad25113c7600715ab9bae0718d72c02f0c`. Sus dos padres son `0b0500f5bb32d8b6c288fc98429c828952599419` y `20edc444a989c3cf7f232bdb4875d174e83102a2`: el merge manual de Fase 3.2 está confirmado y conserva ambos trabajos. Se ejecutó `git fetch origin`; `origin/arr` sigue en `20edc44`, sin nuevos commits.

Estado de entrega: misma rama y mismo HEAD, modificaciones locales sin commit ni staging nuevo. No se han creado ramas ni ejecutado merge, rebase, cherry-pick, push o publish. No se han leído configuraciones privadas ni credenciales reales. Las configuraciones de prueba contienen exclusivamente datos ficticios.

No cambian Android, Web, esquema SQL, migraciones, dependencias Composer, sensores, BLE, puntos ni la política de mediciones anónimas. Las tablas creadas durante las pruebas son fixtures dentro de bases nuevas y desechables, no migraciones del proyecto.

## 2. Arquitectura común

`servidor/logica/Restablecimiento.php` es el único consumidor de enlaces. Utiliza `Base`, `TransaccionAutenticacion` y la política existente `Cuentas::errorClave()`; no introduce interfaces o jerarquías adicionales.

1. `hashToken()` aplica un dominio fijado por el servicio del servidor.
2. `consultar()` comprueba formato, tipo, propósito, usuario y caducidad; devuelve datos internos.
3. `validar()` devuelve únicamente `valido=true`, sin consumir ni exponer datos personales.
4. `consumir()` realiza una lectura inicial, inicia la transacción, bloquea **usuario antes de token**, relee el token y su caducidad con lecturas actuales, valida la contraseña, actualiza con `password_hash()` y borra todos los tokens de ese usuario en la misma transacción.
5. Un error provoca rollback. SQLite utiliza `BEGIN IMMEDIATE`; MariaDB utiliza transacción InnoDB y `SELECT ... FOR UPDATE`, igual que el login.

`Cuentas::verEnlace()`, `validarEnlace()` y `usarEnlace()` delegan en este componente. `Recuperacion::validar()` y `restablecer()` también delegan, después de aplicar sus límites. Ya no hay dos implementaciones de actualización de contraseña/revocación. `TransaccionAutenticacion.php` y `LimiteRecuperacion.php` se revisaron y se reutilizan sin modificarlos.

Se mantienen diferencias intencionadas: alta rechaza la contraseña anterior y utiliza los errores legados 404/409/400; recuperación exige confirmación, conserva errores por campo y el error genérico de token. Ningún flujo abre una sesión al restablecer.

## 3. Propósitos y compatibilidad histórica

| Token | Hash persistido | Consumidor permitido |
|---|---|---|
| Alta nueva | SHA-256 de `respira:alta:v1` + byte NUL + token | Solo alta, usuario trabajador |
| Recuperación | SHA-256 de `respira:recuperacion:v1` + byte NUL + token | Solo recuperación, cinco roles |
| Alta histórica | SHA-256 del token, formato anterior | Compatibilidad acotada al consumidor de alta y trabajador |
| Sesión | Hash anterior, `tipo=app/web` | Nunca consumidor de enlaces |

El formato enviado al usuario continúa siendo 64 caracteres hexadecimales procedentes de 32 bytes aleatorios. No se modifica la tabla `token`. Los endpoints fijan el propósito mediante constantes; un campo `proposito` enviado por el cliente no cambia la selección. No se infiere propósito de la duración restante.

**Límite histórico no resuelto mediante suposiciones:** una fila antigua de recuperación de un trabajador puede ser indistinguible de una de alta. Se conserva exactamente el alcance de compatibilidad de Fase 3.2: no se invalidan masivamente enlaces históricos ni se amplían a otros roles. Todos pasan por el consumidor y los límites seguros. No se afirma que pueda certificarse la procedencia de esas filas; el inventario y cualquier política de transición necesitan aprobación del equipo. La recuperación sigue desactivada por defecto.

Los nuevos enlaces de alta usan ahora su propio dominio; **un servidor anterior a Fase 3.3 no sabe consumirlos**. Este cambio de almacenamiento, sin cambio del contrato externo ni del esquema, debe tenerse en cuenta antes de desplegar y al preparar rollback.

## 4. Contratos HTTP preparados para Fase 4

Se conservan los endpoints públicos existentes de recuperación, ya basados en POST/JSON. Para alta se añaden dos rutas explícitas. No se crea una ruta genérica que permita elegir libremente el propósito.

| Ruta | Entrada | Éxito | Observaciones |
|---|---|---|---|
| `POST /enlaces/validar` (nueva) | `{"token":"<token>"}` | 200 `{"valido":true}` | No consume ni devuelve perfil |
| `POST /enlaces/restablecer` (nueva) | `{"token":"<token>","clave":"<nueva>"}` | 200 `{"ok":true}` | Reglas de alta; confirmación de UI futura |
| `GET /enlaces/{token}` (legada) | Token en ruta | Estado y perfil legados | Conservada para Web actual; no publica hashes |
| `POST /enlaces/{token}` (legada) | `{"clave":"<nueva>"}` | 200 con email legado | Misma lógica de consumo que la ruta nueva |
| `POST /recuperaciones` | `{"email":"<correo>"}` | 202, mensaje genérico | No devuelve existencia de cuenta |
| `POST /recuperaciones/validar` | `{"token":"<token>"}` | 200 `{"valido":true}` | No consume |
| `POST /recuperaciones/restablecer` | Token, clave y confirmacion | 200 `{"ok":true}` | Reglas por rol y coincidencia de claves |

En rutas nuevas de alta: método distinto de POST => 405; campos no textuales => 400; token inválido/usado => 404; caducado => 409; clave inválida/anterior => 400; límite => 429; almacenamiento privado no disponible => 503. Recuperación mantiene sus contratos anteriores: token inválido/caducado => 400 genérico, falta de configuración/desactivación => 503.

Las tres rutas de alta comparten el mismo archivo `enlaces-limites.json`, claves de IP/token y presupuesto: 30 intentos/IP y 10/token por 15 minutos. Alternar GET legado, validación JSON y consumo JSON no reinicia intentos. Las rutas públicas de recuperación conservan su propio presupuesto compartido de validación/consumo, además del límite de solicitud por correo/IP. Un token no puede usar el otro propósito para consumir con otro presupuesto. Se utiliza `REMOTE_ADDR`, no un `X-Forwarded-For` arbitrario.

**Privacidad pendiente:** los endpoints legados siguen exponiendo el token en la URL y el perfil en su respuesta para no romper Web. Los nuevos evitan ambos problemas. Esto no protege contra un servidor/proxy configurado para registrar cuerpos HTTP: se debe excluir esos cuerpos de logs. La adaptación y retirada gradual de las rutas legadas son Fase 4, no se han realizado.

## 5. Cola pendiente y cambios de contraseña

Antes se encolaban únicamente email y fecha, sin información capaz de distinguir una solicitud anterior a un cambio de contraseña. El worker podía emitir un enlace nuevo después de ese cambio.

Ahora `solicitar()` realiza una consulta de usuario para todo correo válido y guarda una huella SHA-256 de ID y `clave_hash` en el campo privado `version` del archivo de cola existente. Para una cuenta inexistente guarda una huella aleatoria del mismo formato. No almacena la contraseña, el `clave_hash`, ni el token en la cola. No se crean tablas, columnas ni un almacén adicional.

El worker compara la huella bajo el bloqueo del usuario, antes de emitir. Si la contraseña cambió, no emite. También cubre un trabajo retirado del archivo antes del cambio y ejecutado después. Si el worker emite antes de que gane el cambio de contraseña, el consumo posterior revoca ese token junto con los demás. El correo podría llegar después, pero su enlace ya no sería válido; no es posible retirar una entrega ya aceptada por SMTP.

Cambios observables e intencionados:

- Hay una consulta de cuenta antes de encolar; ya no se afirma «sin consultar cuentas». Ambos casos reciben el mismo cuerpo/estado, realizan la consulta y encolan; no esperan a SMTP. No se afirma tiempo constante ni se ha hecho una auditoría estadística de tiempos.
- Las solicitudes históricas sin `version` se descartan; hay que solicitar de nuevo. Esto no invalida enlaces ya emitidos.
- Una cuenta creada después de una solicitud desconocida no recibe automáticamente el enlace antiguo.
- La contraseña anterior sigue siendo aceptable en recuperación voluntaria si cumple la política existente; incluso en ese caso `password_hash()` genera un hash nuevo, invalidando las huellas previas.
- Los trabajos obsoletos que se leen y verifican cuentan como procesados, aunque no se envíe correo. Los contadores no revelan identidades.

Se actualizó explícitamente la expectativa de la prueba de formato de cola: ahora incluye `version`. No se eliminó ni debilitó la comprobación de ausencia de envío/token antes del worker.

## 6. Funcionalidades conservadas y correo

Alta de Aaron: permisos de administrador, usuario/empleado, contraseña inicial y login inmediato, cambio voluntario, rechazo de la contraseña anterior, enlace de 48 horas, correo síncrono y `correo_enviado`. Un fallo de envío conserva la cuenta. No se rediseña Web ni su proceso de alta.

APP-01b: cinco roles, token de 60 minutos desde la emisión por el worker, respuesta genérica, límites por correo/IP/token, cola asíncrona, hashes y aleatoriedad, revocación atómica de sesiones, conservación de ID/perfil/roles y desactivación por defecto. Android permanece intacto y `Enviar enlace` deshabilitado.

SMTP no se rediseña: sigue una única dependencia PHPMailer **7.3.0** de Composer y un adaptador `CorreoRecuperacionSmtp`, con 587/STARTTLS y 465/SMTPS, validación de certificados, timeout y debug desactivado. Alta mantiene texto propio; recuperación mantiene HTML/texto propio. Los emisores son inyectables. El worker imprime contadores, no destinatarios/tokens/enlaces; los errores SMTP del adaptador no exponen `ErrorInfo`. No se ha verificado la configuración de logs del servidor real. El fallback legado de alta a `mail()` sigue existiendo, no se utilizó en las pruebas y no se afirma entrega ni cifrado a través de él.

## 7. Configuración y preparación de despliegue (no ejecutado)

### Requisitos para mantener alta de trabajadores

- PHP >=8.2, extensiones PDO MySQL, mbstring y OpenSSL; tablas de autenticación en InnoDB.
- Paquete completo y coherente de `api/`, `logica/` y `vendor/` generado desde `composer.lock`, incluyendo el nuevo `Restablecimiento.php`.
- Configuración existente de BD, URL Web canónica confiable y transporte de alta. No dejar la URL dependiente de Host en producción.
- Un directorio persistente de límites, previamente creado fuera de **todo** document root y escribible/legible por PHP. Configurarlo mediante `RESPIRA_ENLACES_LIMITES_DIR` o `enlaces_limites_dir` (la variable tiene prioridad). Todas las rutas de alta usan el mismo destino.
- Permisos privados (p. ej. 0700 para directorios y 0600 para archivos cuando el usuario del servicio sea propietario; ACL equivalente en Windows). No compartir escritura con usuarios no confiables.

No necesita activar recuperación, su cola ni un planificador para mantener el flujo de trabajadores. Sin directorio de límites válido continúa devolviendo 503, nunca se elimina la protección.

### Requisitos adicionales de recuperación pública

- Copia privada de `servidor/config/recuperacion.example.php`, fuera del document root, apuntada por `RESPIRA_RECUPERACION_CONFIG`.
- Rutas absolutas explícitas de límites y cola; para modo de prueba, también mensajes privados. `ConfiguracionRecuperacion::directorioPrivado()` resuelve la ruta real y comprueba que no cae dentro de las raíces públicas, y que es directorio accesible. Las rutas vacías o relativas se rechazan.
- URL HTTPS aprobada para la página futura y transporte/BD privados. El ejemplo permanece `activa=false`.
- Worker CLI `bin/procesar_recuperaciones.php`, ejecutado por un mecanismo aprobado. No se presupone SSH o cron en Plesk, ni se crea un endpoint HTTP para ejecutar el worker.
- Revisión previa de tokens históricos y riesgo de sensores por el equipo. Si no hay mecanismo seguro de worker o almacenamiento privado, mantener recuperación desactivada.

### Verificación antes de sustituir la versión desplegada

1. Preparar una copia de staging con base **nueva y exclusiva de pruebas**, emisores simulados y rutas privadas; no verificar creando trabajadores reales en la base compartida.
2. Revisar versiones de PHP, extensiones y permisos bajo la identidad del proceso Web y del worker. El preflight CLI no demuestra que esas identidades sean iguales.
3. Preparar dependencias en un equipo compatible con `composer install --no-dev` desde el lock; comprobar `composer validate --no-check-publish` y `composer check-platform-reqs --no-dev`. No requiere Composer en Plesk si el equipo aprueba subir el paquete completo.
4. Ejecutar el preflight proporcionado con rutas locales de staging, por ejemplo:

   ```text
   php servidor/bin/comprobar_seguridad.php --publico=/ruta/staging/httpdocs --limites=/ruta/staging/privado/limites
   php servidor/bin/comprobar_seguridad.php --publico=/ruta/staging/httpdocs --limites=/ruta/staging/privado/limites --cola=/ruta/staging/privado/cola
   ```

   No lee configuración privada ni conecta a BD/SMTP. Comprueba dependencias y crea/elimina un archivo temporal propio para verificar lectura, escritura y `flock`; no modifica contadores ni trabajos. No publicarlo como página. Si no existe acceso CLI autorizado, el equipo debe acordar una alternativa privada y verificar permisos; no omitir el requisito ni publicar diagnósticos con secretos.
5. Ejecutar los casos HTTP nuevos/legados, caducidad, límites y concurrencia con datos ficticios. Verificar que cambiar la ruta no permite superar límites y que recuperación desactivada da 503.
6. Confirmar con el equipo HTTPS, URL canónica, filtrado de logs, compatibilidad de enlaces y paquete de rollback. Solo después planificar un despliegue separado y autorizado. No se realizó ninguno durante esta fase.

### Desactivación y rollback

`RESPIRA_RECUPERACION_ACTIVA=0` desactiva tanto las rutas públicas como el worker mediante la configuración existente; `activa=false` en el archivo privado también mantiene desactivación. Verificar que las rutas de alta siguen funcionando con su almacenamiento independiente. No borrar sus contadores para solucionar un 503.

Para un rollback futuro: (1) desactivar recuperación y detener su programador; (2) conservar una copia privada de configuración, cola y límites sin publicarla; (3) restaurar un paquete completo **con lector compatible con ambos hashes de alta**; (4) verificar login, alta, enlaces históricos/nuevos y 503 de recuperación en staging; (5) mantener la cola detenida hasta revisar su compatibilidad.

**No restaurar ciegamente `37f7d7a` después de emitir enlaces nuevos de alta:** ese código solo lee el hash antiguo. La política de rollback debe conservar el lector compatible o acordar el tratamiento de los enlaces con el equipo; no se puede convertir un hash almacenado a otro sin el token original. Asimismo, un worker de Fase 3.2 ignoraría la nueva huella y no debe procesar la cola nueva tras el rollback. Si no hay paquete compatible y política aprobada, no autorizar despliegue. No hay migración SQL que revertir, y no se deben restaurar contraseñas o sesiones antiguas de una copia de BD para deshacer cambios de código.

## 8. Archivos modificados y creados

| Archivo | Motivo |
|---|---|
| `servidor/logica/Restablecimiento.php` (nuevo) | Propósitos, consulta, validación y consumo transaccional comunes |
| `servidor/logica/Cuentas.php` | Delegación del flujo legado y hash con dominio para nuevas altas |
| `servidor/logica/Recuperacion.php` | Delegación, mensaje compartido, huella de cola y comprobación bajo bloqueo |
| `servidor/logica/ColaRecuperacion.php` | Transporta versión; descarta trabajos históricos sin metadatos |
| `servidor/logica/ConfiguracionRecuperacion.php` | Comprobación única de directorios privados, rutas absolutas explícitas |
| `servidor/api/index.php` | Dos endpoints POST de alta, sin token en ruta ni perfil en respuesta |
| `servidor/api/enlaces.php` | Guardián compartido para rutas equivalentes y validación privada reutilizada |
| `servidor/api/config.example.php` | Documenta el mismo almacén para todas las rutas de alta |
| `servidor/config/recuperacion.example.php` | Formato de cola y alternativa SMTPS; sigue desactivado |
| `servidor/bin/comprobar_seguridad.php` (nuevo) | Preflight CLI sin credenciales, BD ni SMTP |
| `servidor/tests/CuentasTest.php` | Comprueba el hash realmente emitido por alta |
| `servidor/tests/CorreoRecuperacionTest.php` | Expectativa explícita de versión privada en cola |
| `servidor/tests/SeguridadIntegradaTest.php` (nuevo) | HTTP, propósitos, límites cruzados, cola obsoleta, directorios y preflight |
| `servidor/tests/proceso_prueba.php` | Propaga pdo_mysql a procesos de prueba si está cargado |
| `servidor/tests/recuperacion_concurrencia.php` | Reutiliza carreras para SQLite/MariaDB y añade hashes nuevos de alta |
| `servidor/tests/recuperacion_worker.php` | Conexiones de prueba MariaDB protegidas, manteniendo SQLite |
| `servidor/tests/mariadb_entorno.php` (nuevo) | Rechaza DSN no local/no QA y verifica datadir propio antes de mutar |
| `servidor/tests/MariaDBSeguridadTest.php` (nuevo) | Fixtures InnoDB, 12 carreras, dos rollbacks y comprobación del motor |
| `servidor/tests/mariadb_aislada.ps1` (nuevo) | Instancia temporal desde cero, puerto loopback aleatorio y parada del proceso propio |
| `doc/sprint3/APP-01b_seguridad_integrada.md` (nuevo) | Este informe |

## 9. Pruebas ejecutadas en esta fase

PHP local 8.2.12 con `-n` y extensiones explícitas; no se carga php.ini privado. Se han vuelto a ejecutar todos los suites de Fase 3.2. Los casos existentes se conservan; se amplía el conjunto.

| Suite | Resultado |
|---|---:|
| CuentasTest | 14/14 |
| ApiTest | 24/24 |
| RecuperacionTest | 31/31 |
| RecuperacionApiTest | 10/10 |
| CorreoRecuperacionTest | 11/11 |
| RecuperacionColaApiTest | 3/3 |
| SeguridadIntegradaTest | 9/9 |
| LogicaTest | 19/19 |
| PuntosTest | 12/12 |
| ComunidadFlotaTest | 15/15 |
| SimuladorTest | 6/6 |
| **SQLite, HTTP local, correo simulado y configuración** | **154/154** |
| **MariaDBSeguridadTest, instancia exclusiva InnoDB** | **15/15** |

Ejemplo reproducible de suite local (rutas del equipo de desarrollo):

```text
C:/xampp/php/php.exe -n -d extension_dir=C:/xampp/php/ext -d extension=pdo_sqlite -d extension=pdo_mysql -d extension=mbstring -d extension=openssl servidor/tests/SeguridadIntegradaTest.php
powershell.exe -NoProfile -ExecutionPolicy Bypass -File servidor/tests/mariadb_aislada.ps1
```

`ExecutionPolicy Bypass` solo afecta a ese proceso de pruebas, no cambia la política global. El runner permite ajustar las rutas de binarios por parámetros. No instala servicios. Crea un datadir nuevo en TEMP con prefijo `respira-app01b-mariadb-`, inicia MariaDB con `--no-defaults`, loopback y puerto efímero, utiliza credenciales exclusivamente ficticias y verifica `@@datadir` antes de crear la base aleatoria `respira_qa_*`. No usa la base XAMPP existente ni `config.php`. Solo extrae sentencias CREATE TABLE para fixtures; no ejecuta `esquema.sql` completo ni migraciones. Elimina la base creada al terminar y detiene únicamente su propio proceso; retiene el directorio temporal para diagnóstico.

MariaDB ejecutada: **10.4.32**, tablas InnoDB y aislamiento **REPEATABLE-READ**. Las carreras usan dos procesos PHP y conexiones independientes con barreras dentro de la transacción: mismo token, tokens diferentes, login antes/después, alta frente a recuperación y al contrario, enlaces históricos y hashes nuevos de alta. Ambas pruebas de rollback inyectan un trigger de error en la base temporal, comprueban que contraseña/sesión/token se conservan y retiran el trigger. La primera tentativa de arranque dentro del sandbox terminó anticipadamente; el reintento autorizado en otra instancia nueva completó los 15 casos y se detuvo correctamente. **No se ha verificado MariaDB 10.11, MySQL 8 ni Plesk.**

Correo: se construye MIME con PHPMailer real pero `send()` está sustituido; sin conexiones a Gmail/SMTP. Continúan pasando las pruebas de TLS, 465/587, fallos de transporte y plantillas. Composer validate y check-platform-reqs correctos; persiste el aviso anterior de licencia del proyecto no declarada. No se actualizan paquetes ni se afirma una nueva auditoría remota de vulnerabilidades.

Android: nueva copia de archivos versionados en `android/build/app01b-seguridad-qa/project`, sin copiar ni crear `local.properties`. Solo en esa copia se sustituye la URL por defecto por `http://127.0.0.1:9`; Maps vacío y homes aislados. Compilación offline: `assembleDebug`, `testDebugUnitTest` y `compileDebugAndroidTestJavaWithJavac` correctos; **32 tests, 0 fallos/errores/omitidos**. Log ignorado: `android/build/app01b-seguridad-qa/build.log`. No se ejecutan pruebas instrumentadas en dispositivo ni se conecta Android al servidor.

Revisión final correcta: sintaxis de **18/18 archivos PHP**, `git diff --check` y comprobación de whitespace de todos los archivos nuevos mediante `git diff --no-index --check`. Android/Web/SQL/Composer no tienen cambios; HEAD y ramas originales conservan sus referencias. Un fallo inicial de una fixture nueva por omitir el argumento `cliente` de login se corrigió en el test, sin cambiar el contrato de producción.

## 10. Riesgos y decisiones pendientes

1. Históricos indistinguibles, paquete de rollback compatible y futura retirada del contrato legado: necesitan acuerdo del equipo.
2. Acceso privado, permisos reales de PHP-FPM, SMTP, HTTPS y ejecución de la cola: no verificados en Plesk. El preflight no sustituye pruebas de entrega ni de configuración Web.
3. Los archivos de límites y cola siguen siendo de un solo host. Un despliegue distribuido requiere coordinación; no implementada aquí.
4. La huella de cola es metadato sensible privado y debe recibir la misma protección que la cola. No es una contraseña ni se devuelve al cliente. La respuesta genérica no equivale a una prueba de indistinguibilidad temporal absoluta.
5. Se conserva el riesgo de mediciones tras revocación: tanto alta como recuperación invalidan sesiones, pero `/mediciones` puede aceptar después la petición como anónima y guardar `portador_id=null`, afectando asociación y puntos. La prueba existente lo sigue documentando; no se modifica esa política.
6. Para discutir con Aaron: responder 401 cuando se presenta explícitamente una sesión inválida y reservar anonimato a peticiones sin token; conservar en Android los envíos pendientes y pedir reautenticación; definir cómo atribuir mediciones offline sin aceptar una identidad arbitraria del cliente. Ninguna propuesta se implementa en esta fase.
7. El cambio inicial obligatorio sigue pendiente y no se impone. La recuperación pública debe continuar desactivada hasta revisar sensores y compatibilidad.

## 11. Plan propuesto de Fase 4, pendiente de autorización

1. Acordar contratos, política histórica/rollback y tratamiento de sensores. Preparar staging privado con datos ficticios y correo simulado.
2. Adaptar la página Web para leer el fragmento del enlace, mantener el token fuera de rutas HTTP y usar las rutas JSON adecuadas al flujo. Evitar almacenamiento persistente del token, logs de cuerpo y recursos externos que puedan exponerlo. Manejar 400/404/409/429/503 sin mostrar perfiles innecesarios.
3. Conectar Android únicamente a la solicitud genérica, conservar estados de espera/reintento y habilitar `Enviar enlace` solo cuando el entorno seguro y el contrato estén aprobados.
4. Ejecutar pruebas de aceptación completas en staging, regresión de alta y ensayos con el motor MariaDB objetivo. Verificar expiración, un solo uso, correo, reautenticación y conservación de envíos pendientes según la política acordada.
5. Planificar despliegue, activación y rollback como tarea posterior explícitamente autorizada. Mantener el endpoint legado hasta completar la transición aprobada.

La Fase 3.3 termina aquí. No se ha empezado ninguna adaptación de interfaz.
