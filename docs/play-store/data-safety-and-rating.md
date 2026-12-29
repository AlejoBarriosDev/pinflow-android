# Guía de Google Play Console: Seguridad de los datos, Clasificación y Firma Release

Esta guía reúne las respuestas recomendadas para publicar **PinFlow v1.1.0** (`com.alejobarrios.pinflow`, `versionCode 7`) en Google Play Console, incluyendo las declaraciones de **Google Mobile Ads (AdMob)**, **Clasificación de contenido (IARC)**, **Público objetivo**, **Firma Release** y **GitHub Secrets / GitHub Pages**.

> **URL de Política de Privacidad (GitHub Pages):**
> `https://alejobarriosdev.github.io/pinflow-android/`
> (Respaldo en el repositorio: `docs/index.html` y `docs/privacy.md`)

---

## 1. Contenido de la app → Anuncios (*Ads*)

- **¿Tu app contiene anuncios?** → **Sí, mi app contiene anuncios.**
  - Motivo: PinFlow integra el SDK oficial `com.google.android.gms:play-services-ads` (Google AdMob) para mostrar banners y anuncios de video (intersticiales / recompensados).

---

## 2. Seguridad de los datos (*Data safety*)

### 2.1 Resumen general

- **¿Tu app recopila o comparte alguno de los tipos de datos de usuario obligatorios?** → **Sí** (a través del SDK de **Google Mobile Ads / AdMob**).
- **¿Todos los datos de usuario que recopila tu app se cifran en tránsito?** → **Sí** (HTTPS/TLS tanto en Google AdMob como en las solicitudes de extracción hacia URLs HTTPS).
- **¿Ofreces una forma para que los usuarios soliciten que se eliminen sus datos?** → **No aplica / No hay cuentas** (PinFlow no tiene cuentas ni servidores propios; los usuarios pueden borrar datos locales desde Ajustes o desinstalar la app, y restablecer/eliminar su `AD_ID` en los ajustes de Android).

> **Nota sobre registros de errores propios de PinFlow:**
> Los *crash logs* e informes de diagnóstico generados por PinFlow se almacenan **exclusivamente en el almacenamiento interno del dispositivo** y solo se envían si el usuario pulsa explícitamente *Compartir* o *Reportar en GitHub Issues*.

### 2.2 Tipos de datos declarados por Google Mobile Ads (AdMob)

Basado en la documentación oficial de Google Mobile Ads SDK (`play-services-ads`) para Android:

| Categoría Play Console | Tipo de dato | ¿Recopilado? | ¿Compartido? | ¿Procesado de forma efímera? | ¿Obligatorio u opcional? | Fines (*Purposes*) |
| --- | --- | :---: | :---: | :---: | :---: | --- |
| **Ubicación** (*Location*) | **Ubicación aproximada** (*Approximate location*, derivada de la dirección IP) | Sí | Sí | No | Obligatorio | Publicidad o marketing; Análisis; Prevención del fraude, seguridad y cumplimiento |
| **Actividad en la app** (*App activity*) | **Interacciones en la app** (*App interactions*, p. ej. impresiones y clics en anuncios) | Sí | Sí | No | Obligatorio | Publicidad o marketing; Análisis; Prevención del fraude, seguridad y cumplimiento |
| **Información y rendimiento de la app** (*App info and performance*) | **Registros de fallos** (*Crash logs*) | Sí | Sí | No | Obligatorio | Análisis; Prevención del fraude, seguridad y cumplimiento |
| **Información y rendimiento de la app** (*App info and performance*) | **Diagnósticos** (*Diagnostics*, p. ej. latencia y errores de carga de anuncios) | Sí | Sí | No | Obligatorio | Análisis; Prevención del fraude, seguridad y cumplimiento |
| **Identificadores del dispositivo o de otros tipos** (*Device or other IDs*) | **Identificadores del dispositivo o de otros tipos** (`AD_ID` / ID de publicidad de Android) | Sí | Sí | No | Obligatorio | Publicidad o marketing; Análisis; Prevención del fraude, seguridad y cumplimiento |

> **Recomendación antes de enviar:** confirma la versión exacta de `play-services-ads` en la [guía oficial de Data Safety de Google AdMob](https://developers.google.com/admob/android/privacy/play-data-disclosure) por si Google actualiza algún campo.

### 2.3 ID de publicidad (*Advertising ID*)

En *Contenido de la app → ID de publicidad*:
- **¿Tu app usa un ID de publicidad?** → **Sí**.
- **Motivos:**
  - Publicidad o marketing
  - Análisis
  - Prevención del fraude, seguridad y cumplimiento

---

## 3. Clasificación de contenido (IARC)

En *Contenido de la app → Clasificación de contenido*, crea un cuestionario nuevo:

- **Categoría:** **Utilidad, productividad, comunicación u otro** (*Utility, Productivity, Communication, or Other*).
- **Respuestas recomendadas:**
  - Violencia, sangre, contenido sexual, desnudez, lenguaje soez, drogas/alcohol/tabaco, apuestas: **No** (la app no incluye ese contenido; el usuario proporciona sus propias URLs o videos locales).
  - ¿Los usuarios pueden interactuar o compartir contenido entre sí dentro de la app (feed social, chat, comentarios)? → **No**.
  - ¿Comparte la ubicación física actual del usuario con otros usuarios? → **No**.
  - ¿Permite compras digitales dentro de la app? → **No**.
  - ¿Es un navegador web o motor de búsqueda? → **No**.
- Resultado esperado: **Todo público / E (Everyone) / PEGI 3**, sujeto a la revisión de IARC.

---

## 4. Público objetivo y categoría de tienda

- **Público objetivo recomendado:** **13–15, 16–17 y 18+** (o **18+** si prefieres una configuración más estricta).
  - **Importante:** **NO** selecciones menores de 13 años para evitar incumplimientos con la *Política de Familias* de Google Play al usar anuncios estándar de Google AdMob.
- **¿Tu ficha de Play Store podría atraer accidentalmente a niños?** → **No**.
- **Tipo de app:** **Aplicación** (*App*).
- **Categoría:** **Personalización** (*Personalization*).
- **Modelo:** **Gratuita** (con anuncios).
- **Contacto de soporte:** `https://github.com/AlejoBarriosDev/pinflow-android/issues`

---

## 5. Configuración de firma Release y GitHub Secrets

Antes de publicar en Google Play Store, genera un **upload keystore** propio, **nunca** lo subas al repositorio y configúralo como Secrets en GitHub Actions.

### Paso 1: Generar el keystore de carga (`upload-keystore.jks`)

Ejecuta en tu equipo local (guarda una copia de seguridad segura de este archivo y sus contraseñas):

```bash
keytool -genkeypair -v \
  -keystore upload-keystore.jks \
  -alias pinflow-upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

### Paso 2: Codificar el keystore en Base64

- **Linux / macOS:**
  ```bash
  base64 -w 0 upload-keystore.jks > upload-keystore.b64
  ```
  *(En macOS sin `-w`: `base64 -i upload-keystore.jks | tr -d '\n' > upload-keystore.b64`)*
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("upload-keystore.jks")) | Set-Content upload-keystore.b64
  ```

Copia el contenido completo de `upload-keystore.b64` y luego bórralo de carpetas temporales.

### Paso 3: Configurar Secrets en GitHub

Ve a **GitHub → `AlejoBarriosDev/pinflow-android` → Settings → Secrets and variables → Actions → New repository secret** y agrega:

| Secret | Obligatorio | Descripción |
| --- | :---: | --- |
| `RELEASE_KEYSTORE_BASE64` | Sí (para `.aab` firmado) | Contenido en Base64 de `upload-keystore.jks`. |
| `RELEASE_STORE_PASSWORD` | Sí (para `.aab` firmado) | Contraseña del keystore. |
| `RELEASE_KEY_ALIAS` | Sí (para `.aab` firmado) | Alias de la clave (ej. `pinflow-upload`). |
| `RELEASE_KEY_PASSWORD` | Sí (para `.aab` firmado) | Contraseña de la clave privada. |
| `ADMOB_APP_ID` | Recomendado en prod | App ID real de AdMob (`ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY`). |
| `ADMOB_BANNER_ID` | Recomendado en prod | Ad Unit ID real para Banner. |
| `ADMOB_INTERSTITIAL_VIDEO_ID` | Recomendado en prod | Ad Unit ID real para Interstitial Video. |
| `ADMOB_REWARDED_VIDEO_ID` | Recomendado en prod | Ad Unit ID real para Rewarded Video. |

> **Nota sobre IDs de prueba por defecto:** mientras no configures los Secrets `ADMOB_*`, PinFlow compila automáticamente con los **IDs oficiales de prueba de Google AdMob**:
> - App ID: `ca-app-pub-3940256099942544~3347511713`
> - Banner: `ca-app-pub-3940256099942544/6300978111`
> - Interstitial Video: `ca-app-pub-3940256099942544/8691691433`
> - Rewarded Video: `ca-app-pub-3940256099942544/5224354917`
>
> **Obligatorio antes de enviar a producción en Play Store:** reemplaza esos IDs de prueba por tus IDs reales de la consola de AdMob para cumplir las políticas de Google.

### Paso 4: Habilitar GitHub Pages en `/docs`

1. En GitHub ve a **Settings → Pages**.
2. En **Build and deployment → Source**, elige **Deploy from a branch**.
3. Selecciona la rama **`main`** y la carpeta **`/docs`**, luego pulsa **Save**.
4. En unos minutos tu Política de Privacidad bilingüe (`docs/index.html`) estará disponible en:
   `https://alejobarriosdev.github.io/pinflow-android/`
5. Pega esa URL en **Google Play Console → Contenido de la app → Política de privacidad**.

### Paso 5: Generar y descargar el `.aab`

Con los Secrets configurados, crea y pushea un tag `v*` (por ejemplo `v1.1.0`) o ejecuta manualmente el workflow de GitHub Actions. También puedes compilar localmente con:

```bash
export KEYSTORE_PATH=/ruta/segura/upload-keystore.jks
export KEYSTORE_PASSWORD="tu_store_password"
export KEY_ALIAS="pinflow-upload"
export KEY_PASSWORD="tu_key_password"

./gradlew testDebugUnitTest lintDebug bundleRelease
```

El paquete listo para subir a Google Play Console se genera en:
`app/build/outputs/bundle/release/app-release.aab`
