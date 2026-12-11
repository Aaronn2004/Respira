# Demostración del recorrido con el DHT11

La aplicación principal recibe el DHT11 del nodo `RSP-4F7K` y registra las lecturas con la ubicación del móvil. El firmware de campo ya cargado en la SparkFun sirve para la demostración. La app usa la lectura directa en °C como temperatura ordinaria. En el ensayo original quedó pendiente el contraste con un termómetro. El KY-037 continúa disponible en voltios de diagnóstico en Respira Campo. La app y la web principales conservan el ruido simulado.

## Para la persona encargada de Plesk

1. Actualizar con la misma revisión `api/index.php`, `logica/Cuentas.php`, `logica/Logica.php`, `web/index.html`, `web/js/app.js` y `web/js/series.js`. Conservar la configuración de la instalación.
2. Si ya está aplicado `servidor/bd/actualizar_puntos_minuto.sql`, esta integración funciona con la base existente. Las lecturas antiguas entran en el mapa y el historial mediante su tipo almacenado `temp`.
3. Verificar que la API devuelve `tipo: "minutos"` en `/mapa-calor` y hacer un trayecto con el sensor. Al pulsar «Terminar», comprobar sus promedios por minuto en el mapa público con el filtro «Temperatura».

## Para la demostración

1. Alimentar la cápsula con su batería y activar Bluetooth, ubicación precisa y datos móviles. Abrir **Respira**, entrar con la cuenta del préstamo e iniciar el recorrido desde **Sensor** con `RSP-4F7K`.
2. Recorrer unos minutos dentro del **Parc del Clot de la Mota**, en Gandia. Comprobar en Sensor que el nodo está al alcance, aparece la temperatura y aumentan los envíos confirmados. Si hay pendientes, recuperar la conexión y esperar el envío antes de la presentación.
3. Terminar el recorrido. En el mapa público, elegir **Temperatura** y tocar un punto del trayecto para ver la media de ese minuto. Abrir el parque y su historial para ver los agregados de la zona.

El historial de zona da prioridad a las temperaturas medidas frente a las simuladas en el mismo periodo.
