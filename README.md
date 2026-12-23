# Pocket-NOC

Aplicación móvil desarrollada en **Kotlin y Jetpack Compose (Material 3)** para el monitoreo de disponibilidad y latencia de red desde Android (**TCP/HTTP/HTTPS**), con motor de chequeos en segundo plano mediante **WorkManager**, widget oscuro de pantalla de inicio, persistencia local en JSON y suite integrada de diagnóstico en campo (**Toolbox**).

> **Nota de portafolio:** Repositorio completamente sanitizado. No contiene direcciones IP productivas, credenciales ni llaves de firma. El keystore (`pocket-noc.jks`) y sus secretos se inyectan exclusivamente en tiempo de compilación mediante variables de entorno en GitHub Actions. Las plantillas rápidas (`DefaultNocTemplates`) utilizan únicamente DNS públicos (`1.1.1.1`, `8.8.8.8`) e IPs privadas genéricas de ejemplo (`192.168.1.x`), y las vistas previas en `docs/assets/` son mockups vectoriales con datos de demostración.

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

