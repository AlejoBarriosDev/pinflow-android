# PinFlow

**PinFlow** (`com.alejobarrios.pinflow`) es una aplicación nativa de Android desarrollada en **Kotlin**, **Jetpack Compose** y **Media3 (ExoPlayer)** con diseño **Material 3 / Material You**, que permite convertir enlaces de video de **Pinterest** (`pin.it`, `pinterest.com`), enlaces directos (`.mp4`, `.webm`, `.m3u8` HLS, `.gif`), páginas web genéricas (`og:video`, `<video>`, JSON-LD) o archivos locales en **fondos de pantalla animados (Live Wallpapers)** para la pantalla principal, la pantalla de bloqueo o ambas.

Toda la extracción de medios y el almacenamiento se ejecutan **100 % en el dispositivo**, sin servidores intermediarios ni APIs de terceros.

---

## v1.1.0 — Google AdMob & Google Play Store

La versión **1.1.0** (`versionCode = 7`) prepara **PinFlow** para su publicación en **Google Play Store** e integra **Google Mobile Ads (AdMob)** con **IDs de prueba oficiales por defecto** (configurables mediante variables de entorno/Gradle para producción):

- **Política de privacidad (bilingüe ES/EN):** [`docs/privacy.md`](docs/privacy.md)
- **Política de privacidad web (GitHub Pages):** [`docs/index.html`](docs/index.html) → `https://alejobarriosdev.github.io/pinflow-android/`
- **Fichas de Play Store y guía de consola:** [`docs/play-store/`](docs/play-store/)
  - Español: [`listing-es.md`](docs/play-store/listing-es.md)
  - Inglés: [`listing-en.md`](docs/play-store/listing-en.md)
  - Seguridad de los datos, clasificación IARC y firma release: [`data-safety-and-rating.md`](docs/play-store/data-safety-and-rating.md)
- **Recursos gráficos promocionales (ícono, feature graphic y capturas):** [`docs/play-store/assets/`](docs/play-store/assets/)

---

## Características principales

- **Extracción 100 % en el dispositivo**
  - **Pinterest** (`pin.it` y dominios regionales `*.pinterest.*`): resolución de redirecciones y cascada de 4 capas (JSON embebido `__PWS_INITIAL_PROPS__` / `__PWS_DATA__` / `data-relay-response`, JSON-LD `VideoObject`, metadatos Open Graph / Twitter y escaneo regex de `v1.pinimg.com/videos/`).
  - **Priorización de calidad**: selecciona automáticamente la mejor resolución MP4 disponible (`V_1080P > V_720P > V_EXP7 > V_480P`) con respaldo a streams HLS (`.m3u8`).
  - **Enlaces directos**: detección de `.mp4`, `.webm`, `.m3u8`, `.gif` e imágenes estáticas por extensión o cabecera `Content-Type` (`HEAD` con respaldo `GET Range: bytes=0-0`).
  - **Extractor web genérico**: `og:video:secure_url`, `og:video`, `twitter:player:stream`, JSON-LD `VideoObject`, etiquetas `<video>`/`<source>` y respaldo a GIF/imagen estática.
  - **Respaldo de imagen estática**: si un enlace solo contiene una imagen, permite aplicarla igualmente como fondo estático en pantalla principal, bloqueo o ambas.
  - **Importación local**: selecciona videos, GIFs o imágenes desde el teléfono mediante el Photo Picker de Android; se copian al almacenamiento interno para que nunca pierdan permisos.
- **Receptor del menú Compartir (`ACTION_SEND`)**
  - Comparte un enlace directamente desde Pinterest o cualquier navegador hacia **PinFlow** para analizarlo y previsualizarlo al instante (tanto en frío como con la app abierta).
- **Ranuras independientes para Principal y Bloqueo**
  - **Ambas**: el mismo fondo en pantalla principal y de bloqueo.
  - **Solo principal**: el selector nativo mantiene intacta la pantalla de bloqueo.
  - **Solo bloqueo**: permite elegir para la pantalla principal una **imagen de galería**, un **color sólido** o el **primer fotograma congelado** del video.
  - **Dual personalizado**: videos o fondos distintos en cada pantalla, con cambio en tiempo real según el estado de bloqueo (`KeyguardManager` + eventos de pantalla).
- **Biblioteca local y caché offline**
  - Catálogo local persistente (`library.json` con escritura atómica) ordenado del más reciente al más antiguo.
  - Insignias de tipo (`MP4`, `HLS`, `GIF`, `IMG`), origen (`Pinterest`, `Web`, `Local`), tamaño en MB e indicadores de uso activo en Principal/Bloqueo.
  - Reutilización sin conexión y eliminación segura (borra entrada, archivo multimedia y miniatura).
  - Caché LRU de **250 MB** para streams **HLS** mediante Media3 `SimpleCache` y `HlsDownloader`.
- **Controles de reproducción**
  - Silenciado por defecto con opción de activar el audio (`handleAudioFocus = false`).
  - Ajuste de escala **Center-Crop** (por defecto) o **Fit** mediante transformación de vértices en OpenGL ES 2.0.
  - Velocidad de reproducción ajustable entre **0.5x y 2.0x** (`0.5x`, `0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`).
  - Pausa automática cuando el fondo se oculta o al activar el **ahorro de batería**.
  - **Doble toque opcional** para pausar o reanudar la reproducción.
- **Experiencia bilingüe y Material You**
  - Interfaz en **español** (principal) e **inglés** (base), con selector de idioma dentro de la app (`AppCompatDelegate` / `locales_config.xml`).
  - Tema **oscuro por defecto** con opción Claro / Oscuro / Sistema y colores dinámicos **Material You** en Android 12+.

---

## Requisitos y permisos

### Requisitos técnicos
- **Android 8.0 (API 26)** o superior (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`).
- **JDK 17+** (compilación verificada con OpenJDK 21 y bytecode JVM 17).
- **Android SDK** con plataforma `android-35` y `build-tools 35.0.0`.
- **Gradle 8.10.2** (incluido vía `./gradlew`), AGP `8.7.3`, Kotlin `2.0.21`.

### Permisos mínimos
PinFlow declara únicamente **4 permisos** en `AndroidManifest.xml` (cero permisos de almacenamiento externo):

| Permiso | Propósito |
| --- | --- |
| `android.permission.INTERNET` | Extraer metadatos, descargar videos/streams desde las URLs proporcionadas por el usuario y cargar anuncios de Google AdMob. |
| `android.permission.ACCESS_NETWORK_STATE` | Comprobar disponibilidad de red durante extracción, descarga y solicitud de anuncios. |
| `android.permission.SET_WALLPAPER` | Aplicar fondos estáticos y abrir el selector nativo de Live Wallpaper. |
| `com.google.android.gms.permission.AD_ID` | Permitir que Google Mobile Ads (AdMob) acceda al ID de publicidad de Android para entrega, medición y prevención de fraude. |

> `android.permission.BIND_WALLPAPER` se declara únicamente como atributo del servicio `<service android:name=".wallpaper.PinFlowWallpaperService">`, tal como exige Android.

---

## Arquitectura del proyecto

Arquitectura modular en un único módulo `:app` con inyección de dependencias manual (`PinFlowContainer` en `PinFlowApplication`), sin Hilt ni KSP:

```text
app/src/main/java/com/alejobarrios/pinflow/
├── PinFlowApplication.kt          # Inicialización del grafo de dependencias (PinFlowAppGraphProvider)
├── MainActivity.kt                # AppCompatActivity, edge-to-edge y manejo de intents ACTION_SEND
├── di/
│   └── PinFlowContainer.kt        # Instancias singleton y limpieza coordinada de ranuras activas
├── domain/
│   ├── model/WallpaperModels.kt   # Modelos @Serializable (MediaType, TargetMode, ScreenSlotConfig, etc.)
│   └── contract/PinFlowContracts.kt # Interfaces entre capas (repo, extractor, downloader, caché HLS)
├── data/
│   ├── storage/
│   │   ├── WallpaperConfigStore.kt       # DataStore Preferences para configuración y preferencias
│   │   └── WallpaperLibraryRepository.kt # Catálogo local atómico (library.json.tmp -> rename)
│   ├── extractor/
│   │   ├── UrlSanitizer.kt        # Sanitización y extracción de la primera URL http(s) válida
│   │   ├── PinterestExtractor.kt  # Resolución pin.it y cascada de 4 capas + respaldo estático
│   │   ├── GenericWebExtractor.kt # Extractor web genérico (OG, Twitter, JSON-LD, <video>, GIF/imagen)
│   │   └── MediaUrlExtractor.kt   # Orquestador con detección directa por extensión/Content-Type
│   └── download/
│       ├── MediaCacheHolder.kt    # Singleton Media3 SimpleCache (250 MB LRU) para HLS
│       └── MediaDownloadManager.kt # Descargas OkHttp con progreso, HlsDownloader, miniaturas e importación
├── wallpaper/
│   ├── SlotResolver.kt            # Resolución pura de ranuras según TargetMode y estado de bloqueo
│   ├── GlTransformMath.kt         # Matrices MVP en espacio de vértices para Center-Crop / Fit
│   ├── WallpaperGlRenderer.kt     # Renderizador EGL 1.4 / OpenGL ES 2.0 (video OES, textura 2D, color sólido)
│   ├── GifFramePlayer.kt          # Reproducción de GIF (ImageDecoder API 28+ y fallback Movie)
│   ├── PinFlowWallpaperService.kt # WallpaperService con monitores de bloqueo y ahorro de batería
│   └── WallpaperApplyHelper.kt    # Apertura del selector Live Wallpaper y aplicación de fondos estáticos
└── ui/
    ├── theme/                     # Color, Theme (Material 3 / Material You) y Typography
    ├── navigation/                # PinFlowNavGraph
    ├── components/                # Componentes reutilizables (PinFlowComponents)
    ├── home/                      # HomeScreen y HomeViewModel (pegar/compartir URL, importar, accesos)
    ├── preview/                   # PreviewApplyScreen y PreviewApplyViewModel (vista previa, ranuras, controles)
    ├── library/                   # LibraryScreen y LibraryViewModel (galería local offline y gestión)
    └── settings/                  # SettingsScreen y SettingsViewModel (reproducción, caché, tema e idioma)
```

---

## Compilación y pruebas

Clona el repositorio y ejecuta los comandos desde la raíz del proyecto usando el wrapper de Gradle:

```bash
git clone https://github.com/AlejoBarriosDev/pinflow-android.git
cd pinflow-android

# Pruebas unitarias (JUnit + MockWebServer + Coroutines Test)
./gradlew testDebugUnitTest

# Compilar APK de depuración
./gradlew assembleDebug

# Análisis estático con Android Lint
./gradlew lintDebug

# Generar Android App Bundle (.aab) para Google Play Store (firmado si hay variables/keystore)
./gradlew bundleRelease

# Todo en un solo comando
./gradlew testDebugUnitTest assembleDebug bundleRelease lintDebug --console=plain
```

Los artefactos compilados se generan en:
```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/bundle/release/app-release.aab
```

---

## Instalación en dispositivo

1. Instala el APK debug vía `adb` (con depuración USB habilitada):
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   O copia `app-debug.apk` al teléfono y ábrelo habilitando *Instalar aplicaciones desconocidas* para tu explorador de archivos.
2. Abre **PinFlow**, pega una URL (o comparte un video desde Pinterest con **Compartir → PinFlow**), revisa la vista previa, elige el destino (**Ambas**, **Solo principal**, **Solo bloqueo** o **Dual personalizado**) y pulsa **Aplicar**.
3. En el selector nativo de Android, sigue la guía mostrada por PinFlow para elegir *Pantalla principal* o *Pantalla principal y pantalla de bloqueo*.

---

## Checklist de verificación manual en dispositivo físico

Al probar el APK en un teléfono real, se recomienda verificar:

- [ ] **Renderizado GPU (OpenGL ES 2.0)**: video MP4, stream HLS y GIF animado se renderizan sin parpadeos, sin pantalla negra y con proporción correcta en **Center-Crop** y **Fit**.
- [ ] **Transición bloqueo ↔ desbloqueo**: al configurar **Solo bloqueo** o **Dual personalizado**, el cambio entre ranuras al apagar/encender la pantalla y desbloquear es inmediato y sin fotogramas residuales.
- [ ] **Controles en vivo**: silenciar/activar audio, cambio de velocidad (`0.5x`–`2.0x`), doble toque para pausar/reanudar y pausa automática al activar ahorro de batería.
- [ ] **Selectores de fondos de OEM**: comprobar el comportamiento de *Aplicar fondo* en capas personalizadas (Samsung One UI, Xiaomi HyperOS/MIUI, Pixel Launcher, etc.), ya que algunos fabricantes ocultan o modifican el flujo de `ACTION_CHANGE_LIVE_WALLPAPER` o la pantalla de bloqueo independiente.
- [ ] **Menú Compartir (`ACTION_SEND`)**: compartir desde la app oficial de Pinterest (`pin.it/...`) y desde un navegador con la app cerrada y abierta.
- [ ] **Persistencia tras reinicio**: reiniciar el dispositivo y verificar que el video importado localmente y la imagen estática de respaldo siguen funcionando.
