# PinFlow — Google Play Store Assets

Activos gráficos promocionales de **PinFlow** (`com.alejobarrios.pinflow`, v1.1.0), generados fielmente a partir de la paleta oficial (*Coral–Violet on Deep Obsidian*: `#0E0D12`, `#1A1822`, `#FF5E7E`, `#8B5CF6`, `#CBB2FF`, `#F4F1FA`) y los vectores reales del ícono adaptativo (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_wallpaper_thumb.xml`).

## Catálogo de archivos

| Archivo | Dimensiones | Relación de aspecto | Formato | Modo | Tamaño | Ubicación recomendada en Google Play Console |
| --- | --- | --- | --- | --- | --- | --- |
| `icon-512x512.png` | 512 × 512 px | 1:1 | PNG | RGB (sin alfa) | 41.1 KB | **Ícono de la aplicación** (Ficha de Play Store → Gráficos principales) |
| `feature-graphic-1024x500.png` | 1024 × 500 px | ~2.05:1 | PNG | RGB (sin alfa) | 450.1 KB | **Gráfico destacado** (*Feature graphic*) |
| `screenshot-01-home.png` | 1080 × 1920 px | 9:16 | PNG | RGB (sin alfa) | 874.8 KB | **Captura de teléfono #1** — Inicio y pegado de URL |
| `screenshot-02-preview.png` | 1080 × 1920 px | 9:16 | PNG | RGB (sin alfa) | 1086.0 KB | **Captura de teléfono #2** — Vista previa y aplicación en tiempo real |
| `screenshot-03-dual-slots.png` | 1080 × 1920 px | 9:16 | PNG | RGB (sin alfa) | 917.4 KB | **Captura de teléfono #3** — Ranuras independientes Principal y Bloqueo |
| `screenshot-04-library.png` | 1080 × 1920 px | 9:16 | PNG | RGB (sin alfa) | 948.1 KB | **Captura de teléfono #4** — Biblioteca local offline y caché HLS |
| `screenshot-05-settings-compat.png` | 1080 × 1920 px | 9:16 | PNG | RGB (sin alfa) | 758.8 KB | **Captura de teléfono #5** — Controles de reproducción, ahorro de batería y compatibilidad |

## Notas de cumplimiento con Google Play Console
- **Ícono de alta resolución (`512 × 512`):** Cuadrado completo sin esquinas pre-redondeadas ni transparencias; Google Play aplica automáticamente la máscara adaptativa.
- **Gráfico destacado (`1024 × 500`):** PNG RGB opaco (sin canal alfa), listo para subir directamente.
- **Capturas de teléfono (`1080 × 1920`):** Proporción vertical 9:16 (entre 320 px y 3840 px, relación ≤ 2:1), todas por debajo del límite de 8 MB por archivo.
- **Idioma:** Los textos mostrados coinciden con la interfaz en español de PinFlow (`values-es/strings.xml`).
