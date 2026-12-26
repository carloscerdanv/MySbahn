# MySbahn

App Android que muestra las salidas en directo de la S-Bahn de Múnich como notificación
(Now Bar de Samsung): título grande con los minutos hasta el próximo tren y, debajo, el siguiente.

Pensada para el trayecto diario: por defecto S1 Hackerbrücke → Unterschleißheim por la mañana y la vuelta por la tarde,
pero cada ruta (estación, líneas, destinos, franja, días) se configura.

## Funciones

- Varias rutas con franja horaria y días de la semana.
- No avisa en festivos de Baviera ni fuera de Alemania (opcional).
- Aviso solo cerca de un lugar elegido en un mapa (radio de 100 a 2000 m).
- Pantalla de inicio con el Live Map de la S-Bahn y los avisos oficiales de MVG, traducidos al español en el móvil (ML Kit).
- Tema claro, oscuro o del sistema.

## Requisitos

- Android 14 o superior (minSdk 34), arm64.
- Para compilar: JDK 17 y Android SDK con la plataforma 36 (`ANDROID_HOME` o `local.properties` con `sdk.dir=...`).

## Compilar

```bash
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/MySbahn-debug.apk`.
El APK de depuración ya compilado está en [Releases](https://github.com/carloscerdanv/MySbahn/releases) (`MySbahn.apk`).

## Estructura

| Ruta | Contenido |
|---|---|
| `app/src/main/java/de/carlos/s1/` | Código de la app (servicio, alarmas, pantallas, traducción) |
| `app/src/main/assets/map/` | Selector de lugar (Leaflet + OpenStreetMap), con sus licencias |
| `app/src/main/res/` | Iconos y colores |
| `docs/` | Maqueta, prototipo interactivo y selector de icono en HTML (se abren en el navegador) |

El prototipo se autocomprueba abriendo `docs/prototipo.html#selftest`.

## Datos y licencias de terceros

- Salidas y avisos: API pública de MVG (`mvg.de`). Uso no oficial, puede cambiar sin aviso.
- Mapa: © colaboradores de [OpenStreetMap](https://www.openstreetmap.org/copyright). La búsqueda usa Nominatim.
- [Leaflet](https://leafletjs.com) (BSD-2-Clause), ver `app/src/main/assets/map/LICENSES.txt`.
- Traducción: ML Kit On-Device Translation (Google).

## Notas

- El id de paquete es `de.carlos.s1`; no se cambia para conservar los datos al actualizar.
- La APK de depuración usa la clave de depuración de Android: para actualizar entre APK de distintos orígenes hay que desinstalar antes.
- Sin licencia por ahora.
