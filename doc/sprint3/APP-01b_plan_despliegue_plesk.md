# APP-01b · Fase 5.1a · Plan de despliegue QA en Plesk

**Fecha:** 7 de diciembre de 2026, Europe/Madrid. **Estado:** propuesta para revisión. Los ejemplos y comandos corresponden a fases posteriores, previa autorización.

## 1. Repositorio y fuentes

La rama `integration/APP-01b-correo` empezó limpia en `2d2a15f` (Fase 4.3), cuyo padre es `9fc3ca8` (Fase 4.2). Antes y después de `git fetch origin`, `origin/arr` apuntaba a `20edc44` y `origin/main` a `c1cc174`. Ninguna referencia avanzó. El merge histórico ya contiene `20edc44` y `c1cc174` es ancestro de HEAD. Arr aporta el alta de trabajadores y su receta antigua. Main activa cuentas de demostración en una plantilla de ese commit. La plantilla integrada actual tiene `MOSTRAR_CUENTAS_PRUEBA: false`. La revisión termina en la misma rama y HEAD, con este informe nuevo como único cambio del árbol.

Se contrastaron [SMTP y Plesk](APP-01b_smtp_plesk.md), [integración local](APP-01b_integracion_local.md), [seguridad integrada](APP-01b_seguridad_integrada.md), [restablecimiento Web](APP-01b_web_restablecimiento.md), [Android](APP-01b_integracion_android.md), [UX](APP-01b_optimizacion_visual.md), [receta de Aaron](../subir_a_plesk.md), [guía del servidor](../servidor.md) y [README](../../README.md) con los archivos versionados actuales. Las guías antiguas de ZIP, reemplazo de `httpdocs/respira`, PHPMailer manual, SQL de actualización y cuentas precargadas corresponden a otros despliegues. La página `restablecer.html` ya existe. Se toman como antecedentes las pruebas locales y la aceptación del usuario, no como evidencia de Plesk. Esta fase se limitó a lectura, fetch y documentación.

En adelante, **Comprobado** describe el repositorio. **Propuesto** describe un montaje aún por aprobar. **Por confirmar** identifica condiciones de la UPV. Las rutas del usuario se usan como diseño, sin consultar su dominio o su panel.

## 2. Arquitectura y aislamiento

| Componente | Propuesta |
|---|---|
| Sprint 2 | Conservar `httpdocs/respira`, `bxiang_sprint2` y su configuración. La API sigue en su ruta actual |
| Web QA | `httpdocs/respira-sprint3/web`. URL propuesta `https://bxiang.upv.edu.es/respira-sprint3/web/` |
| API QA | `https://bxiang.upv.edu.es/respira-sprint3/api/index.php` |
| Restablecimiento QA | `https://bxiang.upv.edu.es/respira-sprint3/web/restablecer.html` |
| BD QA | `bxiang_sprint3_recuperacion`, si Plesk admite ese nombre exacto. Usar el nombre final que muestre Plesk y un usuario exclusivo sin permisos sobre Sprint 2 |
| Archivos privados QA | Carpeta hermana de `httpdocs` dentro del espacio permitido por la suscripción. El plan la llama `private/respira-sprint3` |

**Comprobado.** El router usa la ruta de `REQUEST_URI` tras `index.php`, o el parámetro legado `ruta`. Web toma la base de `web/js/config.js`; Android, de `BuildConfig.URL_SERVIDOR`. El prefijo `/respira-sprint3` es compatible con los enlaces relativos Web y los fragmentos. Debe confirmarse que el handler sirve `index.php/estado`, `index.php/sesiones` y las demás rutas con información después de `index.php`. Que funcione `index.php?ruta=/estado` sirve para diagnosticar el enrutado. Los clientes actuales añaden el sufijo de ruta y necesitan que funcione el formato normal. Fijar `url_web` evita derivar enlaces de `Host`.

**Propuesto.** Restringir **toda** la ruta QA, Web y API, antes de subir archivos, por una red/VPN aprobada o una lista de IP de salida que tanto Android como su navegador puedan usar. Aplicar el control en la capa que sirve cada ruta y recurso estático. Verificar que la protección no cambia Sprint 2. La autenticación de la propia app, CORS y una URL poco conocida no son barreras externas. Una carpeta con autenticación Basic por sí sola no cubre el flujo sin cambios: Android no envía credenciales de esa barrera y los POST de restablecimiento Web usan `credentials: 'omit'`. La comprobación de accesos denegados debe hacerse en una fase posterior, con autorización, sin enviar tokens.

**Límite del mismo dominio.** Subcarpetas distintas comparten origen del navegador. La Web usa la clave de sesión `respira-sesion` y la preferencia `respira-tema`. Usar un perfil de navegador exclusivo, sin abrir Sprint 2 en ese perfil. El aislamiento de origen real exige un subdominio QA separado si UPV lo permite. Si el PHP seleccionado, la protección de acceso, los logs o las directivas solo se pueden cambiar para todo el dominio, pedir subdominio con su propia configuración o mantener el entorno local. Cambiar solo el handler del dominio afectaría también a Sprint 2.

## 3. Requisitos reales

| Categoría | Requisito y evidencia |
|---|---|
| Imprescindible | PHP **≥8.2**, de 64 bits para instantes en milisegundos, en Web y CLI. Compatibilidad con `json`, `date`, `pcre`, `password_hash`, `random_bytes` y archivos/locks. PDO y **pdo_mysql** para las conexiones MariaDB/MySQL. **mbstring** para las reglas de cuentas |
| Dependencias fijadas | `composer.json` exige también **openssl**. El lock fija **PHPMailer 7.3.0** y exige **ctype**, **filter**, **hash**. Mantener `vendor/autoload.php` y `vendor/composer/` en el paquete. `pdo_mysql` es necesario por código aunque el manifest declare solo `ext-pdo`. SQLite es para fixtures |
| Motor | `esquema.sql` apunta a **MariaDB 10.11 / MySQL 8**. Usar **InnoDB**, utf8mb4, `DATETIME(3)`, FK e índices del esquema. Login, consumo y worker usan transacciones, bloqueo de usuario y `SELECT … FOR UPDATE` vía PDO mysql. La app fija la sesión SQL en UTC. El ensayo local previo con MariaDB 10.4.32 no certifica el motor UPV ni equivale a una versión recomendada |
| Recomendado | PHP **8.4 con el último parche ofrecido por UPV**, si puede asignarse a QA sin afectar Sprint 2 y tras probar ambos SAPIs. Mantener una rama de PHP soportada. Confirmar MariaDB 10.11 o una versión compatible soportada por la UPV y repetir el ensayo de InnoDB en esa versión antes de activación pública. [Versiones soportadas por PHP](https://www.php.net/supported-versions.php) |
| Imprescindible para este QA remoto | HTTPS válido para el host, sin excepción de certificados ni redirección intermedia en el POST. PHP Web y CLI con lectura de código/configuración privada, escritura de estado en las rutas indicadas y `flock` fiable en un solo host. `open_basedir`, permisos y chroot deben permitir solo las ubicaciones previstas |
| Worker | PHP CLI con la misma BD, prefijo, configuración y directorios que Web. Acceso privado a «Ejecutar un script PHP», tarea de comando aprobada o ejecución manual privada equivalente. Composer, SSH y root no son requisitos del worker |
| Solo correo real | Cuenta autorizada, autenticación SMTP aprobada, DNS/conectividad saliente, cadena CA de PHP/OS y disponibilidad de 587/STARTTLS o 465/SMTPS. El modo archivo no necesita llegar a Gmail |
| Por confirmar en UPV | Versión exacta y parche de PHP Web y CLI, handler y ámbito, extensiones, motor/host/socket, acceso a archivos fuera del document root, capacidad de configurar entorno/ACL/cabeceras, aislamiento por subdominio, Composer, cuotas, ejecución programada, chroot, SMTP saliente y gestión de logs |

Los menús de PHP y sus permisos corresponden a Plesk Obsidian. La suscripción puede mostrar solo una parte. Si existe «Ver phpinfo()», usar la vista interna y anotar solo versión, handler y módulos. Evitar publicar un archivo phpinfo o compartir su salida completa. [Configuración PHP de Plesk](https://docs.plesk.com/en-US/obsidian/administrator-guide/website-management/websites-and-domains/hosting-settings/web-scripting-settings/php-settings.70742/)

## 4. Árbol exacto del montaje propuesto

```text
RAÍZ_DE_SUSCRIPCIÓN/
├── httpdocs/
│   ├── respira/                                # Sprint 2, intacto
│   └── respira-sprint3/
│       ├── api/
│       │   └── index.php                       # puente QA propuesto, sin secretos
│       └── web/
│           ├── index.html
│           ├── restablecer.html
│           ├── css/
│           │   ├── styles.css
│           │   ├── contenido-ux.css
│           │   ├── explorar-ux.css
│           │   └── panel-ux.css
│           ├── img/
│           │   └── favicon.svg
│           └── js/
│               ├── app.js
│               ├── datos-api.js
│               ├── grau-platja.js
│               ├── mapa-google.js
│               ├── restablecimiento.js
│               ├── series.js
│               └── config.js                  # QA manual; datos públicos
└── private/
    └── respira-sprint3/
        ├── app/
        │   ├── api/
        │   │   ├── index.php                   # servidor/api/index.php original
        │   │   ├── enlaces.php
        │   │   ├── recuperacion.php
        │   │   └── config.php                  # QA manual; secreto
        │   ├── logica/                         # servidor/logica/ completo
        │   ├── bin/
        │   │   ├── comprobar_seguridad.php
        │   │   └── procesar_recuperaciones.php
        │   ├── composer.json
        │   ├── composer.lock
        │   └── vendor/                        # generado desde lock, completo
        ├── recuperacion.config.php             # QA manual; secreto
        ├── ejecutar-cola.php                   # wrapper CLI QA propuesto
        ├── limites-enlaces/                    # escritura Web
        ├── limites-recuperacion/               # escritura Web
        ├── cola/                               # escritura Web y CLI
        ├── correos/                            # escritura Web y CLI
        │   ├── alta.txt                        # archivo privado precreado
        │   └── mensaje-*.json                  # generados por CLI
        └── logs/                               # escritura solo del proceso que registra
```

**Copiar.** De `servidor/api/`, solo los tres PHP funcionales hacia `app/api/` privado. Copiar completos `servidor/logica/` y los dos scripts de `servidor/bin/` al mismo padre `app/`. Copiar `servidor/composer.json` y `servidor/composer.lock` a `app/`, junto a todo `vendor/` generado desde ese lock. De `web/`, solo los HTML, CSS, JS y SVG enumerados. El puente público y el wrapper privado son archivos de despliegue a preparar después, no existen como cambios de esta fase.

**Razón del montaje.** `app/api/index.php` requiere `../logica/*` y los dos archivos de su directorio. Lee `config.php` junto a sí mismo mediante `__DIR__`. Los scripts privados necesitan `../logica/ConfiguracionRecuperacion.php`; el adaptador y el preflight esperan `../vendor/autoload.php` desde sus directorios. Mantener `app/api`, `app/logica`, `app/bin` y `app/vendor` hermanos conserva todas estas rutas. El puente hace `require` del router privado en la misma petición. Conserva `REQUEST_URI`, cuerpo y cabeceras. No funciona como redirección.

**Dejar fuera.** Sin configuración Sprint 2, `api/config.php` privado existente, `web/js/config.js` real, `local.properties`, claves, certificados privados, builds, APK, `.git`, doc, tests PHP/Web, fixtures, `.tools`, cachés, `node_modules`, `lib/PHPMailer`, archivos de IDE ni ZIP en una ruta pública. `servidor/bd/*.sql` se usa desde el ordenador solo mediante Importar en phpMyAdmin. `api/config.example.php`, `config/recuperacion.example.php` y `web/js/config.example.js` son plantillas, no son los archivos de ejecución. Crear copias con valores QA, en las rutas del árbol.

**Alternativa solo si el proveedor lo permite.** Si el runtime no puede salir del document root, ubicar `api/`, `logica/` y `vendor/` como hermanos bajo el directorio QA con bloqueo HTTP efectivo de todos los archivos internos, y conservar `bin/` privado con acceso PHP a la lógica correspondiente. En esa variante, para alojar el secreto fuera de `httpdocs`, un `api/config.php` mínimo actuaría como puente hacia el archivo privado, y el CLI necesitaría conservar su ruta relativa a `logica` mediante el layout aprobado o un wrapper ajustado. Preferir el montaje privado completo. Un bloqueo de Apache por sí solo puede dejar estáticos servidos por nginx. Verificar ambos con UPV, desactivar listados, bloquear dotfiles y copias, y limitar el punto ejecutable a `api/index.php` y sus sufijos. Comprobar como usuario autorizado y desde una red excluida, con rutas ficticias: `/api/config.php`, `/api/recuperacion.php`, `/logica/Base.php`, `/vendor/composer/installed.json`, `/bin/procesar_recuperaciones.php`, `/bd/esquema.sql` y directorios de archivos privados deben responder 403/404 sin contenido. Si no se puede verificar la separación, detener la preparación remota.

## 5. Base de datos nueva y cuentas ficticias

**Comprobado.** `servidor/bd/esquema.sql` contiene **17** sentencias `CREATE TABLE` de InnoDB, aunque `doc/servidor.md` cita 18. Contiene también un prólogo destructivo con `DROP TABLE IF EXISTS`, un bloque de datos base delimitado por `@@BASE:INICIO/FIN` y un bloque final de datos de demostración. El bloque base contiene `ayuntamiento`, `punto_reparto`, `regalo`, `zona` y un nodo de referencia. Para el ensayo de recuperación bastan cuentas con tablas de autenticación y datos válidos de empleado/ayuntamiento para trabajador. Conviene conservar todos los datos base para que el panel y la app tengan sus dependencias normales. Los perfiles, dispositivos y mediciones de demo, préstamos, canjes, favoritos y alertas de ejemplo no son necesarios.

| Uso | Datos o tablas |
|---|---|
| Solicitud, emisión y consumo | `usuario` con ID, email único, rol y `clave_hash`; `token` con hash, FK de usuario, tipo y caducidad |
| Login | `usuario`, `token`; el perfil de trabajador lee `empleado.servicio`. Los roles de panel o app se validan en PHP desde `usuario.rol` |
| Alta trabajador | `usuario`, `empleado` con número de seis cifras único, servicio e ID de ayuntamiento existente. `token` se usa para el enlace |
| Inicio normal y `/yo` | Mantener esquema completo. Se consultan seguimiento, préstamos y puntos, además de las fuentes públicas Web/app. Sin tablas de esos módulos la pantalla puede fallar después del login |

**Orden futuro en phpMyAdmin.**

1. Crear la BD de QA y verificar el nombre final, host e identidad del usuario dedicado. Antes de importar, seleccionar esa BD explícitamente en el panel izquierdo. Comprobar que está vacía y que su nombre no es `bxiang_sprint2`.
2. Preparar una copia local revisable del SQL, fuera del repositorio y de la raíz Web. Conservar `SET NAMES utf8mb4`, `SET time_zone = '+00:00'`, las 17 sentencias `CREATE TABLE` en su orden original y los `INSERT` del bloque `@@BASE`. Eliminar el bloque de borrado y excluir todo desde el encabezado «DATOS DE DEMOSTRACIÓN». Revisar que no haya `USE`, `CREATE DATABASE`, `DROP`, datos de demo o referencias a Sprint 2. Esto es una preparación de la copia de importación, no una nueva migración del proyecto.
3. En **Importar**, seleccionar únicamente esa copia. Confirmar tablas, motor y semillas base. Si algo falla a mitad, detenerse, comprobar el motor y decidir una nueva BD vacía QA antes de repetir. No superponer un SQL de actualización.
4. El esquema actual ya carece de `nombre_vecino` y del índice `usuario_nombre_vecino`. **No importar `actualizar_nombre_vecino.sql`**. Tampoco `actualizar_desde_v1.sql`, `actualizar_plesk.sql`, `actualizar_cuentas_comunidad.sql` ni `actualizar_zonas_costeras.sql`. Son para bases anteriores, no para el arranque en blanco.
5. Una vez protegida la instalación, registrar un vecino ficticio mediante el flujo de registro, por ejemplo `vecino.qa@example.test`. Crear un administrador de bootstrap exclusivamente en QA desde phpMyAdmin si se quiere probar el alta real de trabajador. Insertar `usuario` con ID tipo `A-0001` libre, rol `admin`, nombre ficticio, email reservado como `admin.qa@example.test`, fecha UTC y hash creado **localmente** con PHP `password_hash($clave, PASSWORD_DEFAULT)` sobre una contraseña de prueba ingresada mediante stdin o en un editor privado. Importar solo el hash, nunca la contraseña en SQL, línea de comandos, Git o capturas. No precrear filas de sesión. El backend controla el rol Web y el panel generará el par `usuario/empleado` para `trabajador.qa@example.test`. Para probar únicamente recuperación, se puede preparar el par ficticio de trabajador con las mismas reglas en la BD QA, sin invocar el alta con correo.
6. Usar contraseñas nuevas de QA y no reutilizarlas entre cuentas. Reglas de `Cuentas::errorClave()` para vecino: mínimo 8 caracteres. Para los demás roles: mínimo 10, letras ASCII y números, sin la parte anterior a `@` del email. En ambos casos máximo 72 bytes y sin NUL. El email de registro/alta se normaliza a minúsculas. Mantener `token` vacío antes de empezar. Confirmar login y perfil nuevo antes de probar revocación.

La gestión de usuarios de BD y phpMyAdmin se describe en [Bases de datos del sitio en Plesk](https://docs.plesk.com/en-US/obsidian/customer-guide/website-databases.69535/).

## 6. Configuraciones propuestas y permisos

**Determinar las rutas.** En File Manager, comprobar el breadcrumb y si permite entrar en el nivel superior a `httpdocs`. La ruta relativa que muestra el panel no es necesariamente una ruta del sistema. Buscar el document root en los ajustes de alojamiento y pedir a UPV la ruta absoluta visible para PHP Web y para el scheduler. La vista PHP interna puede mostrar `DOCUMENT_ROOT` y `open_basedir`. No usar una ruta inferida del nombre de usuario. Resolver `RUTA_PRIVADA_ABSOLUTA` a la carpeta QA privada y `DOCUMENT_ROOT_ABSOLUTO` a **todo** el document root, no a `respira-sprint3`. En el layout propuesto se pueden derivar desde `__DIR__` y parentesco dentro de wrappers privados, si Web y CLI ven la misma jerarquía. Verificar rutas reales, posibles alias, symlinks y que un chroot no cambie el significado de los placeholders.

**Permisos.** Solo el propietario de despliegue modifica código. PHP lee los archivos de app. Los directorios de límites, cola y correo son precreados, escribibles para su proceso, privados frente a otros usuarios. Si los procesos comparten el mismo UID, usar 0700 para directorios privados y 0600 para secretos y correos. Si son UIDs distintos, acordar grupo o ACL mínima y comprobar lectura/escritura reales. `chmod(0600)` del código de prueba puede impedir compartir después archivos entre usuarios distintos. El propietario del archivo `alta.txt` debe permitir que PHP Web añada texto. Se debe almacenar fuera de cualquier alias HTTP e inspeccionar solo en File Manager privado. No usar 0777, no relajar todo `open_basedir` ni cambiar configuración de Sprint 2.

`RUTA_PRIVADA_ABSOLUTA/app/api/config.php` para el API ordinario:

```php
<?php
return [
    'host' => 'TU_HOST_BD_QA',
    'bd' => 'bxiang_sprint3_recuperacion',
    'usuario' => 'TU_USUARIO_BD',
    'clave' => 'TU_CONTRASEÑA_BD',
    'prefijo' => '',
    'url_web' => 'https://bxiang.upv.edu.es/respira-sprint3/web/',
    'enlaces_limites_dir' => 'RUTA_PRIVADA_ABSOLUTA/limites-enlaces',
    'simulacion' => false,
];
```

`RUTA_PRIVADA_ABSOLUTA/recuperacion.config.php` para API pública de recuperación y worker:

```php
<?php
return [
    'activa' => false,
    'modo' => 'prueba',
    'publico' => 'DOCUMENT_ROOT_ABSOLUTO',
    'url' => 'https://bxiang.upv.edu.es/respira-sprint3/web/restablecer.html',
    'limites_dir' => 'RUTA_PRIVADA_ABSOLUTA/limites-recuperacion',
    'cola_dir' => 'RUTA_PRIVADA_ABSOLUTA/cola',
    'prueba_dir' => 'RUTA_PRIVADA_ABSOLUTA/correos',
    'bd' => [
        'host' => 'TU_HOST_BD_QA',
        'bd' => 'bxiang_sprint3_recuperacion',
        'usuario' => 'TU_USUARIO_BD',
        'clave' => 'TU_CONTRASEÑA_BD',
        'prefijo' => '',
    ],
];
```

`httpdocs/respira-sprint3/web/js/config.js` es de lectura pública dentro de QA:

```js
window.RESPIRA_CONFIG = {
  API_URL: '/respira-sprint3/api/index.php',
  MAPS_API_KEY: '',
  MAP_ID: '',
  MOSTRAR_CUENTAS_PRUEBA: false,
};
```

Usar entradas de conexión de Plesk, sin incluir contraseñas en esta guía o en scripts de shell. Mantener ambos archivos apuntando a la misma BD nueva y prefijo. Confirmar que el host, el puerto o el socket sean accesibles desde ambos SAPIs. `RESPIRA_DSN` y `RESPIRA_RECUPERACION_MODO` deben estar ausentes en este despliegue. Son atajos de pruebas, no la integración MariaDB.

**Variables por contexto.** En Web QA solamente, `RESPIRA_RECUPERACION_CONFIG` señala el archivo fuera de `httpdocs`. En CLI, el lanzador privado señala esa misma configuración. `RESPIRA_RECUPERACION_ACTIVA=0` tiene precedencia en cada proceso. Empezar con 0 y `activa=false`. Si se autoriza el ensayo remoto protegido, retirar el 0 de ambos contextos y cambiar `activa=true` únicamente en la copia QA privada. Volver a `false` es un único apagado que comparten Web y CLI. `RESPIRA_ENLACES_LIMITES_DIR` tiene prioridad sobre `enlaces_limites_dir`. Dejarla sin definir si ya está en la configuración privada.

**Protección contra correo real.** Si se prueba el alta Web de Aaron, establecer `RESPIRA_CORREO_ARCHIVO=RUTA_PRIVADA_ABSOLUTA/correos/alta.txt` en el PHP Web QA. Esa variable selecciona salida a archivo antes de SMTP o `mail()`. El modo `prueba` de recuperación solo controla el worker de recuperación. Con la variable de alta ausente y sin SMTP, el flujo de Aaron intenta `mail()`. Antes de probar altas, confirmar presencia y ruta del archivo desde el proceso Web. Para un montaje con puente, la alternativa verificable es que el puente QA fije ese valor y compruebe el resultado de `putenv()/getenv()`, archivo existente y escribible, y origen privado resuelto antes de cargar el router. Si falla, devolver 503 genérico. No copiar un bloque SMTP real a QA. Si el proveedor no puede garantizar salida a archivo, excluir el alta por API/panel en QA y utilizar un trabajador ficticio preparado en la BD hasta que se apruebe esa capacidad.

**Puente QA propuesto.** Archivo público mínimo, sin contraseña ni detalles de error, que carga por ruta local fija `RUTA_PRIVADA_ABSOLUTA/app/api/index.php`. Preferir que Plesk inyecte el entorno solo en el vhost/ubicación de QA. Si no hay ese control y se autoriza el montaje, el puente puede fijar la ruta privada de recuperación y la ruta simulada de alta en el proceso de la petición, tras verificar que ambas son privadas. La protección de red se aplica antes del puente. Cualquier fallo de rutas o permisos termina en un error genérico y nunca deriva a SMTP. Este plan no crea el puente ni presupone que `putenv` esté permitido.

## 7. PHPMailer y Composer

**A. Composer permitido.** Elegir la carpeta privada `RUTA_PRIVADA_ABSOLUTA/app`, con PHP compatible y el JSON/lock de `2d2a15f`. Usar la extensión de Plesk si admite instalar ese proyecto desde el lock sin cambiarlo. Si existe una CLI autorizada, ejecutar como usuario de suscripción con el PHP elegido:

```text
composer validate --no-check-publish
composer install --no-dev --prefer-dist --optimize-autoloader --no-interaction
composer check-platform-reqs --no-dev
composer show phpmailer/phpmailer
```

**B. Sin Composer o SSH en Plesk.** Ejecutar los mismos comandos en una copia de preparación local con PHP de la misma rama que el destino, o en un entorno compatible con sus extensiones. Confirmar 7.3.0 y que el hash de `composer.lock` no cambió. Subir `vendor/` completo, incluidos `autoload.php`, `composer/` y el paquete PHPMailer. Extraer de forma privada junto a JSON/lock. PHP necesita lectura, nunca escritura del directorio de dependencias durante el uso normal. La validación local no prueba la plataforma Web/CLI de destino. Verificarla después con las opciones de Plesk y el preflight. El modo simulado no abre el transporte SMTP, pero se recomienda un paquete coherente con el lock y el preflight actual requiere el autoloader.

No usar Update, `composer update`, `--ignore-platform-reqs`, cachés personales ni la antigua copia manual 6.9.3. Si la extensión solo admite el document root o no expone las opciones necesarias, usar B. [Comandos de Composer](https://getcomposer.org/doc/03-cli.md)

## 8. Worker, preflight y correo simulado

**Capacidad comprobada.** Si la API tiene un `RESPIRA_RECUPERACION_CONFIG` válido, `ConfiguracionRecuperacion::crear` admite `modo=prueba` con **MariaDB** si se proporcionan los campos `bd.host/bd/usuario/clave` y se omite `dsn_prueba`. La restricción loopback/SQLite pertenece a la alternativa `recuperacionDePrueba()` sin ese archivo, no al modo privado productivo de configuración. No hace falta suprimir ninguna restricción para QA remoto. La URL pública de configuración exige HTTPS. Supone un entorno efectivamente protegido y archivos privados. La emisión simulada crea `mensaje-*.json` con texto y HTML que contienen un enlace utilizable. Un 202 solo significa encolado.

**Preflight futuro.** Desde una tarea PHP privada o CLI, ejecutar `app/bin/comprobar_seguridad.php` con los paths visibles a ese proceso. Ejemplo de argumentos:

```text
--publico=DOCUMENT_ROOT_ABSOLUTO --limites=RUTA_PRIVADA_ABSOLUTA/limites-enlaces
--publico=DOCUMENT_ROOT_ABSOLUTO --limites=RUTA_PRIVADA_ABSOLUTA/limites-recuperacion --cola=RUTA_PRIVADA_ABSOLUTA/cola
--publico=DOCUMENT_ROOT_ABSOLUTO --limites=RUTA_PRIVADA_ABSOLUTA/correos
```

Cada línea corresponde a una ejecución separada. El script comprueba PHP, extensiones, autoload y escritura/bloqueo con su usuario. No conecta a la BD ni a SMTP y no certifica permisos de PHP Web. Confirmar Web con una comprobación privada de proveedor y el flujo real desde QA. Antes de habilitar, `POST /recuperaciones` con un correo ficticio devuelve 503. Una prueba de DB de cada SAPI en QA debe verificar `DATABASE()`, la versión del motor, tablas InnoDB y permisos previstos con salida privada y sin volcar configuración.

**Tarea Plesk.** En «Sitios web y dominios → Tareas programadas», buscar «Ejecutar un script PHP», seleccionar el lanzador privado `private/respira-sprint3/ejecutar-cola.php` relativo a la suscripción y elegir la misma rama PHP que Web. Si se permite «Ejecutar un comando», PHP CLI empaquetado para Linux suele estar en `/opt/plesk/php/<versión>/bin/php`. Confirmar el binario efectivo con UPV y `php -v`; un chroot puede hacer esa ruta inaccesible. El destino final del wrapper es `RUTA_PRIVADA_ABSOLUTA/app/bin/procesar_recuperaciones.php`. Las inclusiones usan `__DIR__`; como directorio de trabajo se propone `RUTA_PRIVADA_ABSOLUTA/app`. Validar que el UID de PHP CLI y el de Web compartan los permisos necesarios. Ejemplo de estructura del wrapper, para preparar más adelante:

```php
<?php
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
if (!putenv('RESPIRA_RECUPERACION_CONFIG=' . __DIR__ . '/recuperacion.config.php')) {
    fwrite(STDERR, "No se pudo preparar el worker QA.\n");
    exit(1);
}
require __DIR__ . '/app/bin/procesar_recuperaciones.php';
```

El wrapper debe heredar el kill switch. No lo fuerza a activo. Durante el arranque aprobado, «Ejecutar ahora» con la configuración desactivada debe mostrar `Recuperación desactivada.` y no procesar trabajos. Para una prueba manual protegida se puede dejar la tarea periódica desactivada y ejecutar una vez «Ejecutar ahora» o PHP CLI autorizado tras producir una solicitud. Para servicio QA automático, empezar cada minuto si la suscripción lo permite. La cola admite **200** solicitudes, el worker toma **10 por defecto** (máximo interno **20**) y descarta las que llegan a **15 minutos** de antigüedad. Conservar `worker.lock` y `flock`; una ejecución simultánea sale con contadores cero. Los trabajos se retiran antes del envío para evitar repetición automática; un fallo no se reencola. Revisar la ejecución manual y métricas si aumenta el retraso.

Guardar solo contadores `procesadas`, `fallos`, `descartadas` y código de salida en registros privados. Con fallos, el worker sale con 1; con inactividad o contadores sin fallos, 0. No registrar cuerpo, enlace, email ni excepciones con argumentos. Si no hay CLI privado permitido, pedir a UPV un scheduler o una ejecución puntual bajo la suscripción. Si no está disponible, mantener la recuperación apagada y continuar en QA local. No usar «Obtener URL», una ruta HTTP de worker, ni un servicio externo que reciba secretos. [Tareas programadas](https://docs.plesk.com/en-US/obsidian/administrator-guide/website-management/scheduling-tasks.65207/) · [PHP CLI en Plesk](https://docs.plesk.com/en-US/obsidian/administrator-guide/web-hosting/php-management/running-php-scripts-from-the-command-line.76345/)

## 9. Ensayo de Fase 5.1c y Android QA

1. Confirmar desde un cliente autorizado que Web y API llegan por HTTPS y que un cliente fuera de la red permitida recibe una denegación. Verificar también los recursos estáticos, acceso directo a la ruta de API y ausencia de listados y archivos sensibles. Comprobar la página de reset con `Referrer-Policy: no-referrer` y `Cache-Control: no-store` servidos por el hosting, además de las medidas Web/API actuales.
2. Abrir la Web QA, confirmar que su base es `/respira-sprint3/api/index.php` y comprobar login de panel con una cuenta ficticia. Con envío a archivo confirmado, dar de alta a un trabajador ficticio. Comprobar el enlace de **48 h** en `correos/alta.txt`, el login inicial y su cambio voluntario. La simulación de alta se prueba por separado del worker.
3. Solo con autorización para el ensayo, habilitar en modo `prueba` según el apartado 6, con operador y ventana acordados. Pedir recuperación para un residente y un trabajador de QA. Comparar un correo desconocido ficticio con uno existente: ambos devuelven 202 genérico. Verificar que se crea trabajo privado y no aparece el mensaje antes de ejecutar el worker.
4. Ejecutar worker, revisar contadores y obtener el enlace HTTPS exclusivamente desde el archivo privado. Verificar que apunta al host y ruta acordados y que el token queda en fragmento. Abrirlo en el navegador autorizado. Web quita el fragmento y usa POST JSON. Completar, confirmar que una segunda utilización se rechaza, que falla la contraseña anterior, que la nueva permite login y que una sesión anterior se revocó. El token de recuperación caduca **60 minutos desde la emisión**, no desde la solicitud.
5. Usar el Android QA descrito abajo para repetir los dos puntos de entrada y completar el flujo del usuario. Mantener desconectados sensores y colas reales. Confirmar que solicitar un enlace conserva la sesión antes de consumir el token. Usar solo cuentas ficticias. Finalizar desactivando recuperación y worker.

**Android.** `android/preparar_app01b_qa.ps1` actual acepta `-Puerto` y `-Sdk`. Genera una copia con ID `com.nodia.respira.app01bqa`, Maps vacío, URL fija al loopback y excepción HTTP solo para ese loopback. No admite una URL HTTPS remota hoy. En Fase 5.1c se puede adaptar la copia generada de forma manual, o ampliar el script posteriormente con autorización. Usar un ID dedicado adicional, por ejemplo `com.nodia.respira.app01bqaremoto`, o desinstalar previamente solo la instalación QA anterior para empezar limpia. En **el `local.properties` de la copia**, fijar `URL_SERVIDOR=https://bxiang.upv.edu.es/respira-sprint3/api/index.php` y Maps vacío. Quitar de esa copia la excepción HTTP local o usar `cleartextTrafficPermitted="false"` para todo destino. `ApiRespira` acepta HTTPS con hostname, sin credenciales ni parámetros en la URL. La fase remota usa HTTPS normal y el acceso de red acordado, sin `adb reverse`. Mantener la app normal instalada con sus propios datos, el proyecto original intacto y no usar un APK con permisos, sesiones o mediciones reales preexistentes.

## 10. Gmail para Fase 5.2

El equipo debe autorizar acceso a `nodiarespira@gmail.com` y un destinatario de prueba. Verificar verificación en dos pasos y si la cuenta permite una App Password separada para QA, revocable. Esa opción puede estar restringida por configuración o política. El adaptador actual autentica mediante usuario/clave y exige usuario igual a remitente para recuperación. Otro mecanismo, por ejemplo OAuth, requiere diseño y aprobación aparte si la cuenta no admite contraseña de aplicación. [Contraseñas de aplicación de Google](https://support.google.com/accounts/answer/2461835) · [Opciones SMTP de Google](https://support.google.com/a/answer/176600)

Confirmar con UPV DNS, salida a `smtp.gmail.com`, **587 STARTTLS** y **465 SMTPS**, TLS con validación de CA y nombre, reloj y límites de correo. El adaptador usa TLS verificado, compone MIME, desactiva debug y no incluye errores sensibles en la respuesta. El alta síncrona puede probar ambos puertos; recuperación utiliza el par configurado. No copiar credenciales de Aaron. En la fase autorizada, cargar la credencial solo en configuración privada, probar primero un destinatario autorizado y verificar entrega o spam. Simular fallos de SMTP y comprobar que el alta conserva su cuenta, que recuperación elimina únicamente el token nuevo cuyo envío falló y que no se filtran detalles. Hasta entonces conservar salida a archivo.

## 11. Riesgos y rollback

| Prioridad | Riesgo y decisión |
|---|---|
| Bloquea QA remoto | Datos/usuarios/paths compartidos con Sprint 2, falta de HTTPS válido o de ACL compatible con Android y Web, PHP/extensiones o InnoDB incompatibles, archivos privados potencialmente servidos por HTTP, worker incapaz de alcanzar la misma BD, y simulación de alta sin garantía de evitar `mail()`. Pedir capacidad al proveedor o continuar local |
| Bloquea activación pública | Coordinar `portador_id=null`: después de revocar una sesión, `/mediciones` puede aceptar la solicitud como anónima y perder asociación/puntos. Acordar con Álvaro, Aaron y el equipo. Revisar además exposición legado, política histórica, límites efectivos tras proxy, tiempos/respuestas ante saturación, SMTP, rollback y quién autoriza activación. En QA sin sensores ni datos reales se puede ensayar con ese riesgo documentado y acceso restringido |
| Mejora posterior | Métricas agregadas y alertas del worker, prueba estadística de diferencias temporales entre cuentas existentes y desconocidas, y diseño distribuido si se incorpora más de un host. La igualdad del mensaje no demuestra igualdad de tiempos |

Los tokens nuevos se separan por dominios de hash y rutas. Los enlaces de alta históricos sin dominio se aceptan solo para trabajador según la compatibilidad existente. Una fila histórica no prueba su origen ni permite identificar indiscriminadamente enlaces antiguos de recuperación. El esquema no cambia. El endpoint legado `/enlaces/{token}` puede poner el token en logs. Los clientes nuevos usan el cuerpo. Revisar logs de nginx, Apache, PHP, proxy y Plesk para excluir cuerpos, parámetros, cabeceras secretas y fragmentos de pruebas. Si se desea reservar o bloquear la ruta legada solo en QA, plantearlo como decisión de despliegue y comprobar los POST nuevos sin bloquearlos. Su retirada en un entorno compartido requiere acuerdo.

Los límites se guardan en archivos privados de un solo host. Solicitud de recuperación: **10/IP por 15 min y 3/email por hora**. Validación y consumo: **30/IP y 10/token por 15 min**. Alta comparte sus límites entre rutas nuevas y legadas. El código usa `REMOTE_ADDR`, no confía en un encabezado del cliente. El proxy puede agrupar usuarios en una IP. Revisar la identidad de origen con UPV. Los trabajos almacenan email y huella privada, incluso para cuentas no encontradas con respuesta genérica. La cola llena y los fallos de almacenamiento requieren mitigación operativa. Mantener acceso de red restringido y observar solo contadores.

**Rollback futuro, solo QA.**

1. Cerrar acceso a la ruta QA y establecer `activa=false` en la configuración privada común. Confirmar 503 de recuperación desde la red autorizada. Desactivar la tarea del worker y esperar que termine la ejecución en curso.
2. Guardar una exportación **solo** de `bxiang_sprint3_recuperacion`, paquete desplegado identificado por commit y copia privada controlada de configuración. Respaldar cola/correos solo si hace falta investigación y están protegidos. Registrar fechas y caducidad sin tokens. No restaurar un dump que resucite sesiones revocadas, claves antiguas o trabajos pendientes a un QA activo.
3. Restaurar únicamente una versión compatible, con lector del dominio actual de alta y recuperación y del formato de cola. `37f7d7a` (3.2) y `20edc44` no leen los nuevos hashes de alta. El código 3.2 ignora el metadato `version` de cola. Los hashes guardados no se pueden reconvertir sin el token original. Si no hay rollback compatible, dejarlo apagado y acordar esperar caducidad (**48 h / 60 min**) o retirar/reemitir enlaces QA de forma controlada. Mantener en pausa la cola incompatible. Nunca ejecutar un worker viejo sobre ella.
4. Volver a comprobar login y ambos formatos en QA aislado. Retirar solo el APK QA por ID, tras confirmar qué copia se instaló. Si ya no hace falta el entorno, con autorización de eliminación, verificar los nombres exactos y retirar **solo** `respira-sprint3`, el directorio privado que le corresponde, su tarea y usuario/BD QA. Mantener `httpdocs/respira` y `bxiang_sprint2` fuera de la selección.

## 12. Guía de Plesk para revisión por etapas

Los nombres son referencias de Plesk Obsidian, no observaciones de la instalación UPV. Los pasos 5–19 se describen para una fase autorizada posterior. Para compartir capturas, recortar contraseñas, usuarios de BD completos, DSN, tokens, cookies, valores de variables, rutas privadas si no hace falta mostrarlas y datos de terceros. En pruebas, mostrar solo estado, versión, decisión o nombre QA. [Archivos en Plesk](https://docs.plesk.com/en-US/obsidian/customer-guide/74105/) · [Bases de datos](https://docs.plesk.com/en-US/obsidian/customer-guide/website-databases.69535/)

| Paso | Menú y entrada prevista | Resultado esperado y alternativa | Evidencia para continuar |
|---|---|---|---|
| 1. PHP | Sitios web y dominios → PHP. Ver versión y handler actuales | PHP ≥8.2 y 64 bits, ideal 8.4 soportado. Si cambiar afecta Sprint 2, pedir vhost QA separado | Captura de versión, handler y ámbito |
| 2. Extensiones/permisos | PHP → vista interna o consulta a UPV. File Manager, permisos y frontera de la suscripción | Extensiones requeridas y acceso privado Web/CLI. Si el menú no existe, confirmar con UPV | Lista recortada de módulos y confirmación de permisos |
| 3. Certificado | Certificados SSL/TLS y configuración de alojamiento | HTTPS para el hostname QA y la cadena válida. Si requiere otro host, definirlo primero | Nombre cubierto y estado válido, sin certificado privado |
| 4. Composer/scheduler | Sitios web y dominios → PHP Composer y Tareas programadas, si aparecen | Identificar opciones Install, Ejecutar un script PHP, selección de versión y Ejecutar ahora. Sin Composer usar paquete local. Sin CLI privado no habilitar recuperación remota | Opciones visibles y limitaciones, sin crear tarea |
| 5. Directorio | File Manager, `httpdocs/respira-sprint3` después de aprobar ACL | Carpeta nueva aislable. Sin ACL compatible, usar vhost QA permitido o parar | Árbol relativo y confirmación de red restringida |
| 6. BD | Bases de datos → Añadir base/usuario dedicado | Nombre asignado QA y permisos solo allí. Si no hay cuota, pedir capacidad | BD QA y versión del motor, usuario oculto |
| 7. Importar | phpMyAdmin → BD nueva → Importar copia de esquema base | 17 tablas InnoDB y datos base. Si falla, revisar motor antes de repetir | Resultado de importación y nombres de tablas |
| 8. Cuentas | phpMyAdmin para admin ficticio. App/Panel tras el arranque protegido | Perfiles correctos y sin datos de demo. Si no se confirma correo simulado de alta, preparar trabajador ficticio en QA | Roles e IDs ficticios, sin hash ni clave |
| 9. Privados | File Manager → nivel fuera de `httpdocs` y permisos | Directorios `limites-*`, `cola`, `correos` y logs privados. Si no se puede, pedir soporte o detener | Árbol relativo y permisos |
| 10. Configuración | File Manager → editor privado, entorno de QA aprobado | Dos configuraciones con misma BD, `activa=false` y kill switch. Confirmar salida de alta a archivo | Checklist de claves de configuración, sin valores secretos |
| 11. Dependencias | PHP Composer → Install o File Manager → subir vendor generado | Lock intacto, 7.3.0 y autoload presente. Si falla compatibilidad, ajustar el entorno, no ignorar requisitos | Versión del paquete y resultado de plataforma |
| 12. Archivos | File Manager → subir/extract solo el directorio aprobado | Web público, router y runtime privados según árbol. Si no se puede leer runtime privado, revisar alternativa con UPV | Árbol de QA, no contenido de configuración |
| 13. Rutas | Navegador autorizado → `/estado` y `/web/restablecer.html` | Estado JSON válido, página accesible, 503 en recuperación apagada. Error de sufijos requiere ajuste de handler | Códigos, ruta sin token y pantalla |
| 14. Seguridad | ACL/Web Server Settings, preflight privado, Log Manager | Rutas privadas no servidas, verificación fuera de red QA, no-store, referrer y logs filtrados. Si es global o insuficiente, separar QA | HTTP 403/404, cabeceras y contadores sanitizados |
| 15. Worker | Tareas programadas → Ejecutar un script PHP → Ejecutar ahora tras autorización | Con recuperación apagada, salida «Recuperación desactivada». Si el chroot no ve la ruta, confirmar paths con UPV | Estado de ejecución y salida genérica |
| 16. Simulado | File Manager privado, QA en modo prueba acordado | Trabajo → worker → archivo JSON, sin correo real. Si no hay worker o archivo privado, apagar | Conteo y hora de archivos, nunca URL de correo |
| 17. Android QA | Android Studio → copia de desarrollo autorizada | App separada, HTTPS, red permitida. Si el teléfono no accede bajo ACL, ajustar red con el proveedor | ID QA y host sin rutas sensibles |
| 18. Flujo completo | Android → navegador → login QA | Vecino y trabajador, 202, reset, uso único, clave antigua rechazada y nueva aceptada | Pantallas de estado, token y campos ocultos |
| 19. Apagar | Editor privado y Tareas programadas | `activa=false`, kill switch donde corresponda, worker detenido. Confirmar 503 y retención privada según acuerdo | 503 y estado de la tarea, sin configuración |

## 13. Decisiones y puerta de entrada a Fase 5.1b

Confirmar primero, personalmente desde Plesk:

1. **PHP Web/CLI y aislamiento por sitio.** Versión/handler, módulos y si Sprint 2 comparte las decisiones del dominio. Confirmar base MariaDB/MySQL y posibilidad de usuario exclusivo.
2. **Carpeta privada y control de red.** File Manager fuera de `httpdocs`, rutas absolutas y permisos Web/CLI. Confirmar VPN/IP permitida para móvil y navegador y, si conviene, un host QA separado.
3. **HTTPS y enrutado.** Certificado del hostname, soporte de rutas tras `index.php` y posibilidad de aplicar cabeceras y filtrado de logs solo a QA.
4. **Tarea PHP privada y método Composer.** Qué variantes de scheduler existen, versión/chroot, opción de salida simulada de alta y paquete local si Composer no es accesible.

La entrada en 5.1b requiere que el usuario apruebe el inventario de capacidades, la arquitectura privada, el control de acceso, la BD independiente y el camino de preparación del paquete. Para 5.1c se añade aprobación expresa para activar solo QA, verificar worker/archivo simulado y conectar Android aislado. La política histórica, logs, rollback, SMTP real y sesiones/mediciones se coordinan con Aaron, Álvaro y equipo antes de cualquier activación compartida. Los comandos de esta guía no se han ejecutado. La Fase 5.1a termina con este plan.
