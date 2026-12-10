# Historias de usuario: sensores, gases simulados y carcasa

Gases elegidos: NO₂, SO₂ y CO, los que mide la única estación oficial de Gandia (46131002, urbana de tráfico) además del ozono. Fuente: Generalitat Valenciana, evaluación de la calidad del aire 2024, zona ES1011 Bética-Serpis (área costera).

## Sensores del nodo

SEN-01 · Medir ozono real con el nodo
Como ciudadano, quiero ver el ozono medido de verdad por el nodo, para saber cómo está el aire en esa zona y no solo una simulación.

1. El sensor SPEC de O₃ con su front-end se lee por la entrada analógica del nRF52840 y se convierte a ppm con dos ajustes de calibración: el cero, con lectura en aire limpio, y la sensibilidad que trae la etiqueta del sensor. Los dos ajustes se pueden cambiar sin reescribir el programa.
2. La lectura se envía por iBeacon (major = tipo O₃, minor = valor codificado), la app la retransmite y el servidor la guarda con origen «real».
3. Una lectura imposible (negativa o por encima del máximo del sensor) se descarta y no se publica. La etiqueta «Real» solo se muestra después de comparar al menos 24 h con la estación oficial de Gandia y comprobar que sigue la misma tendencia.

SEN-02 · Medir la temperatura real con el nodo
Como ciudadano, quiero ver la temperatura real del nodo, para saber si hace demasiado calor en el parque.

1. El valor se envía en °C con un decimal.
2. Se aplica un ajuste de desvío medido contra un termómetro de referencia. El sensor va a la sombra y con paso de aire, para no medir el calor de la carcasa.
3. Los valores fuera de −10 a 60 °C se descartan y no se publican.

SEN-03 · Medir el ruido con el nodo o simularlo si no funciona
Como ciudadano, quiero ver el nivel de ruido del nodo, para saber si una zona es tranquila; si el sensor no funciona bien, quiero que el ruido se simule y se indique claramente.

1. El ruido se envía en dB(A) aproximados, calculados a partir del micrófono y calibrados contra un sonómetro de referencia.
2. Si al final del sprint no hay sensor, o en la prueba se desvía más de ±5 dB del sonómetro, el ruido de ese nodo pasa a simulado. Esa decisión queda escrita en el sprint review.
3. El ruido simulado lleva siempre la marca «S» y la etiqueta «Simulado» en el mapa, la ficha y el historial, nunca «Real». Pasar de simulado a real solo requiere cambiar la configuración del nodo en el servidor, sin tocar la web ni la app.

SEN-04 · Comprobar un nodo antes de instalarlo
Como técnico municipal, quiero comprobar un nodo antes de instalarlo, para no publicar lecturas de un sensor mal montado.

1. Conectado por USB, el nodo muestra cada pocos segundos la lectura en bruto y la convertida de cada sensor.
2. En el panel se ve, por nodo y magnitud, si el dato es real o simulado y cuándo llegó la última lectura.
3. Un nodo nuevo no publica datos reales hasta que el técnico marca la calibración como hecha.

## Ampliación de gases (simulados)

GAS-01 · Consultar NO₂, SO₂ y CO
Como ciudadano, quiero consultar NO₂, SO₂ y CO además del ozono, la temperatura y el ruido, para conocer los contaminantes más habituales en Gandia.

1. El selector del mapa, la ficha y la lista incluyen las seis magnitudes con su unidad: NO₂ y SO₂ en µg/m³ y CO en mg/m³.
2. Los tres gases llevan siempre la etiqueta «Simulado», y la ficha indica que el nodo no tiene sensor para ellos.
3. No se pueden crear alertas ni ganar puntos con estos gases, porque no son mediciones.

GAS-02 · Simular gases con valores creíbles para Gandia
Como product owner, quiero que los gases simulados tengan valores con sentido para Gandia, para que la demostración sea creíble.

1. NO₂ con valores de unos pocos µg/m³ a varias decenas, en línea con la media anual de la estación oficial. Sube en las horas punta (8–9 h y 19–21 h) y baja en fin de semana.
2. SO₂ muy bajo y estable (normalmente por debajo de 10 µg/m³). CO de décimas de mg/m³, que no supera 1 mg/m³ salvo en picos de tráfico.
3. Las zonas de barrio y tráfico tienen más NO₂ y CO que las playas y los parques, y un mismo instante da siempre el mismo valor, también en el historial.

GAS-03 · Ver el historial de los gases nuevos
Como ciudadano, quiero ver el historial de NO₂, SO₂ y CO de una zona, para ver cómo cambian a lo largo del día.

1. El historial (24 h, 7 días, 30 días) admite los tres gases.
2. La gráfica y la tabla muestran el aviso de que son datos simulados y no sirven para sacar conclusiones.
3. La comparación entre zonas, si se usa, solo compara el mismo gas.

GAS-04 · Explicar qué es cada gas nuevo
Como ciudadano, quiero una explicación de cada gas nuevo, para entender qué significa su valor.

1. Para cada gas se explica qué es, de dónde sale en La Safor (sobre todo del tráfico y de la combustión) y qué efectos tiene.
2. Se indican los niveles Bajo, Medio y Alto con su fuente oficial.
3. Se recuerda que en Respira estos gases son simulados y que los datos oficiales están en la red valenciana de vigilancia de la calidad del aire.

GAS-05 · Activar o desactivar los gases simulados
Como técnico municipal, quiero que los gases nuevos se puedan desactivar sin tocar el código, para quitarlos si el product owner no los quiere en la demostración.

1. Hay una opción en la configuración del servidor que activa o desactiva los gases simulados.
2. Si están desactivados, desaparecen del selector, la ficha y el historial.
3. Activarlos o desactivarlos no borra ni cambia los datos de ozono, temperatura y ruido.

## Carcasa del nodo

CAR-01 · Diseñar el modelo 3D de la carcasa
Como vecino que lleva un sensor prestado, quiero una carcasa cómoda y ligera que proteja la placa y los sensores, para colgarla de la mochila sin preocuparme de que se estropee.

1. El modelo 3D (archivo fuente y STL) aloja la placa SparkFun Pro nRF52840 Mini, el sensor SPEC de O₃ con su front-end, el sensor de temperatura, el micrófono y la batería. Cada pieza va fija, sin holgura, y la batería se puede cambiar y cargar por USB sin desmontar los sensores.
2. Los sensores toman el aire de fuera por aberturas en laberinto o con membrana transpirable. El de temperatura queda separado de la batería y de la placa, para que su calor no altere la medida.
3. Se imprime en PETG o ASA, no en PLA, que se deforma al sol. Pesa como máximo 150 g con todo montado y lleva un enganche para mochila o bolso.

CAR-02 · Verificar que la carcasa resiste golpes y lluvia
Como técnico municipal, quiero verificar que la carcasa resiste golpes y lluvia, para prestar sensores que no se rompan ni se mojen por dentro.

1. Golpes: la carcasa cerrada, con todo dentro, cae 10 veces desde 1,2 m sobre suelo duro, por distintas caras y esquinas. Después no tiene grietas, no se abre y el nodo sigue enviando lecturas.
2. Lluvia: recibe agua pulverizada desde todas las direcciones durante 10 minutos, equivalente a IPX4. Un papel indicador colocado dentro sale seco y el nodo sigue funcionando.
3. El resultado de cada prueba queda registrado con fotos, fecha, versión del modelo y «supera» o «no supera». Si no la supera, se corrige el modelo y se repite antes de prestar ningún sensor.

## Pendiente de decidir

- Niveles propuestos para los gases (confirmar con el product owner): NO₂ Medio desde 40 µg/m³ y Alto desde 200 µg/m³; SO₂ Medio desde 125 µg/m³ y Alto desde 350 µg/m³; CO Medio desde 4 mg/m³ y Alto desde 10 mg/m³.
- El sensor de O₃ también reacciona al NO₂ (sensibilidad cruzada): por eso SEN-01 exige comparar con la estación oficial antes de mostrar «Real».
- Añadir gases obliga a ampliar las magnitudes fijas (`o3`, `temp`, `ruido`) en la base de datos, el simulador, la web y la app.

## Estado de la ampliación de gases (08/12/2026)

Hecho GAS-01 a GAS-04 en servidor, web y app (sin commit en `feature/contrasena-segura`):

- Servidor: `Logica::GASES` (no2, so2, co) en `/zonas`, `/zonas/{id}/serie` y `/mapa-calor`; `Simulador::gas()` con valores para Gandia (picos de tráfico, menos el fin de semana, más en barrios); un nodo real no puede enviarlos; sin alertas ni puntos. Para Plesk: `servidor/bd/actualizar_gases.sql`.
- Web: selector del mapa, lista, ficha, historial y comparación, mapa de calor, guía de valores, «Qué significa cada color», efectos en la salud y portada. Siempre con la etiqueta «Simulado».
- App: `Magnitud.NO2/SO2/CO` (`simulada`), mapa y mapa de calor, ficha de zona y evolución, guía y efectos. Sin chip en Alertas ni en «Mi sensor».
- Los gases no entran en el estado general de las zonas (solo cuenta lo que mide el nodo).

Pendiente: GAS-05 (desactivar los gases desde la configuración) y confirmar los cortes con el product owner.
