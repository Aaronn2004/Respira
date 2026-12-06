# APP-01b · Fase 4.1 · Restablecimiento de contraseña en Web

## Alcance y estado de Git

La rama `integration/APP-01b-correo` empezó limpia en `080a95b`, el commit de Fase 3.3 sobre el merge `37f7d7a`. El último `git fetch origin` dejó `origin/arr` en `20edc44`. La entrega conserva el mismo HEAD y deja los cambios de Fase 4.1 sin preparar ni confirmar.

Esta fase se limita a Web, fixtures locales e informe. El backend conserva el componente `Restablecimiento.php`, las políticas de contraseña, los límites de solicitudes, la cola y la compatibilidad histórica. Android conserva `Enviar enlace` deshabilitado. La recuperación pública mantiene el valor de configuración desactivado por defecto.

## Página, archivos y compatibilidad

| Archivo | Cambio |
|---|---|
| `web/restablecer.html` | Documento común con marca Respira, estilos locales y política `no-referrer` |
| `web/js/restablecimiento.js` | Formulario, estado en memoria, rutas POST, validación, espera, foco y cancelación |
| `web/index.html` | Puente para enlaces enviados antes de esta fase y carga de fuentes externas limitada a la navegación general |
| `web/js/app.js` | Reemplaza la antigua vista de cambio de contraseña por el puente. La vista previa del alta de demostración monta el mismo formulario dentro del panel |
| `web/js/datos-api.js` | Retira el cliente Web de `GET/POST /enlaces/{token}`, su caché de tokens y su integración con el estado del panel |
| `web/css/contenido-ux.css` | Reutiliza `clave-tarjeta` y añade estilos locales de estado, errores y navegación |
| `web/tests/restablecimiento-fixture.php` | Router aislado, configuración ficticia y fixtures SQLite |
| `web/tests/restablecimiento.test.js` | Lanzador local y regresión con navegador opcional, sin paquetes npm nuevos |
| `doc/sprint3/APP-01b_web_restablecimiento.md` | Informe e instrucciones |

El formulario conserva el patrón visual de Aaron para alta. Utiliza `contenido-pagina`, `contenido-cabecera`, `card clave-tarjeta`, `field`, `input`, `btn` y la marca de Respira. Reutiliza la preferencia visual guardada y las familias tipográficas con fuentes del sistema disponibles localmente.

- Un enlace de alta como `/web/#clave/<token>` o `/web/index.html#clave/<token>` pasa a `/web/restablecer.html#clave/<token>` mediante reemplazo de la entrada de navegación. La página acepta el formato del enlace original, incluidos los tokens históricos admitidos por el servidor.
- Un enlace de recuperación abre `/web/restablecer.html#token=<token>`. El destino del ejemplo `servidor/config/recuperacion.example.php` coincide con el nuevo archivo. Se comprobó también la URL de un correo generado por la fixture local. La configuración privada de producción sigue pendiente de comprobación por el equipo.
- La vista previa del alta demo se abre desde el panel, indica que la cuenta es ficticia y valida y cambia solo su estado en memoria. Una instalación con API configurada no ofrece esa vista previa. La página abierta desde un enlace real muestra indisponibilidad si le falta una API válida.

Se conservan el alta desde administración, la generación o edición de la contraseña inicial, el login con esa contraseña, el carácter voluntario del cambio y el significado de `correo_enviado`. Los plazos siguen siendo 48 horas para alta y 60 minutos para recuperación.

## Contratos usados

| Flujo | Operación | Ruta POST | Campos JSON | Éxito |
|---|---|---|---|---|
| Alta | Validar | `/enlaces/validar` | `token` | `valido: true` |
| Alta | Guardar | `/enlaces/restablecer` | `token`, `clave` | `ok: true` |
| Recuperación | Validar | `/recuperaciones/validar` | `token` | `valido: true` |
| Recuperación | Guardar | `/recuperaciones/restablecer` | `token`, `clave`, `confirmacion` | `ok: true` |

La confirmación se compara localmente en ambos casos. El selector de rutas usa el prefijo del fragmento. El servidor comprueba el propósito del hash, el estado del enlace, la política del rol, el consumo y la revocación. Un rechazo termina en el flujo original. Los endpoints antiguos del servidor quedan disponibles para clientes previos.

## Protección en el navegador

La página lee el fragmento antes de cargar su configuración pública y retira el fragmento mediante `history.replaceState()`. El token reside en una clausura de JS, se envía en el cuerpo JSON y se libera al completar, al invalidar o al salir de la página. La salida limpia los campos y cancela la espera del cliente. Una recarga o un regreso desde el historial sin token muestra cómo volver a abrir el enlace original.

Las peticiones usan `credentials: 'omit'`, `cache: 'no-store'`, `referrerPolicy: 'no-referrer'` y rechazo de redirecciones. No usan la sesión del panel ni guardan el token en almacenamiento del navegador. La sesión previa de otra cuenta permanece disponible. La sesión de la cuenta restablecida queda revocada por el servidor y el acceso normal gestiona la sesión caducada. La página de cambio solo carga recursos locales y no muestra el perfil de la cuenta ni la contraseña guardada.

El servidor de pruebas envía `Cache-Control: no-store` y `Referrer-Policy: no-referrer`. En despliegue, confirmar esas cabeceras para `restablecer.html`, además del `no-store` ya definido por la API. El documento estático no puede imponer por sí mismo la cabecera de caché. Los logs del servidor y de cualquier proxy deben excluir cuerpos de estas peticiones. El navegador o un gestor de contraseñas puede ofrecer almacenar la nueva contraseña a petición del usuario.

## Estados y cambios visibles

- **Comprobando**. Se anuncia la espera y el formulario se mantiene oculto.
- **Válido**. Campos etiquetados, opción para revelar u ocultar las dos contraseñas, texto según el tipo de enlace y aviso sobre el siguiente login. Alta aplica localmente sus requisitos conocidos. Recuperación aplica el mínimo común y deja al backend precisar la regla del rol.
- **Guardando**. Los campos quedan en solo lectura y el botón se desactiva. Se ignoran envíos repetidos. El foco señala el primer campo erróneo y el estado terminal se puede leer con tecnologías de asistencia.
- **Enlace no utilizable**. Caducidad de alta con mensaje propio para 409. Token rechazado, usado, revocado o desconocido con mensaje general. Con 400 de contraseña o confirmación se muestran errores junto a sus campos.
- **Fallo temporal**. Red, 429, 503 y otros fallos conservan un estado reintentable. En 429 se indica esperar. Un fallo de conexión tras enviar la nueva contraseña tiene un mensaje que contempla que el servidor podría haberla guardado.
- **Correcto**. Solo se muestra tras confirmación explícita de la API. Se borran los campos y se ofrecen enlaces a Respira y al acceso Web, con indicación de volver a iniciar sesión desde app o Web según la cuenta.

Respecto a la vista anterior, desaparecen el saludo personal, ID y correo, se añade mostrar/ocultar y se evita recargar para reintentar una validación. El resultado demo se identifica expresamente.

## Verificación con resultados de esta fase

| Comprobación | Resultado |
|---|---|
| `node web/tests/restablecimiento.test.js --browser` | **8/8** grupos correctos, incluida la preparación HTTP y **7 grupos en Microsoft Edge real headless** |
| `npm.cmd test --prefix web` | **8/8** pruebas existentes de series |
| Suites PHP de Fase 3.3 | **154/154** de nuevo, incluyendo alta, cinco roles, caducidad, uso único, roles, límites, carreras SQLite, revocación y preflight |
| Revisión de sintaxis de JS/PHP y diferencias Git | Correcta |

Edge se ejecutó con un perfil temporal y el PHP real en localhost con SQLite desechable y emisores a archivos. Se vio la página de escritorio de alta a 1280 × 900 y de recuperación móvil emulada a 390 × 844. Se verificaron los formatos históricos y nuevos, tráfico POST/JSON, ausencia de token en URL de API y en almacenamiento, consola, campos vacíos/distintos, rechazo de la contraseña previa, teclado, foco, sesión previa, doble envío, éxito con nuevo login, recarga, atrás y separación demo/servidor. El alta se probó también desde el panel conectado. Los estados de red, 429 y 503 de interfaz se inyectaron en Edge. Los límites reales se volvieron a probar en las suites PHP. Se utilizaron cuentas y contraseñas ficticias.

El runner imprime la ubicación temporal de `alta-escritorio.png` y `recuperacion-movil.png`. No se repitieron MariaDB/InnoDB ni compilación Android en esta fase centrada en Web. Quedan pendientes lector de pantalla, Safari, Firefox, dispositivo móvil físico, envío SMTP real y despliegue en Plesk.

## Cómo probarlo localmente

1. En PowerShell abierto en la raíz de Respira, con Node.js 22 y PHP de XAMPP, ejecutar:

   ```powershell
   node web/tests/restablecimiento.test.js --manual
   ```

   Si PHP está en otro lugar, definir `RESPIRA_PHP` y `RESPIRA_PHP_EXT` con las rutas del ejecutable y de sus extensiones. El script activa `pdo_sqlite`, `mbstring` y `openssl` en su proceso y crea una BD nueva en TEMP. El servidor escucha en `127.0.0.1` con un puerto aleatorio. El router proporciona un `config.js` generado en memoria, independiente del archivo privado del proyecto. No usar Live Server para esta comprobación aislada.

2. Abrir **Alta nueva**, **Alta histórica**, **Recuperación** y **Caducado** desde las URLs ficticias impresas. Cuando el formulario se habilite, comprobar que el fragmento ya no aparece. Probar campos vacíos o diferentes, mostrar/ocultar, guardar una contraseña ficticia válida como `CambioQA2027!` y abrir de nuevo el enlace usado. Los dos enlaces históricos pertenecen a la misma cuenta de fixture, así que conviene comprobar el caso caducado antes de consumir el enlace histórico. Para repetir con tokens nuevos, detener y relanzar el script.
3. Para comprobar el acceso Web del panel, usar el mismo origen local y `/web/#acceso` con `admin@example.test` y `InicioQA2026!`. Las cuentas ficticias de alta y recuperación de esta fixture pertenecen a los roles de la app. El runner automatizado verifica su login mediante la API local con las contraseñas nuevas.
4. Probar también en una ventana estrecha y con Tab/Espacio. Terminar con Ctrl+C. El proceso de prueba detiene su servidor y elimina la BD y correos temporales.
5. Para repetir la automatización y obtener capturas, ejecutar `node web/tests/restablecimiento.test.js --browser`. Se usa Edge instalado por defecto en Windows. Con otro Chromium local, ajustar `RESPIRA_BROWSER` a su ruta. El navegador automatizado bloquea los recursos HTTPS externos.

## Pendientes de coordinación y propuesta para Fase 4.2

El equipo debe confirmar la procedencia de tokens históricos indistinguibles, el plan para retirar `/enlaces/{token}` de clientes anteriores, la configuración privada, cabeceras, permisos y HTTPS de Plesk, la ejecución del worker y el paquete de rollback capaz de leer ambos hashes de alta. Los endpoints antiguos aún pueden colocar tokens en logs de acceso de clientes anteriores.

La revocación puede dejar mediciones nuevas con `portador_id=null` si la API recibe una sesión revocada y procesa la petición como anónima. Sigue pendiente de decisión conjunta. También sigue pendiente medir si el acceso a la cuenta al encolar introduce una diferencia temporal observable entre correos conocidos y desconocidos. La igualdad del mensaje y del estado HTTP sí está probada. Mantener la recuperación pública desactivada hasta resolver las condiciones de activación acordadas.

Para Fase 4.2, conectar `RecuperarActivity` únicamente a `POST /recuperaciones` en staging privado. Habilitar el envío cuando corresponda a ese entorno y comprobar espera, pulsación doble, respuesta genérica, 429/503, red y reintento. Después, verificar con correo simulado el paso Android → enlace Web → cambio → reautenticación desde la app. La conexión Android y la activación en producción requieren pasos posteriores separados.
