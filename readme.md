# Pocket-NOC

Aplicación móvil desarrollada en **Kotlin y Jetpack Compose (Material 3)** para el monitoreo de disponibilidad y latencia de red desde Android (**TCP/HTTP/HTTPS**), con chequeos periódicos en segundo plano mediante **WorkManager**, widget oscuro de pantalla de inicio, persistencia local en JSON y suite integrada de diagnóstico en campo (**Toolbox**).

> **Nota de portafolio:** Repositorio completamente sanitizado. No contiene direcciones IP productivas, credenciales ni llaves de firma. El keystore (`pocket-noc.jks`) y sus credenciales se inyectan exclusivamente en tiempo de compilación mediante variables de entorno/secretos en GitHub Actions. Las plantillas rápidas (`DefaultNocTemplates`) utilizan únicamente DNS públicos (`1.1.1.1`, `8.8.8.8`) e IPs privadas genéricas de ejemplo (`192.168.1.x`). *(Proyecto desarrollado con apoyo de IA bajo mi especificación, dirección y validación funcional).*

## Arquitectura Visual

```mermaid
flowchart LR
    UI["Compose Material 3 UI<br/>(Monitor · Toolbox · Historial · Alertas · Ajustes)"] --> NET["Capa de Red<br/>(NetworkMonitor · NetworkTools)"]
    UI --> DATA["Persistencia y Exportación<br/>(NocStorage · Phase1/2 · ReportExporter)"]
    NET --> DATA
    BG["MonitorWorker<br/>(WorkManager cada 15 min)"] --> NET
    BG --> DATA
    BG --> WIDGET["PocketNocWidgetProvider<br/>(Widget oscuro · Refresco en 1 toque)"]
    UI --> WIDGET
```

### Vista previa de interfaz

<p align="center"> <img src="docs/assets/logo-shield.png" alt="Pocket NOC Logo" width="120" /> </p>

| Monitor Principal | Detalle y Gráfica | Herramientas (Toolbox) |
| :---: | :---: | :---: |
| ![Monitor Principal](docs/assets/screen-monitor.jpg) | ![Detalle y Gráfica](docs/assets/screen-detail.jpg) | ![Herramientas](docs/assets/screen-tools.jpg) |

| Animación de Latencia en Vivo | Widget de Pantalla de Inicio |
| :---: | :---: |
| ![Animación de Latencia](docs/assets/anim-chart.gif) | ![Widget de Pantalla de Inicio](docs/assets/widget-preview.jpg) |

## Estructura del Repositorio

```text
Pocket-NOC/
├── .github/
│   └── workflows/
│       └── android-ci.yml       # Pipeline CI/CD para compilación y firma de APK
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/pocketnoc/
│       │   ├── MainActivity.kt
│       │   ├── data/            # NocStorage, NocStoragePhase1, NocPhase2Storage y ReportExporter
│       │   ├── model/           # NocModels, NocPhase1Models y NocPhase2Models
│       │   ├── network/         # NetworkMonitor (TCP/HTTP/HTTPS) y NetworkTools (LAN/Puertos/SSL/WoL)
│       │   ├── ui/              # PocketNocApp, SecondaryTabs, ToolsTab, Diálogos y NocColors
│       │   ├── widget/          # PocketNocWidgetProvider (AppWidgetProvider)
│       │   └── worker/          # MonitorWorker (WorkManager periódico cada 15 min)
│       └── res/
│           ├── drawable/        # Recursos vectoriales de notificaciones y widget
│           ├── layout/          # widget_pocket_noc.xml
│           ├── values/          # strings.xml (EN por defecto)
│           ├── values-es/       # strings.xml (ES)
│           └── xml/             # file_paths.xml, pocket_noc_widget_info.xml y locales_config.xml
├── docs/
│   └── assets/                  # Capturas, logo, widget y animación de interfaz oscura
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── .gitignore
└── README.md
```

## Capacidades Técnicas Destacadas

* **Monitoreo multiprotocolo con doble confirmación y semáforo (`NetworkMonitor.kt`, `NocPhase2Models.kt`, `NocPhase2Storage.kt`, `PocketNocApp.kt`, `EndpointDetailDialog.kt`):** Chequeos TCP, HTTP y HTTPS con reintento automático de confirmación antes de marcar caída, umbrales configurables de latencia (*Warning* / *Critical*), *sparklines* en tarjetas y gráfica interactiva con inspección táctil en `ModalBottomSheet`.
* **Gestión operativa y multiperfil (`PocketNocApp.kt`, `AddEndpointDialog.kt`, `NocStoragePhase1.kt`):** Perfiles de red independientes, búsqueda y filtros por estado o grupo, edición de nodos conservando el historial, notas operativas, modo mantenimiento (pausa) y fijado de nodos críticos.
* **Suite de diagnóstico de red — Toolbox (`NetworkTools.kt`, `ToolsTab.kt`):** Escáner LAN `/24` concurrente, escáner de puertos comunes, inspector de certificados TLS/SSL con consulta de IP pública y Wake-on-LAN mediante paquetes UDP con equipos guardados.
* **Segundo plano, widget y exportación nativa (`MonitorWorker.kt`, `PocketNocWidgetProvider.kt`, `ReportExporter.kt`, `SecondaryTabs.kt`):** Chequeos periódicos cada 15 min con `WorkManager` y notificaciones tocables hacia `MainActivity`, widget oscuro de pantalla de inicio con refresco en 1 toque sincronizado, exportación de resúmenes en texto, `.csv` y respaldo `.json` mediante `FileProvider`, e importación directa de `.json` con `OpenDocument`.
* **Internacionalización nativa EN/ES (`values/strings.xml`, `values-es/strings.xml`):** Interfaz bilingüe completa (inglés por defecto y español) con soporte de cambio de idioma desde ajustes.

## Inicio Rápido

Requisitos: **JDK 17**, **Android SDK** y **Gradle** (o compilación directa mediante el flujo de GitHub Actions en `.github/workflows/android-ci.yml`).

1. Clona el repositorio y compila el APK de depuración:

   ```bash
   gradle assembleDebug
   ```
2. *(Opcional)* Para firma personalizada, configura en tu entorno o secretos de GitHub Actions las variables `POCKET_NOC_KEYSTORE_PATH`, `POCKET_NOC_STORE_PASSWORD`, `POCKET_NOC_KEY_ALIAS` y `POCKET_NOC_KEY_PASSWORD`.
3. Instala el archivo `.apk` generado en un dispositivo Android o emulador.