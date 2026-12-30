# S04-T06 · Ampliar la variedad de los datos simulados

**Autor** Bowen Xiang · **Equipo** Nodia · **Proyecto** Respira · **Sprint** 4
**Rama de trabajo** `feature/S04-T06-datos-simulados` · **Base de integración validada** `7d321a8`

## Objetivo y situación inicial

En el modo normal, el ciclo diario ya producía variaciones y algunos valores altos de ruido. En la ventana de referencia de invierno, cinco magnitudes quedaron por debajo del nivel Alto. Esto limitaba la comprobación de colores, tramos altos y picos en los recorridos de demostración.

1. «Generar lecturas de distintos niveles de peligrosidad, desde valores bajos hasta valores perjudiciales, con variación entre zonas y a lo largo del tiempo.»
2. «Usar los umbrales existentes en la app y la web. Verificar que la variedad se aprecia en los colores del mapa, las curvas y los resúmenes de recorridos.»

## Diseño y flujo de datos

El modo normal conserva las fórmulas, posiciones y cadencia originales. El modo variado conserva la cadencia y añade seis episodios locales reproducibles. Cada episodio combina una subida suave, una meseta y una recuperación, con pequeñas variaciones por día. La intensidad disminuye con la distancia al foco. Los horarios de los episodios se calculan en `Europe/Madrid`, y los instantes de las mediciones se guardan en UTC.

Las posiciones se eligen de una cuadrícula local de 12 m alrededor de la etiqueta, dentro de la geometría de su zona. Se admiten anillos heredados, `Polygon` y `MultiPolygon`, incluidos sus huecos. Si no queda ninguna posición válida, se omite la zona. Un punto válido de un barrio puede coincidir con un parque superpuesto. Las seis magnitudes comparten posición e instante en cada muestra. Los umbrales de Respira conservan sus valores.

```mermaid
flowchart LR
    C[Configuración] --> S[Simulador]
    E[EscenariosSimulados] -->|modo variado| S
    S -->|simulado, sin portador| DB[(BD pública de QA)]
    DB --> P[API REST: zonas, mapa-calor y serie]
    P --> AW[Android y Web]
    F[Fixture S04-T06] -->|simulado, con portador de prueba| R[(SQLite independiente de recorridos)]
    R --> Y[API autenticada: yo y yo/recorrido]
    Y --> T[Resumen de temperatura T12]
```

| Zona e indicador | Unidad | Centro aproximado del episodio, hora local | Bajo | Medio | Alto |
|---|---|---|---|---|---|
| Clot · Temperatura | °C | 14:30, sol y sombra | < 25 | 25 a < 32 | ≥ 32 |
| Baladre · O₃ | ppm | 16:00 | < 0,060 | 0,060 a < 0,090 | ≥ 0,090 |
| Castell · Ruido | dB | 11:00, obras ficticias | < 55 | 55 a < 65 | ≥ 65 |
| Oller · NO₂ | µg/m³ | 08:30, tráfico ficticio | < 40 | 40 a < 200 | ≥ 200 |
| Platja Nord · SO₂ | µg/m³ | 05:30 | < 125 | 125 a < 350 | ≥ 350 |
| Venècia · CO | mg/m³ | 19:00, tráfico ficticio | < 4 | 4 a < 10 | ≥ 10 |

Son escenarios ficticios para probar el software. Los periodos de concentración o de temperatura alta carecen de valor como observación ambiental de Gandia.

## Configuración en QA

- `simulacion = true` habilita el simulador normal. `simulacion = false` detiene la generación de nuevas lecturas, y las filas que ya existen se conservan.
- `simulacion_variada` está desactivada por defecto. En una base aislada, se activa mediante `simulacion = true` y `simulacion_variada = true` como booleanos en la configuración PHP. El arnés de SQLite utiliza `RESPIRA_DSN` para su base aislada, `RESPIRA_SIMULACION=1` y `RESPIRA_SIMULACION_VARIADA=1`.
- El simulador amplía el historial por lotes hasta un objetivo de 30 días. Cambiar de modo puede mezclar periodos generados con configuraciones distintas. Para comparar ambos modos, se usan bases de prueba nuevas y el mismo reloj. La API serializa las pasadas con un bloqueo común por base y marcas de actualización separadas.

## Validación de la variedad

En la comparación de reloj fijo al **28/12/2026, 12:05** en Madrid, cada modo generó **66 564 filas** en su primera pasada. En las últimas 24 h hubo **2 152 muestras por magnitud** en ambos. Las posiciones fuera de la geometría de su zona pasaron de **177 a 0** sobre 2 152 instantes de zona. Las medianas de tres pasadas de PHP 8.2 sobre SQLite local fueron **1,59 s** en modo normal y **1,77 s** en variado. El ensayo mide la primera generación local.

| Magnitud | Modo normal · Bajo / Medio / Alto | Modo variado · Bajo / Medio / Alto | Máximo de la serie 24 h en su zona · normal → variado |
|---|---:|---:|---:|
| Temperatura | 2152 / 0 / 0 | 2111 / 8 / 33 | 22,0 → 36,5 °C |
| O₃ | 2008 / 144 / 0 | 1992 / 124 / 36 | 0,064 → 0,113 ppm |
| Ruido | 1638 / 450 / 64 | 1597 / 453 / 102 | 54,8 → 77,0 dB |
| NO₂ | 2097 / 55 / 0 | 2058 / 66 / 28 | 40,4 → 241,1 µg/m³ |
| SO₂ | 2152 / 0 / 0 | 2112 / 9 / 31 | 5,7 → 407,1 µg/m³ |
| CO | 2152 / 0 / 0 | 2111 / 9 / 32 | 0,65 → 12,35 mg/m³ |

En una ejecución de QA con reloj real, el **28/12/2026 a las 23:33** en Madrid, la API devolvió **2 168 minutos públicos** en 24 h y conservó tramos altos en las seis series de 24 h. Al ejecutar el campo de calor de T03 sobre esa respuesta, los seis focos conservaron superficies continuas de nivel Alto dentro de sus zonas. Por ejemplo, Clot alcanzó **34,14 °C** tras interpolar y Oller **209,19 µg/m³**. Estas cifras corresponden al ensayo del algoritmo. Las capturas de Android y Web documentan por separado lo que vio el usuario.

## Recorridos de prueba para S04-T12

Los dos escenarios comparten el usuario ficticio `U-60006`, el nodo `RSP-QA06` y cinco puntos por recorrido en el Parc del Clot de la Mota. Cada escenario usa su propia base SQLite. El CLI genera el JSON desde una base en memoria y el fixture guarda O₃, temperatura y ruido cuando se carga en una base de pruebas. El JSON incluye también NO₂, SO₂ y CO. La implementación de T12 de Aitor muestra exclusivamente **temperatura** y calcula el resumen de valores y picos en Android.

| Escenario | Recorrido | Horario local, diciembre de 2026 | Distancia / duración | Lecturas | Media / máximo | Pico Alto esperado |
|---|---|---|---|---|---|---|
| Ruido original | A · día 27 | 10:00–10:04 | 162 m / 4 min | 50, 58, 61, 56, 51 dB | 55,2 / 61 dB | Ninguno |
| Ruido original | B · día 28 | 16:00–16:04 | 193 m / 4 min | 50, 58, 70, 56, 51 dB | 57 / 70 dB | 16:02 · 70 dB |
| Temperatura T12 | A · día 27 | 10:00–10:04 | 162 m / 4 min | 21, 24, 28, 26, 23 °C | 24,4 / 28 °C | Ninguno |
| Temperatura T12 | B · día 28 | 16:00–16:04 | 193 m / 4 min | 22, 27, 35, 29, 22 °C | 27 / 35 °C | 16:02 · 35 °C |

En B, el pico está en el tercer punto, `39.003100, -0.166650`, a las `15:02Z`. En el escenario de temperatura se conserva una serie de ruido sin lecturas altas. Ambas rutas muestran `+0` puntos en el historial.

Ejecutar los siguientes comandos desde la raíz del repositorio con PHP CLI y el controlador pdo_sqlite.

```sh
php servidor/tests/fixtures/RecorridosS04T06.php 2026-12-29 ruido
php servidor/tests/fixtures/RecorridosS04T06.php 2026-12-29 temperatura
php servidor/tests/EscenariosSimuladosTest.php
php servidor/tests/RecorridosS04T06Test.php
php servidor/tests/RecorridosS04T06TemperaturaTest.php
```

El escenario por defecto sigue siendo `ruido`. Si se omite la fecha, se usa el día actual de Madrid como referencia. Las dos rutas corresponden a los dos días anteriores. Los tests HTTP arrancan un servidor local con SQLite temporal. Al cargar el fixture en una base de integración, se usa una copia SQLite de pruebas identificada expresamente. Los agregados públicos pueden incluir esas mediciones, por lo que la base de rutas se mantiene separada de la del mapa.

## Pruebas y evidencias

| Validación | Resultado |
|---|---|
| PHP, repetición en fase 4 | **105/105** en la integración con `7d321a8`. Los **36 casos T06** se reparten entre el simulador (23), los recorridos (11) y la temperatura (2). Los **69 casos de regresión del proyecto** cubren el simulador (7), la lógica (24), los puntos (12) y la API (26). Estos 26 incluyen un caso HTTP de T12 aportado por Aitor. |
| HTTP, repetición en fase 4 | `/yo` devolvió las dos fechas y `/yo/recorrido` devolvió cinco lecturas `temp` con `origen=simulado` por ruta. Se verificaron fecha e intervalo, nodo incorrecto, extremo final inclusivo, separación por usuario y `401` sin sesión. |
| Android, fase 3.5 | **228/228** en la batería JUnit del proyecto y compilación del APK QA. Las **6/6** pruebas instrumentadas de T12 de Aitor se ejecutaron después en el PFCM00, apuntando al paquete QA. |
| Revisión manual en Android | Seis magnitudes en Mapa de calor, series de 24 h de temperatura y NO₂, selección de picos y «Ver detalle». En la integración T12, se revisaron las dos fechas, estadísticas, curvas y procedencia simulada. A muestra «Sin picos de nivel alto» y B muestra un único marcador de 35,0 °C con hora y ubicación. El 30/12/2026, Bowen confirmó en el mismo PFCM00 el historial de Mis puntos (27 dic, 162 m, y 28 dic, 193 m, ambos con 4 min, 5 lecturas y 0 puntos) y la curva de temperatura de 7 días de Clot (23–30 dic, medias de 3 h y aviso de datos simulados). La lista mostró siete periodos de nivel Alto (A1–A7) y P1, P2 y P3 con 36,3, 35,7 y 35,6 °C, respectivamente. Son valores de medias por intervalo. |
| Web en QA | Se revisaron las seis magnitudes, los colores y el historial. En Chrome se verificó además el renderizado de las series de 24 h, 7 d y 30 d usando respuestas de la API local. |

### Capturas

- [Android · Mapa de calor de temperatura en Clot](imagenes/S04-T06/android-calor-clot.png)
- [Web · CO en Venècia, con valores de varios niveles](imagenes/S04-T06/web-co-venecia.png)
- [Web · NO₂ en Oller, 24 horas](imagenes/S04-T06/web-no2-oller-24h.png)
- [Android · Temperatura en Clot, 7 días](imagenes/S04-T06/android-clot-temperatura-7d.png) · [periodos Alto y picos](imagenes/S04-T06/android-clot-eventos-7d.png)
- [Android · Tus últimos recorridos](imagenes/S04-T06/android-recorridos-historial.png)
- [Android · Recorrido A, estadísticas y aviso de simulación](imagenes/S04-T06/android-recorrido-a-resumen.png) · [curva sin pico Alto](imagenes/S04-T06/android-recorrido-a-curva.png)
- [Android · Recorrido B, estadísticas y aviso de simulación](imagenes/S04-T06/android-recorrido-b-resumen.png) · [curva y detalle del pico a las 16:02](imagenes/S04-T06/android-recorrido-b-pico.png)

## Limitaciones y alcance de la aceptación

- El modo variado queda desactivado por defecto y conserva el historial previo. La validación usó SQLite local y no se desplegó en Plesk.
- La interpolación puede extender el color fuera del contorno, especialmente en Castell y Venècia. Los episodios ficticios carecen de calibración ambiental.
- T12 permite validar visualmente el resumen de temperatura. El pico de 70 dB sigue disponible en el fixture de ruido y en sus pruebas de datos. El resumen actual carece de gráfica de ruido.
- Queda pendiente la comprobación manual complementaria del modo Puntos del mapa Android con el simulador variado. Se ha comprobado el historial de Mis puntos.

| Criterio | Estado y evidencia |
|---|---|
| 1 · Variedad entre zonas, tiempos y niveles | Cumplido en QA. Las seis magnitudes tienen muestras Bajo, Medio y Alto en ventanas controladas y los focos se distinguen en tiempo y espacio. |
| 2 · Umbrales, colores, curvas y resúmenes | Validado para el mapa de calor de Android, las curvas Android de 24 h y 7 días, los mapas y curvas de Web y los resúmenes T12 de temperatura. Queda la comprobación complementaria del modo Puntos del mapa Android. |

## Archivos de la tarea

- Configuración y API modificadas por Bowen en [`config.example.php`](../../servidor/api/config.example.php), [`index.php`](../../servidor/api/index.php).
- Simulación en [`Simulador.php`](../../servidor/logica/Simulador.php), [`EscenariosSimulados.php`](../../servidor/logica/EscenariosSimulados.php).
- Pruebas y datos en [`EscenariosSimuladosTest.php`](../../servidor/tests/EscenariosSimuladosTest.php), [`RecorridosS04T06.php`](../../servidor/tests/fixtures/RecorridosS04T06.php), [`RecorridosS04T06Test.php`](../../servidor/tests/RecorridosS04T06Test.php) y [`RecorridosS04T06TemperaturaTest.php`](../../servidor/tests/RecorridosS04T06TemperaturaTest.php).
- Este documento y las capturas enlazadas recogen la validación. T06 aporta el simulador, el fixture y su validación. El resumen de temperatura corresponde al trabajo de Aitor en T12.
