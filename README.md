# Android TV — DalePlay

> Documentación actualizada de producto, paridad entre clientes y releases en `/home/javier/Documents/Projects/DalePlay/docs/` (`FEATURES.md`, `TESTING.md`, `RELEASE_CHECKLIST.md`, `API_CONTRACT.md`). Este README conserva notas técnicas históricas (la app antes se llamaba VODflix).

App nativa para Android TV (MiBOX) con Kotlin, Jetpack Compose for TV (`androidx.tv:tv-material`) y Media3/ExoPlayer. Consume solo el servidor LAN; no usa anuncios, analíticas, cuentas ni SDKs de terceros.

- Pantallas: catálogo con búsqueda/filtros, ficha con episodios, selector de fuentes con ETA, cuenta regresiva con avance local y reproductor.
- Navegación **solo con D-pad**: los pósters, episodios, fuentes y botones son enfocables y muestran foco visible.
- Textos en español (Latam) en `app/src/main/res/values/strings.xml`.
- Playback: Media3 reproduce directamente `streamUrl` (`/api/stream/:playId`, con soporte de `Range`). No usa HLS en Android.
- Subtítulos: al iniciar la reproducción consulta `/api/subtitles/:titleId` y agrega las pistas WebVTT al `MediaItem`; la primera pista española queda seleccionada por defecto.
- Reanudación: lee `/api/resume` al entrar y guarda la posición cada 5 s y al salir (`PUT /api/resume`); al terminar, el servidor borra la marca.
- Un `DELETE /api/play/:playId` libera la sesión al salir.

## Stack y versiones

| Componente | Versión |
|---|---|
| Android Gradle Plugin | 8.13.2 |
| Gradle (wrapper) | 8.14.3 |
| Kotlin / plugin Compose | 2.2.21 |
| compileSdk / targetSdk | 36 |
| minSdk | 23 |
| Compose BOM | 2025.12.01 |
| TV Material | 1.0.1 |
| Media3 (ExoPlayer + UI + HLS) | 1.8.0 |
| Activity Compose | 1.10.1 |
| Core KTX | 1.16.0 |
| Lifecycle Runtime KTX | 2.9.4 |

Dependencias declaradas en `app/build.gradle.kts`, todas desde Google Maven / Maven Central. No hay OkHttp, Coil, Firebase ni analíticas: las llamadas HTTP usan `HttpURLConnection` y las imágenes tienen una caché LRU propia.

## Compilar

Requisitos: JDK 17+ (probado con JDK 21), Android SDK con `platforms;android-36` y `build-tools;36.0.0` (o 35; Gradle los descarga si faltan). `local.properties` ya apunta a `/home/javier/Android/Sdk` en este equipo; en otro PC ajústalo o exporta `ANDROID_HOME`.

```bash
cd /home/javier/Documents/Projects/DalePlay/android-tv
./gradlew assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk dist/vodflix-tv-debug.apk
```

Resultado: `dist/vodflix-tv-debug.apk` (~13 MB, firmado con la clave de depuración, listo para sideload). `./gradlew lintDebug` también pasa sin errores.

## Instalar en el MiBOX

1. En el MiBOX: **Ajustes → Acerca de → pulsar 7 veces Build** para activar Opciones de desarrollador; activar **Depuración USB** y **Depuración de red** (ADB por LAN).
2. Desde el PC:

```bash
adb connect <IP-del-MiBOX>:5555
adb devices
adb install -r /home/javier/Documents/Projects/DalePlay/android-tv/dist/vodflix-tv-debug.apk
```

3. Abrir **VODflix** en la fila de apps de Android TV.

Alternativa por USB: conectar el MiBOX por USB, aceptar la huella RSA y ejecutar `adb install -r dist/vodflix-tv-debug.apk`.

> El MiBOX de la casa está en `192.168.68.102` y responde a ping, pero el 20/12/2026 rechazaba conexiones ADB en el puerto 5555 (`Connection refused`). Hay que activar **Depuración de red** (y aceptar la huella RSA si aparece) en el MiBOX; después `adb connect 192.168.68.102:5555` y `adb install -r dist/vodflix-tv-debug.apk`. El APK está compilado y verificado con lint, pero la prueba en hardware queda pendiente hasta habilitar ADB.

## Uso y flujo

1. **Primera vez**: la app usa `http://192.168.68.105:8787` por defecto. En **Ajustes** escribe la dirección del servidor, el **usuario** (por defecto `familia`) y la **contraseña** de VODflix; guarda y prueba la conexión (`/api/health`). La app envía `Authorization: Basic` en cada llamada a la API; las URLs de video/imágenes son públicas por `playId`/título, así que ExoPlayer no necesita cabeceras extra.
2. **Audio preferido** (Ajustes):
   - `Español latino (es-MX)` (por defecto)
   - `Castellano (es-ES)`
   - `Español latino o castellano`
   - `Sin preferencia (la fuente más rápida)`
   
   La app envía `preferredAudio` al servidor; el servidor ordena las fuentes y la app elige por defecto la primera que coincide con la preferencia (o la primera de la lista si no hay coincidencia). En el selector siempre se ve el idioma, la confianza y si la voz fue verificada con ffprobe.
3. **Catálogo**: campo de búsqueda (teclado en pantalla), filtros Todo/Películas/Series, paginación con **Cargar más**, pósters desde `/api/image/...` (mismo puerto del servidor).
4. **Ficha**: sinopsis, géneros, metadatos; en series, lista de episodios por temporada. OK sobre episodio o **Elegir fuente** pasa a fuentes.
5. **Fuentes**: lista con calidad, audio, confianza, semillas, tamaño, ETA (`medido`/`estimado`) y si está en caché. El botón **Reproducir** usa la fuente enfocada. Mientras el servidor indexa o sondea el primer rango se muestra “Buscando fuentes y midiendo velocidades…”.
6. **Reproducción** (`POST /api/play` con `client: "android"`):
   - La respuesta trae `etaSeconds`, `streamUrl`, `trailerUrl` y `trailerCached`.
   - ETA ≤ 4 s: va directo a la película (sin avance).
   - 4 s < ETA ≤ 25 s y `trailerCached=true`: reproduce el MP4 local silenciado en bucle de fondo con el texto “Comenzando en N s”.
   - ETA > 25 s: mantiene el póster con “Preparando el torrent…” y, al bajar a 25 s, reproduce el avance si está en caché.
   - Al llegar a 0 crea el `MediaItem` con `streamUrl`, subtítulos y posición de reanudación, y reproduce con ExoPlayer.
   - Si el tráiler no está en caché, se muestra el póster con la cuenta regresiva (el servidor lo descarga en segundo plano al pedir las fuentes; la primera vez puede no estar listo).
7. **Controles**: OK muestra los controles de Media3; izquierda/derecha retroceden/avanzan; Atrás guarda posición, detiene la sesión y vuelve a la ficha.
8. **Ajustes**: URL del servidor, usuario, contraseña, audio preferido, probar conexión y guardar. Si aparece “Inicia sesión para continuar.” o “Usuario o contraseña incorrectos.”, revisa estas credenciales.

## Estructura

```text
android-tv/
  app/src/main/java/com/lanvod/tv/
    MainActivity.kt      navegación por pila y pantallas
    Screens.kt           catálogo, ficha, fuentes y ajustes
    PlaybackScreen.kt    cuenta regresiva, tráiler y Media3
    ApiClient.kt         cliente HTTP/JSON (HttpURLConnection)
    Models.kt            modelos y utilidades de formato
    ImageLoader.kt       carga y caché LRU de imágenes
    Settings.kt          SharedPreferences (servidor, audio)
    Theme.kt             tema oscuro TV
  app/src/main/res/
    values/strings.xml   todos los textos en español
    drawable/            banner TV e icono
    values/themes.xml
  dist/vodflix-tv-debug.apk
```

## Notas

- `android:usesCleartextTraffic="true"` porque el servidor es HTTP en la LAN.
- `android:allowBackup="false"` para no enviar copias de respaldo a la nube.
- La app no abre YouTube: el avance siempre llega del MP4 cacheado por el servidor.
- Si el servidor no tiene OpenSubtitles configurado, `/api/subtitles` devuelve `tracks: []` y la película se reproduce sin subtítulos.
- No hay perfiles ni control parental en la UI; el servidor acepta `profile` en `/api/resume`, pero ambos clientes usan `default`.
- Si una fuente elegida por defecto no obtiene metadatos, el servidor prueba hasta 3 candidatos antes de responder error; el error se muestra en español y se puede reintentar con otra fuente.
