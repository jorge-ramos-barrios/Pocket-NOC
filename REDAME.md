# Pocket-NOC

Aplicación móvil desarrollada en **Kotlin y Jetpack Compose (Material 3)** para el monitoreo de disponibilidad y latencia de red desde Android (**TCP/HTTP/HTTPS**), con chequeos continuos y en segundo plano mediante **WorkManager**, suite de **4 widgets nativos** (Claro/Oscuro), tema **Claro / Oscuro / Sistema**, modo compacto, seguridad biométrica offline, respaldos cifrados **AES-256** y herramientas de diagnóstico en campo (**Toolbox**).

> **Nota de portafolio:** Repositorio completamente sanitizado. No contiene direcciones IP productivas, credenciales ni llaves de firma. El keystore (`pocket-noc.jks`) y sus credenciales se inyectan exclusivamente en tiempo de compilación mediante variables de entorno/secretos en GitHub Actions. Las plantillas rápidas (`DefaultNocTemplates`) utilizan únicamente DNS públicos (`1.1.1.1`, `8.8.8.8`) e IPs privadas genéricas de ejemplo (`192.168.1.x`). *(Proyecto desarrollado con apoyo de IA bajo mi especificación, dirección y validación funcional).*

## Arquitectura Visual

```mermaid
flowchart LR
    UI["Compose Material 3 UI<br/>(Monitor · Toolbox · Historial · Alertas · Ajustes)"] --> NET["Capa de Red<br/>(NetworkMonitor · NetworkTools · NetworkToolsExtra · WebhookNotifier)"]
    UI --> DATA["Persistencia, Métricas y Seguridad<br/>(NocStorage · OpsMetricsCalculator · BackupCrypto · ReportExporter)"]
    NET --> DATA
    BG["MonitorWorker<br/>(WorkManager periódico + Quiet Hours)"] --> NET
    BG --> DATA
    BG --> WIDGET["WidgetCoordinator<br/>(4 Widgets Claro/Oscuro · Cambio de perfil y refresco)"]
    UI --> WIDGET
```

### Vista previa de interfaz

> *Nota sobre los assets:* Las vistas previas, el logotipo y los mockups de widgets en `docs/assets/` son **recursos visuales conceptuales generados con IA** con datos de demostración sanitizados para ilustrar el diseño y las funcionalidades de la aplicación.

<p align="center"> <img src="docs/assets/logo-shield.png" alt="Pocket NOC Logo" width="120" /> </p>

| Monitor Principal | Detalle y Gráfica | Herramientas (Toolbox) |
| :---: | :---: | :---: |
| ![Monitor Principal](docs/assets/screen-monitor.jpg) | ![Detalle y Gráfica](docs/assets/screen-detail.jpg) | ![Herramientas](docs/assets/screen-tools.jpg) |

| Animación de Latencia en Vivo |
| :---: |
| ![Animación de Latencia](docs/assets/anim-chart.gif) |

### Suite de Widgets (Modo Oscuro y Claro)

| Resumen 4×2 (Oscuro) | Resumen 4×2 (Claro) |
| :---: | :---: |
| ![Widget Resumen Oscuro](docs/assets/widget-preview.jpg) | ![Widget Resumen Claro](docs/assets/widget-light.jpg) |

| Disponibilidad 2×2 | Nodos Fijados 4×2 | Latencia en Vivo 4×2 |
| :---: | :---: | :---: |
| ![Widget Compacto 2x2](docs/assets/widget-compact.jpg) | ![Widget Nodos Fijados](docs/assets/widget-pinned.jpg) | ![Widget Latencia en Vivo](docs/assets/widget-latency.jpg) |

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
│       │   ├── data/            # NocStorage, Phase1/2, OpsMetricsCalculator, BackupCrypto y ReportExporter
│       │   ├── model/           # NocModels, NocPhase1Models y NocPhase2Models
│       │   ├── network/         # NetworkMonitor, NetworkTools, NetworkToolsExtra y WebhookNotifier
│       │   ├── ui/              # PocketNocApp, SecondaryTabs, ToolsTab, ToolsExtraSections, OpsMetricsUi, BiometricAuthHelper y NocColors
│       │   ├── widget/          # WidgetCoordinator y 4 AppWidgetProviders (Summary, Compact, Pinned, Chart)
│       │   └── worker/          # MonitorWorker (WorkManager periódico)
│       └── res/
│           ├── drawable/        # Recursos vectoriales y fondos Claro/Oscuro para widgets
│           ├── layout/          # widget_pocket_noc.xml, _compact, _pinned y _chart
│           ├── values/          # strings.xml (EN por defecto)
│           ├── values-es/       # strings.xml (ES)
│           └── xml/             # file_paths.xml, *_widget_info.xml y locales_config.xml
├── docs/
│   └── assets/                  # Vistas previas, logo, widgets y animación generados con IA
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── .gitignore
└── README.md
```

## Capacidades Técnicas Destacadas

* **Monitoreo multiprotocolo inteligente (`NetworkMonitor.kt`, `PocketNocApp.kt`, `EndpointDetailDialog.kt`):** Chequeos TCP, HTTP y HTTPS con validación de palabra clave (*Keyword Check*), alertas de vencimiento SSL, **histéresis de fallos consecutivos** (1–3 chequeos antes de marcar caída), verificación continua en primer plano, umbrales configurables (*Warning* / *Critical*), *sparklines* y gráfica interactiva.
* **Gestión operativa, apariencia y seguridad (`NocColors.kt`, `BiometricAuthHelper.kt`, `BackupCrypto.kt`, `SecondaryTabs.kt`):** Perfiles independientes, modo mantenimiento global o por nodo, **Tema Claro / Oscuro / Sistema**, **Modo compacto / ligero**, bloqueo offline con huella/PIN (`BiometricPrompt`), máscara de secretos en webhooks y exportación/importación de respaldos JSON cifrados con **AES-256-GCM**.
* **Suite de diagnóstico de red — Toolbox (`NetworkTools.kt`, `NetworkToolsExtra.kt`, `ToolsTab.kt`, `ToolsExtraSections.kt`):** Escáner LAN `/24` concurrente, Ping en vivo con gráfica y jitter, escáner de puertos, **Inspector HTTP** (GET/HEAD, redirecciones y cabeceras), **Traceroute (TTL)** salto a salto, DNS sobre HTTPS (DoH), calculadora CIDR, inspector TLS/SSL y Wake-on-LAN.
* **Métricas operativas, alertas y 4 widgets (`OpsMetricsCalculator.kt`, `WebhookNotifier.kt`, `MonitorWorker.kt`, `WidgetCoordinator.kt`, `ReportExporter.kt`):** Cálculo de **MTTR**, disponibilidad global e incidentes en Historial/Alertas y reportes exportados; notificaciones con *Quiet Hours* y webhooks (Discord, Telegram, Slack, Genérico); y **4 widgets nativos** (Resumen, Disponibilidad 2×2, Nodos fijados con *sparklines* y Latencia en vivo) con cambio rápido de perfil y soporte Claro/Oscuro.
* **Internacionalización nativa EN/ES (`values/strings.xml`, `values-es/strings.xml`):** Interfaz bilingüe completa (inglés por defecto y español) con cambio de idioma desde ajustes.

## Inicio Rápido

Requisitos: **JDK 17**, **Android SDK** y **Gradle** (o compilación directa mediante el flujo de GitHub Actions en `.github/workflows/android-ci.yml`).

1. Clona el repositorio y compila el APK de depuración:

   ```bash
   gradle assembleDebug
   ```

2. *(Opcional)* Para firma personalizada, configura en tu entorno o secretos de GitHub Actions las variables `POCKET_NOC_KEYSTORE_PATH`, `POCKET_NOC_STORE_PASSWORD`, `POCKET_NOC_KEY_ALIAS` y `POCKET_NOC_KEY_PASSWORD`.

3. Instala el archivo `.apk` generado en un dispositivo Android o emulador.