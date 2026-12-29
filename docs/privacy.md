# Política de Privacidad / Privacy Policy — PinFlow

- **Aplicación / App:** PinFlow (`com.alejobarrios.pinflow`)
- **Desarrollador / Developer:** AlejoBarriosDev
- **Repositorio / Repository:** https://github.com/AlejoBarriosDev/pinflow-android
- **Fecha de entrada en vigor / Effective date:** 2026-12-29
- **Versión de referencia / Reference version:** 1.1.0 (`versionCode 7`)

---

## 🇪🇸 Español

### 1. Introducción

Esta Política de Privacidad describe cómo **PinFlow** (`com.alejobarrios.pinflow`), desarrollada por **AlejoBarriosDev**, recopila, utiliza y protege la información cuando utilizas la aplicación para Android. Al instalar o usar PinFlow, aceptas las prácticas descritas en este documento.

PinFlow está diseñada bajo un enfoque de **procesamiento local**: no operamos servidores backend propios, no exigimos cuentas de usuario y no subimos tus videos ni enlaces a servidores de AlejoBarriosDev.

### 2. Extracción de URLs en el dispositivo

Cuando pegas un enlace o lo compartes desde otra aplicación mediante el menú *Compartir* de Android (`ACTION_SEND`), PinFlow realiza la extracción de metadatos multimedia **directamente en tu dispositivo**.

- La aplicación se conecta directamente a los dominios que tú eliges (por ejemplo, `pin.it`, `pinterest.com`, `v1.pinimg.com` o el sitio web de origen del enlace) para localizar el archivo de video, GIF o imagen.
- **No existen servidores intermediarios ni proxies de PinFlow.** Tus enlaces y solicitudes nunca pasan por servidores de AlejoBarriosDev.

### 3. Almacenamiento local

Todos los archivos gestionados por PinFlow permanecen exclusivamente en el almacenamiento interno de tu dispositivo:

- Videos, GIFs e imágenes descargados o importados desde tu galería.
- Caché local de streams **HLS** (`.m3u8`) gestionada con Media3 `SimpleCache` (límite LRU de **250 MB**).
- Catálogo local de tu biblioteca (`library.json`).
- Preferencias de configuración y reproducción guardadas mediante **Android DataStore Preferences** (ranuras de pantalla principal y bloqueo, escala, velocidad, audio, tema e idioma).

No vendemos ni sincronizamos estos archivos con servicios externos.

### 4. Publicidad de terceros: Google Mobile Ads (AdMob)

PinFlow es una aplicación gratuita financiada mediante anuncios proporcionados por el SDK oficial **Google Mobile Ads (AdMob)** (`com.google.android.gms:play-services-ads`).

Para mostrar anuncios (banners y anuncios de video intersticiales o recompensados), limitar su frecuencia, prevenir fraude publicitario y medir su rendimiento, el SDK de Google Mobile Ads puede recopilar y compartir automáticamente ciertos datos con Google y sus socios publicitarios, entre ellos:

- **Identificador de publicidad de Android (`AD_ID`)** y otros identificadores del dispositivo.
- **Dirección IP** y **ubicación aproximada** derivada de la dirección IP.
- **Información del dispositivo** (modelo, fabricante, versión de Android, idioma y estado de la red).
- **Interacciones con la app y con los anuncios** (impresiones, visualizaciones, clics y eventos de carga de anuncios).
- **Información de diagnóstico y rendimiento** relacionada con la entrega y estabilidad de los anuncios.

El tratamiento de estos datos por parte de Google se rige por las políticas oficiales de Google:

- [Política de Privacidad de Google](https://policies.google.com/privacy)
- [Cómo usa Google la información de apps y sitios que utilizan sus servicios](https://policies.google.com/technologies/partner-sites)
- [Tecnologías de publicidad de Google](https://policies.google.com/technologies/ads)
- [Políticas del programa AdMob](https://support.google.com/admob/answer/6128543)

### 5. Diagnósticos y registros de errores (crash logs)

PinFlow incluye una herramienta local de diagnóstico y captura de errores para ayudar a resolver problemas de compatibilidad con fondos de pantalla animados en distintos fabricantes de Android.

- Los registros de errores, trazas (*stack traces*) e información técnica de compatibilidad (modelo, fabricante, versión de SDK y estado del selector de fondos) se almacenan **únicamente en el almacenamiento interno de tu dispositivo** con rotación automática.
- **Estos informes no se envían automáticamente.** Solo se comparten si tú pulsas explícitamente **Copiar**, **Compartir** o **Reportar en GitHub Issues**.

### 6. Permisos solicitados por la aplicación

PinFlow declara únicamente los permisos necesarios para su funcionamiento:

| Permiso | Propósito |
| --- | --- |
| `android.permission.INTERNET` | Conectarse directamente a las URLs proporcionadas por el usuario y cargar anuncios de Google AdMob. |
| `android.permission.ACCESS_NETWORK_STATE` | Comprobar la conectividad antes de extraer, descargar o solicitar anuncios. |
| `android.permission.SET_WALLPAPER` | Aplicar fondos estáticos y abrir el selector nativo de fondos animados de Android. |
| `com.google.android.gms.permission.AD_ID` | Permitir que el SDK de Google Mobile Ads acceda al ID de publicidad de Android para entrega, medición y prevención de fraude. |
| `android.permission.BIND_WALLPAPER` *(solo en el servicio)* | Requerido por Android en `PinFlowWallpaperService` para que el sistema pueda vincular y mostrar el fondo animado. |

PinFlow **no solicita** permisos invasivos de almacenamiento externo (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE`), ubicación precisa, cámara, micrófono ni contactos.

### 7. Controles del usuario y gestión de datos

Tú mantienes el control sobre tus datos en todo momento:

- **Restablecer o limitar el ID de publicidad:** en Android ve a *Ajustes → Google → Anuncios* (o *Ajustes → Privacidad → Anuncios*) para restablecer tu `AD_ID` o eliminar el ID de publicidad / limitar la personalización de anuncios.
- **Borrar caché y biblioteca local:** dentro de PinFlow ve a *Ajustes* para limpiar la caché HLS o elimina elementos individuales desde la *Biblioteca*.
- **Eliminar todos los datos locales:** puedes borrar los datos de la aplicación desde los ajustes de Android o desinstalar PinFlow para eliminar permanentemente la biblioteca, caché, preferencias y registros locales.

### 8. Privacidad de menores

PinFlow no está dirigida a menores de **13 años** y no recopila deliberadamente información personal identificable de niños menores de 13 años. Si crees que un menor nos ha proporcionado información a través de canales públicos (como GitHub Issues), contáctanos para revisarlo y eliminarlo.

### 9. Cambios a esta política

Podemos actualizar esta Política de Privacidad para reflejar cambios en la aplicación, en las integraciones de terceros o en requisitos legales y de Google Play. La fecha de entrada en vigor al inicio de este documento indicará la versión más reciente.

### 10. Contacto y soporte

Si tienes dudas sobre esta Política de Privacidad o deseas reportar un problema técnico, puedes abrir un *issue* en nuestro repositorio público de GitHub:

- **GitHub Issues:** https://github.com/AlejoBarriosDev/pinflow-android/issues
- **Código fuente y documentación:** https://github.com/AlejoBarriosDev/pinflow-android

---

## 🇺🇸 English

### 1. Introduction

This Privacy Policy explains how **PinFlow** (`com.alejobarrios.pinflow`), developed by **AlejoBarriosDev**, collects, uses, and protects information when you use the Android application. By installing or using PinFlow, you agree to the practices described in this document.

PinFlow is built with a **local-first** architecture: we do not operate proprietary backend servers, we do not require user accounts, and we do not upload your videos or URLs to AlejoBarriosDev servers.

### 2. On-Device URL Extraction

When you paste a link or share one from another app using Android's *Share* menu (`ACTION_SEND`), PinFlow extracts media metadata **directly on your device**.

- The app connects directly to the domains you choose (for example, `pin.it`, `pinterest.com`, `v1.pinimg.com`, or the source website) to locate the video, GIF, or image file.
- **There are no PinFlow proxy or backend servers.** Your links and requests never pass through AlejoBarriosDev infrastructure.

### 3. Local Storage

All files managed by PinFlow remain strictly in your device's internal app storage:

- Videos, GIFs, and images downloaded or imported from your gallery.
- Local **HLS** (`.m3u8`) stream cache managed by Media3 `SimpleCache` (**250 MB** LRU limit).
- Local library catalog (`library.json`).
- Playback and configuration preferences stored via **Android DataStore Preferences** (Home and Lock screen slots, scale mode, playback speed, audio toggle, theme, and language).

We do not sell or sync these files to external services.

### 4. Third-Party Advertising: Google Mobile Ads (AdMob)

PinFlow is a free app supported by ads provided through the official **Google Mobile Ads (AdMob)** SDK (`com.google.android.gms:play-services-ads`).

To deliver ads (banners and interstitial or rewarded video ads), enforce frequency capping, prevent ad fraud, and measure performance, the Google Mobile Ads SDK may automatically collect and share certain data with Google and its advertising partners, including:

- **Android Advertising ID (`AD_ID`)** and other device identifiers.
- **IP address** and **coarse (approximate) location** derived from the IP address.
- **Device information** (model, manufacturer, Android version, language, and network status).
- **App interactions and ad activity** (ad impressions, views, clicks, and ad load events).
- **Diagnostic and performance data** related to ad delivery and stability.

Google's handling of this data is governed by Google's official policies:

- [Google Privacy Policy](https://policies.google.com/privacy)
- [How Google uses information from sites or apps that use our services](https://policies.google.com/technologies/partner-sites)
- [Google Advertising Technologies](https://policies.google.com/technologies/ads)
- [Google AdMob Program Policies](https://support.google.com/admob/answer/6128543)

### 5. Diagnostics & Crash Logs

PinFlow includes a local diagnostics and crash-capture tool to help troubleshoot live wallpaper compatibility issues across different Android manufacturers.

- Error logs, stack traces, and compatibility metadata (device model, manufacturer, Android SDK version, and live wallpaper picker status) are stored **locally in app internal storage only** with automatic rotation.
- **These reports are never uploaded automatically.** They are only sent or shared if you explicitly tap **Copy**, **Share**, or **Report on GitHub Issues**.

### 6. Permissions Requested by the App

PinFlow declares only the permissions needed to operate:

| Permission | Purpose |
| --- | --- |
| `android.permission.INTERNET` | Connect directly to user-provided URLs and load Google AdMob ads. |
| `android.permission.ACCESS_NETWORK_STATE` | Check network availability before extracting, downloading, or requesting ads. |
| `android.permission.SET_WALLPAPER` | Apply static wallpapers and launch Android's native live wallpaper picker. |
| `com.google.android.gms.permission.AD_ID` | Allow the Google Mobile Ads SDK to access the Android Advertising ID for ad delivery, measurement, and fraud prevention. |
| `android.permission.BIND_WALLPAPER` *(service only)* | Required by Android on `PinFlowWallpaperService` so the OS can bind and render the live wallpaper. |

PinFlow does **not** request invasive external storage permissions (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE`), precise location, camera, microphone, or contacts.

### 7. User Controls & Data Management

You stay in control of your data at all times:

- **Reset or limit Advertising ID:** in Android, go to *Settings → Google → Ads* (or *Settings → Privacy → Ads*) to reset or delete your `AD_ID` and manage ad personalization preferences.
- **Clear local cache & library:** inside PinFlow, open *Settings* to clear the HLS cache or remove individual items from the *Library*.
- **Remove all local data:** clear app storage from Android Settings or uninstall PinFlow to permanently delete your local library, cache, preferences, and diagnostic logs.

### 8. Children's Privacy

PinFlow is not directed at children under **13 years of age**, and we do not knowingly collect personally identifiable information from children under 13. If you believe a child has submitted information via a public channel (such as GitHub Issues), please contact us so we can review and remove it.

### 9. Changes to This Policy

We may update this Privacy Policy from time to time to reflect changes in the app, third-party integrations, or legal and Google Play requirements. The effective date at the top of this page indicates the latest revision.

### 10. Contact & Support

If you have questions about this Privacy Policy or want to report a technical issue, please open an issue on our public GitHub repository:

- **GitHub Issues:** https://github.com/AlejoBarriosDev/pinflow-android/issues
- **Source code & documentation:** https://github.com/AlejoBarriosDev/pinflow-android
