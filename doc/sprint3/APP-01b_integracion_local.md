# APP-01b · Fase 3.2: integración local del correo

Fecha: 4 de diciembre de 2026 (Europe/Madrid). Rama: `integration/APP-01b-correo`.
Estado: integración local preparada para revisión, **sin commit, push ni despliegue**.
No se han iniciado Fase 3.3 ni Fase 4.

## Origen y alcance

- Base propia: `feature/APP-01b-recuperar-contrasena`, `0b0500f5bb32d8b6c288fc98429c828952599419`.
- Integración de Aaron: `origin/arr`, `20edc444a989c3cf7f232bdb4875d174e83102a2`.
- Ancestro común: `a6f8d64b70df5886a353ee68e983970a0c3bbedf`.
- Se comprobó el árbol inicialmente limpio y se ejecutó `git fetch origin`; no había cambios nuevos en `arr`.
- Se creó la rama desde `0b0500f` y se ejecutó exclusivamente `merge --no-commit --no-ff origin/arr`.
- `HEAD` permanece en `0b0500f`; `MERGE_HEAD` señala `20edc44`. La integración queda pendiente de commit por el usuario.
- Las ramas originales no se han movido. No se han leído configuraciones privadas, enviado correos reales, ejecutado migraciones ni conectado a bases compartidas.

## Conflictos resueltos

El único conflicto textual estaba en `servidor/tests/ApiTest.php`: se conservan las comprobaciones nuevas de Aaron (alta con correo y consumo del enlace) junto a la respuesta **503**, y no 404, para recuperación sin configurar. Se conserva el lanzador de pruebas portable a Windows y su aislamiento.

Git fusionó automáticamente `servidor/api/index.php` y `servidor/logica/Cuentas.php`, pero esto no resolvía el conflicto de comportamiento: ambos flujos guardaban `sha256(token)` con `tipo='recuperar'`, y `/enlaces/{token}` podía consumir un token público sin las protecciones del nuevo servicio. Se añadió la separación y protección descritas abajo; no se sustituyó un archivo completo por el de otra rama.

## Dos negocios conservados

| Aspecto | Alta de trabajador | Recuperación voluntaria |
|---|---|---|
| Emisor | Administrador desde Web | Cualquier usuario registrado, cualquier rol |
| Cuenta | Activa desde el alta; contraseña inicial válida | No crea cuentas ni cambia roles |
| Cambio inicial | Voluntario, como en Aaron | Voluntario |
| Caducidad | 48 horas | 60 minutos desde la emisión por el worker |
| Correo | Síncrono; conserva `correo_enviado` | Cola asíncrona y respuesta genérica |
| Plantilla/enlace | Texto de alta, `/#clave/{token}` | HTML y texto de recuperación, `#token={token}` |
| Fallo de transporte | Cuenta y enlace conservados; `correo_enviado=false` | Elimina solo el token recién emitido; no cambia contraseña ni sesiones |
| Consumo válido | Cambia contraseña y revoca todos los tokens del usuario | Cambia contraseña y revoca todos los tokens del usuario |

Android se conserva sin cambios: entradas desde Login/Mi cuenta, validación y pantalla de Fase 1; `Enviar enlace` sigue deshabilitado. La página Web de Aaron y sus contratos siguen siendo específicos del alta. No hay integración nueva Android–Web–API.

## Separación de tokens sin SQL

`Recuperacion::hashToken()` calcula `sha256("respira:recuperacion:v1\0" . token)`. `Cuentas::hashToken()` mantiene `sha256(token)` para sesiones y enlaces de alta. Los tokens siguen teniendo 32 bytes aleatorios, representados por 64 caracteres hexadecimales. No cambian el esquema ni el formato externo de la API. El prefijo del hash no es una credencial; separa los propósitos.

- El consumidor público **no tiene fallback** al hash legado.
- `/enlaces` no encuentra un token nuevo de recuperación, incluso si pertenece a un trabajador.
- El consumidor de alta acepta únicamente usuarios con rol `trabajador`, conservando el formato de los enlaces ya emitidos por Aaron.
- `Cuentas::usarEnlace()` bloquea usuario y después token, en ese orden, igual que login y recuperación. Relee el enlace y su caducidad dentro de la transacción; valida la contraseña según el rol y revoca sesiones/enlaces atómicamente.
- La expiración se considera alcanzada en `ahora >= caduca`, corrigiendo la aceptación en el instante exacto de las 48 horas; no cambia la duración.
- El nuevo guardián `api/enlaces.php` limita GET y POST conjuntamente: 30 intentos/IP y 10/token por 15 minutos. Usa `REMOTE_ADDR`, no `X-Forwarded-For`. No depende de activar recuperación pública.
- Se necesita `RESPIRA_ENLACES_LIMITES_DIR` o `enlaces_limites_dir` en la configuración existente: directorio previamente creado, escribible y fuera del document root. Sin almacenamiento privado válido o con estado ilegible/corrupto, el endpoint devuelve **503**, nunca continúa sin límite. No se ha configurado este requisito en ningún servidor.
- Los dos consumidores siguen separados. La extracción de un consumidor común definitivo se reserva para Fase 3.3.

### Límite de compatibilidad histórica

Una fila antigua `tipo='recuperar'` no identifica criptográficamente su origen: un token antiguo de recuperación de un trabajador y uno de alta tienen el mismo formato. No se intenta deducirlo de la caducidad o del rol. Se preserva la compatibilidad con enlaces de alta mediante el consumidor legado ahora protegido; **no se certifica el propósito de cada token histórico**.

El servicio público nuevo no acepta los tokens sin dominio de versiones anteriores; deben solicitarse de nuevo. Si existieran tokens públicos de aquellas versiones en un entorno compartido, el equipo debe inventariarlos y acordar su transición antes de desplegar. Un token histórico de trabajador sin dominio podría seguir siendo reconocido por el consumidor legado, pero ya no evita la limitación, transacción, caducidad, consumo único ni revocación. Esta integración no migra ni invalida filas históricas en una base compartida y no decide su política de transición. Si se exige distinguir de forma estricta esos tokens históricos indistinguibles, esa decisión constituye un bloqueo de despliegue, no algo resuelto por el hash nuevo.

## Transporte compartido

Se utiliza el adaptador `CorreoRecuperacionSmtp` y una sola versión cargable de PHPMailer: **7.3.0**, fijada por `composer.lock`. Se retiran de la integración los cuatro archivos de la copia manual 6.9.3 añadida por Aaron. Composer y su lock no se han actualizado.

El adaptador admite solo los pares 587/STARTTLS y 465/SMTPS, con validación de certificados, autenticación, tiempos máximos y debug desactivado. Admite texto plano para alta y HTML/texto para recuperación. `index.php::enviarSmtp()` adapta la configuración previa de alta y conserva su intento alternativo 587/465. Los errores SMTP son genéricos; no se publican `ErrorInfo`, destinatarios ni excepciones de transporte.

El fallback histórico de alta a `mail()` cuando no hay bloque SMTP se conserva; no se ha ejecutado en las pruebas y no se afirma que garantice entrega o cifrado de transporte. La recuperación no utiliza ese fallback. No se convierte el alta en asíncrona: `correo_enviado` sigue reflejando el resultado inmediato del emisor, no la entrega en la bandeja del destinatario.

La producción queda pendiente: PHP >=8.2 y extensiones requeridas, remitente, puertos permitidos, ruta privada de límites y mecanismo para procesar la cola. No se presupone Composer/SSH/cron en Plesk. Una alternativa es preparar `vendor/` desde el lock en un equipo compatible y subirlo en un paquete revisado, sin Composer en Plesk. No se ha preparado ni subido un paquete de despliegue. La receta previa de Aaron queda marcada como histórica y no aplicable directamente a esta rama.

## Archivos propios de la integración

| Archivo | Cambio |
|---|---|
| `servidor/api/index.php` | Conserva rutas fusionadas, adapta SMTP al transporte común, protege `/enlaces`, valida el tipo de contraseña y evita diagnósticos sensibles de enlaces |
| `servidor/api/enlaces.php` (nuevo) | Guardián de límites y cierre seguro del endpoint legado |
| `servidor/api/config.example.php` | Mantiene el ejemplo de Aaron y documenta el directorio privado de límites, vacío por defecto |
| `servidor/logica/Cuentas.php` | Conserva alta/enlaces de Aaron y login transaccional; protege consumo legado y corrige comentario de cambio inicial obligatorio |
| `servidor/logica/Recuperacion.php` | Hash exclusivo de recuperación; mantiene cola, reglas, TTL y revocación |
| `servidor/logica/CorreoRecuperacionSmtp.php` | SMTP común, texto plano y SMTPS 465, manteniendo STARTTLS 587 |
| `servidor/tests/ApiTest.php` | Resuelve conflicto conservando las dos implementaciones y las pruebas de Aaron |
| `servidor/tests/RecuperacionTest.php` | Separación de propósitos, compatibilidad de alta, expiración en transacción, rollback, fallo de correo |
| `servidor/tests/RecuperacionApiTest.php` | Pruebas HTTP cruzadas, límites por token/IP, tipos de entrada y cierre seguro |
| `servidor/tests/CorreoRecuperacionTest.php` | MIME plano y SMTPS con emisor sin sockets; rechaza pares puerto/cifrado incompatibles |
| `servidor/tests/proceso_prueba.php` | Directorio temporal propio de límites para cada servidor de prueba |
| `servidor/tests/recuperacion_concurrencia.php`, `recuperacion_worker.php` | Carreras entre alta, recuperación y login con procesos separados |
| `web/js/config.example.js` | `MOSTRAR_CUENTAS_PRUEBA=false`; no modifica `config.js` privado |
| `doc/servidor.md`, `doc/subir_a_plesk.md` | Documentan transporte nuevo y advierten que la receta anterior no despliega esta integración |
| `doc/sprint3/APP-01b_integracion_local.md` | Este informe |

Además, el merge incorpora sin retoques propios `doc/historias_sensores_gases_carcasa.md`, `servidor/tests/CuentasTest.php`, `web/css/contenido-ux.css`, `web/css/styles.css`, `web/index.html`, `web/js/app.js`, `web/js/datos-api.js` y `servidor/bd/actualizar_nombre_vecino.sql`. Este último **solo se incorpora desde `arr`: no se ha ejecutado ni es requisito de recuperación**. No se cambia `esquema.sql` ni el funcionamiento de sensores, mapas, gráficas, préstamos o puntos.

## Pruebas ejecutadas de nuevo en esta integración

PHP 8.2.12 con `-n`, extensiones explícitas `pdo_sqlite`, `mbstring`, `openssl`; datos temporales, procesos locales y emisores inyectados. Las pruebas HTTP se enlazan exclusivamente a `127.0.0.1`. No cargan la configuración real de la API. Las pruebas SMTP sustituyen `send()` por construcción MIME, sin abrir conexiones SMTP.

| Suite | Resultado |
|---|---:|
| `CuentasTest` | 14/14 |
| `ApiTest` | 24/24 |
| `RecuperacionTest` | 29/29 |
| `RecuperacionApiTest` | 10/10 |
| `CorreoRecuperacionTest` | 11/11 |
| `RecuperacionColaApiTest` | 3/3 |
| `LogicaTest` | 19/19 |
| `PuntosTest` | 12/12 |
| `ComunidadFlotaTest` | 15/15 |
| `SimuladorTest` | 6/6 |
| **Total PHP** | **143/143** |

Los diez casos concurrentes incluidos en `RecuperacionTest` usan conexiones SQLite y procesos PHP independientes: mismo token, tokens diferentes, login antes/después, y cruce alta/recuperación en ambos órdenes. Son evidencia de SQLite, **no una validación de bloqueos MariaDB/InnoDB**. Se corrigió un fallo inicial de las fixtures nuevas que llamaban a un generador privado de Cuentas; ahora generan tokens de prueba propios, sin ampliar la API de producción.

Dependencias: `composer validate --no-check-publish` correcto, con aviso de licencia del proyecto no declarada; `composer check-platform-reqs --no-dev` correcto en PHP local. No se ha comprobado el entorno Plesk ni ejecutado una auditoría nueva de vulnerabilidades remotas.

Android: copia de archivos versionados en `android/build/app01b-integracion-qa/project`, sin copiar ni crear `local.properties`; únicamente en esa copia se cambió la URL por defecto de compilación a `http://127.0.0.1:9`. Maps key vacía, home de Android/Java aislados y compilación offline. El primer intento falló por permisos de lectura del caché Gradle; el reintento autorizado en la misma copia terminó correctamente:

- `assembleDebug`: correcto.
- `testDebugUnitTest`: 32 tests, 0 fallos, 0 errores, 0 omitidos.
- `compileDebugAndroidTestJavaWithJavac`: correcto; **no se ejecutaron pruebas instrumentadas en dispositivo**.
- Log: `android/build/app01b-integracion-qa/build-retry.log` (artefacto ignorado).
- `git diff --check` y `git diff --cached --check`: correctos. Índice sin conflictos sin resolver; cambios preparados y merge pendiente de commit. Las referencias de origen siguen en los commits indicados arriba.
- Revisión sintáctica `php -n -l` de los 13 archivos PHP nuevos/editados directamente: correcta.

## Riesgos pendientes y decisiones del equipo

1. **Despliegue bloqueado hasta revisar configuración**: sin directorio privado de límites, `/enlaces` responde 503. Confirmar permisos y almacenamiento persistente, sin depender de un directorio temporal público. Los límites actuales son locales a una instancia; varios servidores necesitarían coordinación.
2. **Compatibilidad histórica**: confirmar qué versiones emitieron tokens y acordar transición si existen tokens públicos sin dominio. No hay inferencia fiable a partir de las filas actuales.
3. **MariaDB**: comprobar las carreras de login/consumo/revocación con InnoDB, aislamiento y prefijos reales en una base dedicada de pruebas.
4. **SMTP/Plesk**: validar versión de PHP, paquete `vendor/`, certificados, puertos y remitente. Confirmar cómo ejecutar la cola; no asumir acceso SSH o tareas programadas.
5. **URL y logs de enlaces**: configurar una URL Web canónica y confiable. El fallback legado de `url_web` depende de Host; el token legado viaja en la ruta HTTP y puede aparecer en access logs. No se ha rediseñado ese contrato ni verificado la política del servidor; tratarlo en la siguiente revisión.
6. **Mediciones tras revocación**: se conserva la prueba que demuestra que `/mediciones` puede aceptar una sesión revocada como petición anónima y guardar `portador_id=null`. No se modifica `EnvioMediciones.java` ni esa política compartida.
7. **Cuentas demo**: el ejemplo queda en false; no se ha leído ni alterado la configuración real de ningún equipo o servidor.
8. **Cambio inicial obligatorio**: continúa sin imponerse; sigue pendiente de la decisión de Aaron si el equipo desea cambiarlo.

## Propuesta para Fase 3.3, no implementada

Revisar con Aaron la compatibilidad histórica y la configuración, extraer un consumidor transaccional común con propósito explícito y políticas por caso de uso, unificar las protecciones de endpoints y estudiar cómo evitar tokens en URL/access logs. Añadir entonces pruebas MariaDB aisladas y de regresión de ambos contratos. Mantener las dos plantillas, TTL 48 h/60 min y envío síncrono/asíncrono correspondientes. Android y la página general de recuperación seguirán siendo Fase 4, previa autorización.
