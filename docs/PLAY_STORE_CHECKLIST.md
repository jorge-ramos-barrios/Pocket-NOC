# Pocket NOC — Checklist de publicación en Google Play

## 1. GitHub Pages (Política de privacidad)
1. En GitHub, abre **Settings → Pages**.
2. En **Build and deployment**, elige **Deploy from a branch**.
3. Selecciona rama **`main`** y carpeta **`/docs`**, luego guarda.
4. URL para Play Console: `https://jorge-ramos-barrios.github.io/Pocket-NOC/privacy.html`

## 2. Verificar `applicationId` antes del primer envío
- Actual: `com.pocketnoc` (en `app/build.gradle.kts`).
- Antes de crear la app en Play Console, confirma que `com.pocketnoc` esté libre. Si ya existe en Play Store, cámbialo por uno único (ej. `com.jorgeramos.pocketnoc`) **antes** de subir el primer `.aab`, ya que nunca se puede cambiar después de publicado.

## 3. Artefacto y firma
- En GitHub Actions, descarga **`Pocket-NOC-AAB`** (`dist/Pocket-NOC.aab`) para Play Console y **`Pocket-NOC`** (`dist/Pocket-NOC.apk`) para instalaciones locales.
- Al crear la app en Play Console, deja activado **Play App Signing**; tu keystore actual (`POCKET_NOC_KEYSTORE_B64`) fungirá como *upload key*.

## 4. Declaración de `FOREGROUND_SERVICE_SPECIAL_USE`
- **Justificación (EN):**
  `Pocket NOC provides user-initiated continuous network uptime monitoring (Guard Mode) for servers, routers, and LAN/VPN hosts. Because users require real-time outage alerts with intervals below Android WorkManager's 15-minute minimum, a persistent foreground service with a visible ongoing notification runs only while the user explicitly enables Guard Mode.`
- **Video requerido (~30 s):** muestra la app abriendo Ajustes, activando **Modo Guardia**, apareciendo la notificación persistente en la barra de estado y desactivándolo para mostrar que el servicio se detiene.

## 5. Seguridad de datos (Data Safety)
- ¿Recopila o comparte datos del usuario? **No** (todo se guarda localmente en el dispositivo; los webhooks y hosts son destinos configurados e iniciados por el usuario).
- Cifrado en tránsito: las conexiones HTTPS y webhooks HTTPS usan TLS.

## 6. Prueba cerrada (cuenta personal)
- Invitar al menos **12 testers reales** (recomendado 15–18) y mantener la prueba activa **14 días continuos** antes de solicitar acceso a producción.
