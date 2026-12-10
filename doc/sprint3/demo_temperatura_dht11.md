# Demostración del recorrido con el DHT11

La aplicación principal recibe el DHT11 del nodo `RSP-4F7K` y registra las lecturas con la ubicación del móvil. El firmware de campo ya cargado en la SparkFun sirve para la demostración. La presentación muestra «Temperatura DHT11» y la base de datos conserva la procedencia. Se usó la lectura directa en °C, pendiente de contraste con un termómetro. El KY-037 continúa disponible en voltios de diagnóstico en Respira Campo. La app y la web principales conservan el ruido simulado.

## Para la persona encargada de Plesk

1. Identificar la revisión desplegada y guardar copias de los archivos afectados y de la base de datos. El cambio parte de `f97f934`. Si el sitio usa una revisión distinta, integrar el parche sobre ella conservando los cambios del equipo y comprobarlo en su copia de pruebas.
2. Ejecutar `servidor/bd/actualizar_temperatura_directa.sql` en la base de Respira **antes de actualizar PHP**. Si `api/config.php` tiene un prefijo de tablas, aplicarlo al nombre `medicion` en el SQL. La columna nueva se añade con valor predeterminado 0.
3. Publicar `api/index.php`, `logica/Cuentas.php`, `logica/Logica.php`, `web/js/app.js` y `web/js/series.js` de la revisión integrada. Conservar los archivos de configuración de la instalación y sus credenciales. Mantener el SQL fuera del directorio web.
4. Habilitar la entrada `'temperatura_directa' => true,` en el array existente de `api/config.php`. Comprobar que [el estado de la API](https://ablabla.upv.edu.es/respira/api/index.php/estado) devuelve `"temperatura_directa":true` y que la web abre su mapa e historial.
5. Hacer una prueba desde la app con el préstamo operativo. Comprobar que `/zonas` devuelve `temperatura_directa: true` en el detalle de temperatura de la zona y que `/zonas/clot/serie?magnitud=temp&periodo=24h` lo indica en el tramo correspondiente si el paseo se hizo en el Clot. Si hay una lectura ordinaria disponible en ese tramo, esa lectura tiene prioridad.

La opción controla nuevas admisiones. Para revertir el despliegue, deshabilitarla y restaurar los archivos de la revisión anterior. Puede dejarse la columna añadida para preservar los registros.

## Para la demostración

1. Alimentar la cápsula con su batería y activar Bluetooth, ubicación precisa y datos móviles. Abrir **Respira**, entrar con la cuenta del préstamo e iniciar el recorrido desde **Sensor** con `RSP-4F7K`.
2. Recorrer unos minutos dentro del **Parc del Clot de la Mota**, en Gandia. Comprobar en Sensor que el nodo está al alcance, aparece la temperatura y aumentan los envíos confirmados. Si hay pendientes, recuperar la conexión y esperar el envío antes de la presentación.
3. Terminar el recorrido. En **Mapa → Temperatura**, mostrar el trazado privado y el valor del parque. Abrir el parque y su historial para ver el tramo de temperatura. En la web, abrir **Mapa → Temperatura → Parc del Clot de la Mota → Ver historial**. La web muestra el agregado de la zona, y el móvil conserva el trazado privado.

El mapa y el historial de zona eligen la temperatura DHT11 antes que la simulada en el mismo periodo. Se conservan las simulaciones de las demás magnitudes, la prioridad de las lecturas ordinarias y el filtro de privacidad del mapa de calor.
