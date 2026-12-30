# S04-T03 · Representar las medias por zonas en un mapa interpolado

**Autor** Bowen Xiang · **Equipo** Nodia · **Proyecto** Respira · **Sprint** 4
**Plataforma** Android · **Rama** `feature/android-heatmap` · **Base** `3130421`

## Objetivo y criterios de aceptación

El mapa permite comparar la media de cada zona con las variaciones locales de una magnitud durante las últimas 24 horas.

| Criterio | Resultado y alcance de la evidencia |
|---|---|
| 1. Calcular la media de cada zona para el tipo seleccionado y representar los valores por intervalos de color. | Cumplido en la aplicación. La etiqueta muestra la media del servidor y su nivel. El color del terreno representa la estimación local. En el teléfono se observaron medias de nivel Bajo. |
| 2. Probar 50 m, ajustar la distancia a la distribución de las mediciones y distinguir cambios dentro de una zona. | Se probaron cuatro radios con datos sintéticos. Se eligieron 45 m y se observaron variaciones dentro del parque en el teléfono. Queda por medir el error con una campaña de sensores de referencia. |
| 3. Actualizar el mapa al cambiar de tipo y comprobar la correspondencia entre colores, leyenda y niveles. | Se comprobaron los seis indicadores en el teléfono y los límites de los tres niveles en pruebas automáticas. El cambio rápido de indicador no dejó colores residuales en la revisión manual. |

## Uso y flujo de datos

En **Sensores**, **Puntos** muestra los minutos publicados con círculos de unos 20 m y etiquetas del periodo horario de la zona. Es el modo inicial y el único disponible para **General**, que combina indicadores sin una unidad física común.

En **Mapa de calor**, la superficie representa estimaciones locales y las etiquetas muestran la media de 24 h. A partir del zoom 17, la etiqueta se reduce a un punto de color. Se puede tocar el punto o mantener pulsada la zona para abrir su ficha. Al tocar cerca de una muestra se consulta la media del minuto publicado. La ruta personal se dibuja en una capa independiente.

```mermaid
flowchart TD
    BD[(medicion)] --> Z["GET /zonas"]
    BD --> M["GET /mapa-calor?horas=24"]
    Z --> A["Zona.media24h · por magnitud"]
    A --> E["Etiqueta y nivel de la zona"]
    M --> C["MapaCalor · minutos públicos"]
    C --> P["Puntos"]
    C --> F["CampoCalor · filtro por magnitud"]
    F --> I["InterpoladorCalor · celdas y núcleo gaussiano"]
    I --> S["EscalaCalor"]
    S --> T["TeselasCalorContinuo · PNG transparente"]
    S --> L["Leyenda"]
    E --> G["Google Maps"]
    P --> G
    T --> G
    R["Ruta privada"] --> G
```

La [lógica del servidor](../../servidor/logica/Logica.php) y el [fragmento de Android](../../android/app/src/main/java/com/nodia/respira/ui/MapaFragment.java) usan tres agregaciones diferentes.

| Dato | Cómo se calcula |
|---|---|
| Media de zona | `zonas()` calcula `AVG(valor)` de los registros de la zona, la magnitud y el origen en las últimas 24 h. Prioriza el grupo real si existe y, en su defecto, usa el simulado. Android lee `media_24h`. |
| Media por minuto | `mapaCalor()` agrupa por minuto de recorrido terminado para cada nodo y por zona y minuto para los datos simulados. Cada magnitud tiene su propia cuenta de valores. Se publican hasta 6.000 puntos. |
| Estimación local | Se combinan los valores representativos de las celdas próximas. El recuento `n` del punto no pondera la interpolación. Una zona puede tener media aunque falte cobertura local. |

## Interpolación

[InterpoladorCalor](../../android/app/src/main/java/com/nodia/respira/ui/mapa/InterpoladorCalor.java) descarta coordenadas inválidas y valores ausentes o no finitos. Conserva los ceros y las temperaturas negativas. Primero promedia las muestras de cada posición. Después agrupa las posiciones en una rejilla cartesiana geocéntrica fija de 15 m de lado. Cada posición aporta el mismo peso a la media de la celda. El centro representativo se proyecta de nuevo sobre la esfera terrestre.

Para un punto $p$, la estimación es la media ponderada de las celdas a distancia geográfica $d_i < R$.

$$
\hat v(p) = \frac{\sum_i w_i v_i}{\sum_i w_i},
\qquad w_i = \exp\left(-\frac{d_i^2}{2\sigma^2}\right)t_i^2(3-2t_i),
\qquad t_i = \min\left(1,\max\left(0,\frac{R-d_i}{b}\right)\right)
$$

$v_i$ es la media de la celda, $R=45$ m el radio máximo, $\sigma=15$ m la escala gaussiana y $b=15$ m el ancho de transición. El peso disminuye suavemente en los últimos 15 m. Se exigen dos celdas. La distancia a la segunda más cercana regula la opacidad del borde. Sin cobertura suficiente, el píxel queda transparente.

### Comparación de radios

Ensayo sintético con 261 muestras, tres focos, una cuadrícula de consulta de 1 m y una misma vista de 801 × 451 posiciones. Solo cambió el radio. La cobertura cuenta las posiciones con estimación. La franja de control sin muestras ocupa los metros 350–390 al este y 65–265 al norte del origen. Se considera visible una opacidad relativa de al menos el 15 % en este ensayo.

| Radio | Cobertura total | Franja con estimación | Franja visible | Máximo local | 50.000 consultas |
|---|---:|---:|---:|---:|---:|
| [30 m](imagenes/S04-T03/02-radio-30m.png) | 30,10 % | 0,00 % | 0,00 % | 36,45 °C | 80,10 ms |
| [45 m](imagenes/S04-T03/02-radio-45m.png) | 38,14 % | 0,95 % | 0,00 % | 34,44 °C | 136,28 ms |
| [50 m](imagenes/S04-T03/02-radio-50m.png) | 40,91 % | 8,28 % | 2,48 % | 34,20 °C | 148,16 ms |
| [75 m](imagenes/S04-T03/02-radio-75m.png) | 55,61 % | 73,96 % | 66,17 % | 33,94 °C | 260,30 ms |

Con 45 m se ganó cobertura frente a 30 m y la franja de control quedó por debajo del umbral de visibilidad. Pasar a 50 m añadió 2,77 puntos porcentuales de cobertura y empezó a colorear la franja. Con 75 m se conectaron sectores separados. Los tiempos corresponden a otra prueba con 6.000 muestras en una JVM de escritorio, tras el calentamiento y tomando la mediana de siete rondas. El rendimiento del teléfono requiere una medición independiente.

Las imágenes del ensayo usan una escala experimental de 15–35 °C. Los valores extremos pueden saturar esa escala. En el parque de 54 muestras, cada franja contiene 18 posiciones. La media conjunta es 26,67 °C. A 50 m se obtuvieron 20,11 °C al norte, 25,11 °C en el centro y 34,77 °C al sur.

![Tres franjas de temperatura en un parque sintético](imagenes/S04-T03/03-parque-tres-franjas-50m.png)

Tres minutos con 20, 20 y 35 °C en una posición dan 25 °C. Eliminar el segundo 20 elevaba la media a 27,5 °C. El ensayo siguiente admite una celda para aislar el efecto. En producción se requieren dos. La API pública omite la hora y el identificador de cada registro, por lo que la aplicación conserva los minutos repetidos.

![Efecto de conservar las lecturas repetidas](imagenes/S04-T03/04-repeticiones-antes-despues.png)

## Indicadores y procedencia

[EscalaCalor](../../android/app/src/main/java/com/nodia/respira/ui/mapa/EscalaCalor.java) comparte los colores de las teselas y la leyenda. Los cortes de [Magnitud](../../android/app/src/main/java/com/nodia/respira/datos/Magnitud.java) son fijos al desplazar o ampliar el mapa. El límite inferior de cada intervalo está incluido.

| Magnitud | Unidad | Bajo | Medio | Alto |
|---|---|---|---|---|
| Temperatura | °C | <25 | 25 a <32 | ≥32 |
| Ozono | ppm | <0.060 | 0.060 a <0.090 | ≥0.090 |
| Ruido | dB | <55 | 55 a <65 | ≥65 |
| NO₂ | µg/m³ | <40 | 40 a <200 | ≥200 |
| SO₂ | µg/m³ | <125 | 125 a <350 | ≥350 |
| CO | mg/m³ | <4 | 4 a <10 | ≥10 |

- **Datos sintéticos.** Los conjuntos de [prueba](../../android/app/src/test/java/com/nodia/respira/ui/mapa/DatosCalorPrueba.java) permiten repetir los ensayos fuera del servidor.
- **Datos simulados.** El servidor genera los tres gases adicionales. El indicador global `simulado` permite avisar de que el lote incluye simulaciones. Para ruido se aceptan en la capa interpolada los minutos de un lote simulado que también incluyen un gas exclusivo del simulador. La media de ruido exige origen simulado en la zona.
- **Mediciones reales.** Son registros de sensores. Los minutos públicos excluyen recorridos en curso. El origen de cada minuto de temperatura u ozono queda indeterminado en los lotes mixtos.
- **Estimaciones por interpolación.** Son valores derivados de los minutos cercanos. El usuario puede consultar por separado el dato publicado próximo.

## Rendimiento y ciclo de vida

[TeselasCalorContinuo](../../android/app/src/main/java/com/nodia/respira/ui/mapa/TeselasCalorContinuo.java) trabaja con una instantánea por indicador y una caché LRU de 4 MiB. Los hilos de Maps consultan un índice espacial. Las teselas PNG de 256 × 256 comparten muestras de borde en Web Mercator. La malla pasa de 257 a 129 y a 65 muestras por lado según el zoom. Por debajo de 13 se pide acercar el mapa.

El mapa solicita datos cada 60 segundos mientras está activo. El repositorio conserva el lote anterior ante un fallo, descarta respuestas de minutos desfasadas y evita sustituir un lote idéntico. Al cambiar de indicador o de lote se cierra el proveedor anterior. Al destruir la vista se liberan también los listeners del mapa.

## Verificación y límites

- **Automatización.** Pasaron 228 pruebas unitarias, incluidas 27 de interpolación, 7 de campo y escala y 5 de datos del mapa. Se generaron el APK de depuración y el de instrumentación. En el emulador pasaron las dos pruebas de [controles y teselas](../../android/app/src/androidTest/java/com/nodia/respira/ui/mapa/TeselasCalorContinuoTest.java) con un paquete aislado.
- **Dispositivo físico.** Bowen Xiang verificó los seis indicadores, ambos modos, el cambio a Comunidad, el acceso a la ficha mediante punto y pulsación prolongada, la reducción y recuperación de etiquetas, la leyenda y su diálogo, ambos temas y la conservación del modo y del indicador al girar. Durante 125 segundos en reposo no observó parpadeos ni desplazamientos. Las medias vistas fueron de nivel Bajo. Los niveles Medio y Alto se comprobaron principalmente con datos sintéticos y pruebas automáticas.
- **Actualización automática.** En una sesión posterior más larga, Bowen observó un breve parpadeo del mapa en una ocasión. La aplicación siguió funcionando con normalidad. La causa del parpadeo sigue sin confirmarse.
- **Pantalla horizontal.** El equipo ha priorizado el diseño en vertical. En horizontal queda poco espacio para el mapa. Se redujeron los márgenes y el relleno vertical sin cambiar el tamaño de los botones ni bloquear el giro. La revisión visual en el teléfono tras este ajuste sigue pendiente.
- **Cobertura.** Dos posiciones distintas pueden quedar en la misma celda o demasiado lejos entre sí. La API omite la zona de cada minuto y el radio puede cruzar límites entre parques. La selección de ruido depende de que el servidor siga separando los orígenes y reservando los tres gases al simulador. Puede excluir minutos simulados sin esos gases.
