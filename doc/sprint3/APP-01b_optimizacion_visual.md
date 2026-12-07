# APP-01b · Fase 4.3 · Optimización visual y UX

## Alcance y estado de Git

El 7 de diciembre de 2026 la rama `integration/APP-01b-correo` empezó limpia en `9fc3ca8`, el commit de Fase 4.2 sobre `3bbbfe6`. Después de `git fetch origin`, `origin/arr` continuó en `20edc44`. La revisión se entrega en la misma rama y con el mismo HEAD, con cinco archivos modificados y este informe nuevo en el árbol de trabajo, sin preparar ni confirmar.

Esta fase continúa la aceptación manual comunicada por el usuario para los flujos Android de vecino y trabajador y para los cuatro enlaces Web. Esas comprobaciones previas no se contabilizan como pruebas de Fase 4.3. Se revisaron los cuatro informes anteriores del Sprint 3 para conservar los contratos y decisiones ya acordados.

## Diseño original y causa de las diferencias

La portada y la cabecera de acceso municipal usan `tv-marca` sobre `tv-nav`, con símbolo de 26 × 26 px, tamaño de texto adaptable de 1.125 a 1.25 rem, peso 600, separación de 9 px y centro vertical en una barra de 65 px. Su familia efectiva se resuelve desde `--tv-sans` y `--f-body`. La versión anterior de `restablecer.html` usaba el símbolo de 32 × 32 px y la clase `logo`, que aplica `--f-display`, peso 800, tamaño fijo de 22 px y separación de 10 px, dentro de otra barra. Esa diferencia explica el texto más grueso.

El título heredaba `contenido-cabecera h1`, pensado para páginas informativas con un tamaño de hasta 4.75 rem. La tarjeta tenía ancho máximo, pero se quedaba alineada al borde izquierdo del contenedor general. El enlace válido y el éxito eran párrafos con poca diferenciación respecto del resto.

Se revisaron la portada, la entrada municipal, los patrones de campo y botón, los iconos y los temas de Web y Android. No se encontró un libro de estilo o diseño HIFI versionado en el repositorio. La referencia fue lo que ya usa el producto, en particular `styles.css`, `contenido-ux.css`, `app.js` y los componentes `Ui` y Material de Android.

## Cambios realizados

| Archivo | Cambio |
|---|---|
| `web/restablecer.html` | Usa `tv/tvh/tv-nav/tv-marca` y el símbolo local de Respira con las mismas dimensiones que en la portada |
| `web/css/contenido-ux.css` | Estilos acotados a `clave-pagina` y `clave-tarjeta` para centrar contenido, ajustar tipografía, integrar controles y presentar los estados |
| `web/js/restablecimiento.js` | Marcado del formulario, iconos, indicaciones de estado, visibilidad independiente y foco de confirmación |
| `web/index.html` | Versiona los dos recursos modificados que también usa la vista previa de demostración |
| `web/tests/restablecimiento.test.js` | Amplía la regresión local con medidas de marca, ojos y teclado, estados, temas, tamaño y contraste, y genera capturas |
| `doc/sprint3/APP-01b_optimizacion_visual.md` | Informe e instrucciones de revisión |

La cabecera reutiliza el símbolo SVG del favicon, que contiene los mismos trazos que `SYM()`. La prueba de navegador compara altura, margen izquierdo, tamaño del símbolo, familia CSS, peso, tamaño de texto, separación y alineación con la portada. Las fuentes web remotas de la portada no se cargan en restablecimiento. Allí la misma cadena de familias usa la fuente local disponible, por lo que un navegador con Figtree descargada en la portada puede mostrar pequeñas diferencias de dibujo.

El contenido se centra con un máximo de 36 rem incluidos los márgenes interiores. El título tiene un máximo de 2.25 rem. La tarjeta adopta `card`, `field`, `input`, `btn`, `hint` y el contenedor `acceso-clave` del login. El escudo, la marca de confirmación y el aviso reutilizan trazos de los iconos existentes. Los dos ojos SVG usan el mismo estilo lineal, sin biblioteca adicional.

Cada ojo es un botón de 44 × 44 px como mínimo, con verbo accesible actualizado y relación con su campo. Las dos contraseñas comienzan ocultas. La activación conserva valor y selección. Si el usuario venía editando con el puntero, el foco vuelve al campo. Con teclado permanece sobre el botón accionado. `autocomplete="new-password"` se mantiene en ambos campos.

| Estado | Presentación |
|---|---|
| Comprobando | Texto anunciado, indicador discreto y espacio reservado. El formulario permanece oculto |
| Válido | «El enlace es válido.» con confirmación y un fondo suave |
| Errores de campo | Mensaje al lado del campo y foco en el primero. Se preserva lo escrito |
| Guardando | Indicador, texto de proceso y controles inactivos durante la misma espera existente |
| Enlace no utilizable | Aviso con texto y orientación para volver al correo o solicitar ayuda. El vencimiento identificado conserva su mensaje específico |
| Red, 429 y 503 | Avisos con icono y las instrucciones o reintentos que permite la fase anterior |
| Éxito | «Contraseña actualizada», confirmación visible y foco en el encabezado. Se ofrecen «Volver a Respira» e «Ir al acceso web». El texto explica que corresponde iniciar sesión de nuevo en la app o la Web según la cuenta |

El indicador respeta la preferencia de movimiento reducido. La preferencia claro/oscuro se aplica al arrancar con la clave existente `respira-tema`. Se utilizan los colores del tema y etiquetas, iconos o texto para que el significado no dependa del color.

La pantalla Android se revisó en código. Conserva el scroll y los márgenes de `Ui.pantalla`, los campos Material, el correo de cuenta seleccionable y de solo lectura, la espera y la región de accesibilidad del resultado. El mensaje 202 comunica aceptación. La revisión no justificó modificar ningún recurso ni clase Android.

## Límites funcionales y de seguridad

Los cuatro POST/JSON, sus campos y la autoridad del servidor sobre contraseñas y propósitos conservan el contrato de Fase 4.1. El código de captura, borrado del fragmento, estado en memoria, `no-referrer`, `no-store`, cancelación y espera de red se mantiene. Los cambios de presentación reutilizan las mismas validaciones, el mismo bloqueo de doble envío y las mismas respuestas de error. Se mantiene la limpieza de los campos al cerrar o confirmar un enlace.

El único almacenamiento del navegador que consulta esta vista es la preferencia de tema ya existente. Los tokens siguen fuera de la URL de API y del almacenamiento persistente. El backend, SQL, SMTP, cola, worker y reglas de sesión conservan el estado de la rama base, incluida la recuperación pública desactivada por defecto.

## Pruebas ejecutadas

| Comprobación | Resultado |
|---|---:|
| `node web/tests/restablecimiento.test.js --browser` | **8/8** grupos correctos, 7 ejecutados en Edge real headless |
| `npm.cmd test --prefix web` | **8/8** pruebas existentes |
| PHP relevante en SQLite temporal y HTTP local | **102/102** casos de Cuentas, API, Recuperacion, RecuperacionApi, CorreoRecuperacion, RecuperacionColaApi y SeguridadIntegrada |
| Sintaxis JS, `git diff --check` y espacios del informe nuevo | Correctos |

El navegador abrió alta nueva e histórica, recuperación voluntaria y enlace caducado. Verificó espera previa a la validación, error por campos vacíos o distintos, 400 real de contraseña anterior, éxito, reutilización rechazada, recarga, atrás, navegación hacia Respira, teclas Tab y Espacio, foco, selección preservada, sesión ajena y ausencia de tokens en rutas, consola y almacenamiento. Los errores de red y 429/503 de interfaz se inyectaron localmente. Las suites PHP comprobaron el contrato real de límites y disponibilidad.

Se comprobó escritorio a 1280 px, tableta a 768 px y móviles a 320, 360 y 390 px, además de fuente raíz al 200 % en 320 px. Las pruebas comprobaron que no hay desplazamiento horizontal, objetivos de al menos 44 × 44 px y contraste de texto de al menos 4.5:1 en ayuda, estado válido y botón principal en ambos temas. Las capturas se inspeccionaron visualmente. La primera iteración del test tuvo un selector mal escapado en la comprobación de navegación del éxito. Se corrigió el selector y se volvió a ejecutar el grupo completo.

Queda pendiente comprobar lectores de pantalla, Safari y Firefox, zoom nativo y teclado virtual en un teléfono. Esta fase mantuvo Android y backend intactos, por lo que no se repitieron builds Android, pruebas instrumentadas ni MariaDB.

## Capturas e instrucciones de revisión

Las imágenes de esta ejecución están en `C:/Users/xiangbw/AppData/Local/Temp/respira-web-capturas-Khr1IZ`.

| Imagen | Vista |
|---|---|
| `alta-escritorio.png` | Alta nueva de trabajador, 1280 × 900 |
| `recuperacion-escritorio.png` | Recuperación voluntaria, 1280 × 900 |
| `recuperacion-movil.png` | Recuperación voluntaria, 390 × 844 |
| `contrasena-actualizada.png` | Confirmación y opciones de continuación, 1280 × 900 |
| `enlace-caducado.png` | Aviso y retorno, 390 × 844 |
| `recuperacion-oscuro.png` | Recuperación en modo oscuro, 390 × 844 |

1. Abrir PowerShell en la raíz y ejecutar `node web/tests/restablecimiento.test.js --manual`. Requiere Node 22 y PHP local con SQLite. La fixture genera su propia configuración ficticia. El servidor escucha en loopback y el correo se guarda en archivos temporales.
2. Abrir los cuatro enlaces impresos. Probar primero el caducado y el histórico antes de consumir el histórico, porque ambos corresponden al mismo usuario. Usar contraseñas ficticias distintas, alternar los ojos y corregir la confirmación. Guardar con una contraseña válida como `CambioQA2027!` y abrir otra vez el enlace usado. Recargar sin fragmento y verificar la indicación para volver al correo.
3. En el mismo origen, abrir `/web/#inicio` y cambiar el tema con el botón original. Después abrir un enlace válido. Usar las herramientas de dispositivo del navegador para revisar 320, 360, 390 y 768 px, ampliar texto y recorrer el formulario con Tab y Espacio.
4. Terminar con Ctrl+C. Para repetir con nuevos tokens y capturas, ejecutar `node web/tests/restablecimiento.test.js --browser`. Edge usa perfil temporal y bloquea recursos externos. El script imprime el nuevo directorio de imágenes.

## Antes de Fase 5

Queda la aceptación visual del usuario. También se mantienen las decisiones del equipo sobre compatibilidad histórica, retirada de rutas legadas, rollback, rutas privadas, worker, política de logs y configuración de Plesk. El riesgo de mediciones posteriores a revocación con `portador_id=null` sigue pendiente de coordinación con Álvaro y el equipo. La revisión de diferencias temporales entre solicitudes conocidas y desconocidas conserva el estado de Fase 4.2. Esta entrega termina en Fase 4.3.
