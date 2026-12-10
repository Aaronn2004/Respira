# Respira

Respira es un prototipo de seguimiento ambiental del Grau i Platja de Gandia. Reúne datos de temperatura, ruido y calidad del aire por zonas en una aplicación Android y en una web pública.

Proyecto de Biometría y Medio Ambiente de 3.º del Grado en Tecnologías Interactivas de la UPV, campus de Gandia.

[Abrir la web pública de Respira](https://ablabla.upv.edu.es/respira/web/)

## Qué puedes hacer

- **Consultar el entorno.** Explorar el mapa, ver el historial de un parque y comparar la misma magnitud en dos zonas.
- **Participar desde el móvil.** Llevar un sensor prestado durante un recorrido, guardar parques favoritos, configurar alertas y compartir percepciones del entorno.
- **Gestionar el servicio.** Desde el panel municipal, el personal autorizado puede administrar sensores, préstamos, trabajadores y canjes.

## Cómo funciona

El nodo transmite sus lecturas por Bluetooth. La app añade la ubicación del móvil y las envía al servidor. Si se pierde la conexión, conserva los envíos pendientes para reintentarlos. La app guarda el trazado en el teléfono y la web muestra mediciones agrupadas por zona.

El montaje del Sprint 03 registra temperatura directa del DHT11. El sensor de ruido KY-037 se usa para diagnóstico en voltios y el sensor de ozono permanece desactivado en este montaje. El prototipo incluye datos simulados identificados para poder explorar el mapa y las gráficas.

## Explorar el repositorio

| Carpeta | Contenido |
| --- | --- |
| [android/](android/) | Aplicación Android |
| [web/](web/) | Web pública y panel municipal |
| [servidor/](servidor/) | API, lógica de negocio y esquema de MariaDB |
| [arduino/](arduino/) | Firmware del nodo sensor |
| [doc/](doc/) | Especificaciones y guías |

Para ejecutar una copia local, consulta las guías de [configuración de mapas](doc/google_maps_setup.md) y [servidor](doc/servidor.md). La web admite un modo de demostración sin API. Para probar el nodo y completar un recorrido con un Android físico, sigue la [guía del montaje y la demostración](doc/sprint3/demo_temperatura_dht11.md).

La cartografía de zonas utiliza datos de [OpenStreetMap](https://www.openstreetmap.org/copyright).
