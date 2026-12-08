# APP-01b · Compatibilidad pendiente con Chrome 107 en Android

En la prueba anterior con un teléfono Android, Chrome `107.0.5304.105` cargó el HTML del restablecimiento y la ruta de estado de la API por HTTPS. Al abrir el enlace de recuperación, la página mostró un error genérico de conexión antes de enviar el `POST` de validación. Reintentar reprodujo el síntoma. El recorrido equivalente funcionó en Edge de escritorio.

[`restablecimiento.js`](../../web/js/restablecimiento.js#L74) combina señales mediante `AbortSignal.any()`. Chrome incorporó esa función en la versión 116. Si falta, la construcción de los argumentos de `fetch` falla y el bloque `catch` presenta el aviso genérico. En el diagnóstico se reprodujo el resultado con una llamada `fetch` simulada, y el proxy QA recibió correctamente un `POST` JSON de prueba cuando se envió desde un cliente compatible. [Publicación de Chrome 116](https://developer.chrome.com/blog/chrome-116-beta#abortsignalany).

La Fase 4 conserva el transporte actual. Las pruebas Web en Edge y las pruebas de API en el emulador cubren el flujo y la política de contraseña. El recorrido en Chrome 107 sigue pendiente de una corrección independiente.

Para esa corrección, sustituir la composición de señales por un `AbortController` por petición con cancelación al abandonar la página y un temporizador de 15 segundos. Limpiar el temporizador y su listener al terminar. Probar validación, restablecimiento, reintento y alta en Chrome 107 y Edge, conservando TLS y el transporte del token en el cuerpo JSON.
