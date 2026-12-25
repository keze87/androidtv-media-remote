# El Quincho del Carpincho

Aplicación Android TV (Jetpack Compose + Compose TV) que unifica los módulos principales de la suite del Carpincho más el reproductor/login integrado de YouTube.

![Captura de Android TV Media Remote](docs/screenshot.png)

---

## Arquitectura por *features*

```
app/src/main/java/ar/carpincho/plaympv/
├── CarpinchoApplication.kt          # Precarga asíncrona en Dispatchers.IO sin runBlocking en UI
├── MainActivity.kt                  # Host de navegación, tabs y launchers :player / YouTube
├── core/
│   ├── AppContainer.kt              # Contenedor manual de dependencias y ViewModelFactory
│   ├── discovery/                   # mDNS, detección de subred y descubrimiento LAN
│   ├── media/                       # Modelos base, MediaClassifier, PlaybackQueue, ThumbnailManager
│   ├── network/                     # CarpinchoNetwork, HttpResult, executeWithRetry (3 intentos), CarpinchoLog
│   ├── storage/                     # AppPreferences, DataStoreAppPreferences + CredentialVault (Keystore AES-GCM)
│   └── ui/                          # Tema, CarpinchoNavComponents, diálogos compartidos
├── feature/
│   ├── archivos/                    # DufsClient, BrowserViewModel, BrowserScreen/Components, ServerSelect
│   ├── dragon/                      # DragonClient, DragonViewModel, DragonScreen/Components/Dialogs
│   ├── rockola/                     # RockolaClient (HTTP + WS), RockolaAudioEngine, RockolaViewModel/Screen
│   ├── links/                       # LinksClient, LinksViewModel, LinksScreen/Components/Dialogs
│   └── youtube/                     # YouTubeEmbedActivity, YouTubeAuthActivity
└── player/                          # PlayerActivity (libmpv), ExoPlayerActivity, PlayerMpvOverlay, PlayerDialogs, MpvLauncher
```

---

## Configuración del servidor Dufs y servicios

1. Levantá Dufs en tu PC o NAS apuntando a tu carpeta multimedia (ej. puerto `17298`). Si querés permitir borrado desde la TV, agregá el flag `-A`:
   ```bash
   dufs /ruta/a/tu/multimedia -p 17298 -A
   ```
   Con autenticación básica:
   ```bash
   dufs /ruta/a/tu/multimedia -p 17298 -A -a usuario:clave@/:rw
   ```
2. En la app, tocá **Agregar** (o **Conectar IP**), ingresá tu host (`192.0.2.99:17298` o `mi-pc.local`), usuario/contraseña opcionales y usá **Probar** antes de guardar.
3. Si corrés **Dr@gón** (`17296`), **Links** (`17292`) o **La Rockola** (`17290`) en el mismo host, la app los descubre automáticamente desde los servidores guardados.

---

## Motores de reproducción, formatos y subtítulos

| Motor | Proceso | Cuándo conviene usarlo |
|---|---|---|
| **libmpv (integrado)** | `:player` | Máxima compatibilidad de códecs/contenedores (`.mkv`, `.webm`, `.avi`, `.flac`, `.opus`), subtítulos `.ass`/`.ssa` complejos, zoom/panscan/volteo y tono HDR. |
| **ExoPlayer (Media3)** | `:player` | Reproducción liviana con decodificación hardware nativa Android TV y fallback automático sugerido a `libmpv` si el códec/contenedor no está soportado. |
| **Externo (MPV / mpvEx)** | App externa | Cuando preferís delegar la reproducción a `is.xyz.mpv` o `mpvEx` instalados en el dispositivo. |

- **Subtítulos externos:** detecta automáticamente `.srt`, `.ass`, `.ssa`, `.vtt` y `.lrc` en la misma carpeta, priorizando los que coinciden con el nombre base del video.
- **Reanudación:** guarda progreso entre **5 s** y **95 %** (en archivos de duración >= 30 s) en un mapa LRU de hasta **200** entradas.

---

## Controles en Android TV (D-Pad)

- **Navegación general:** `D-Pad` mueve el foco entre tarjetas y cápsula superior; `OK / Enter` abre o conmuta (en **Rockola**, tocar un tema lo agrega/quita de la cola; mantener presionado abre el menú contextual para reproducir al instante); `Atrás` sube de carpeta o vuelve a la selección de servicio.
- **Durante reproducción (`libmpv` / `ExoPlayer`):** `OK` pausa/reanuda (o abre OSD si está oculto), `Izquierda / Derecha` retrocede/adelanta, `Arriba / Abajo` muestra el OSD, y teclas multimedia dedicadas (`Play/Pause`, `Next`, `Prev`, `FF`, `REW`).
- **Visor YouTube:** `D-Pad` maneja zoom (sin cursor) o cursor virtual; `OK` hace click cuando el cursor está activo.

---

## Seguridad y red

- `android:allowBackup="false"` y credenciales cifradas en reposo con **Android Keystore (AES-GCM)** dentro de **Jetpack DataStore** (`DataStoreAppPreferences` + `VaultResult`). Si falla el descifrado (por ejemplo, clave invalidada), conserva el blob cifrado sin sobrescribirlo y marca el servidor con **`Reingresar clave`**.
- `network_security_config.xml` exige HTTPS estricto en dominios externos (`youtube.com`, `googlevideo.com`, `google.com`, etc.) y permite HTTP en `base-config` porque Android XML no soporta rangos CIDR para IPs LAN arbitrarias (complementado por `CarpinchoNetwork.esHostPrivadoOLocal`).
- `MpvLauncher` envía `Authorization` mediante `http-header-fields` a `libmpv` y `ExoPlayer` sin incrustar credenciales en URLs ni en `CarpinchoLog`.

---

## Instalar con Obtainium

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522ar.carpincho.plaympv%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fkeze87%252Fandroidtv-media-remote%2522%252C%2522author%2522%253A%2522keze87%2522%252C%2522name%2522%253A%2522Quincho%2520%2528PlayMPV%2529%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%257D%2522%257D">
    <img src="https://img.shields.io/badge/Obtainium-Instalar_APK-6D28D9?style=for-the-badge&logo=android&logoColor=white" alt="Instalar con Obtainium" />
  </a>
  <br /><br />
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522ar.carpincho.plaympv%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fkeze87%252Fandroidtv-media-remote%2522%252C%2522author%2522%253A%2522keze87%2522%252C%2522name%2522%253A%2522Quincho%2520%2528PlayMPV%2529%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%257D%2522%257D">
    <img src="docs/obtainium-qr.png" alt="QR para agregar Quincho en Obtainium" width="220" />
  </a>
</p>

> Escaneá el QR con tu cámara o tocá el botón para agregar **Quincho (PlayMPV)** a **Obtainium**.

### Android TV — Downloader by AFTVnews

Si instalás directo desde la TV con **Downloader by AFTVnews**, abrí la app e ingresá el código:

**`8447653`** *(o entrá a `https://github.com/keze87/androidtv-media-remote/releases`)*

Elegí el último `.apk` para instalarlo.

---

## Build, calidad y tests

- **Gradle 9.8.0** + **AGP 9.5.3** (ejecuta en JDK 27 compilando con Java Toolchain **21**).
- Verificación completa:
  ```bash
  ./gradlew testDebugUnitTest koverVerifyDebug koverXmlReportDebug lint compileDebugKotlin -PwarningsAsErrors=true detekt ktlintCheck
  ```
- APK Release (con **R8** activado) y APK de pruebas instrumentadas:
  ```bash
  ./gradlew assembleRelease assembleDebugAndroidTest
  ```
- E2E en emulador / dispositivo:
  ```bash
  ./gradlew connectedDebugAndroidTest
  ```

---

## Solución de problemas

- **No se puede borrar archivos en Dufs:** verificá haber iniciado Dufs con el flag `-A`.
- **No conecta por `.local`:** la app resuelve mDNS a IPv4 automáticamente antes de abrir `libmpv`, pero si tu router bloquea mDNS configurá la IP de respaldo en el servidor.
- **Banner `Reingresar clave` en un servidor:** la clave del Keystore cambió o el payload quedó inválido; editá el servidor y volvé a ingresar usuario y contraseña.

---

## ⚠️ Estado del proyecto

Este proyecto **no tiene soporte** ni se aceptan pedidos de nuevas funcionalidades. Si te sirve o querés sumar algo que te haga falta, sentite más que invitado a hacer un fork y animarte a agregar lo que quieras bajo los términos de la licencia.

---

## 🤖 Metodología de desarrollo

El código de este proyecto fue generado con asistencia de inteligencia artificial, bajo dirección humana continua en arquitectura, diseño de producto y revisión técnica. No se trata de generación sin control.

---

## 📜 Atribuciones y Licencias de Terceros

Este proyecto se distribuye bajo licencia [MIT](LICENSE) e incluye los siguientes recursos de terceros en el repositorio:

- **Fredoka (`fredoka.ttf` / `Fredoka.ttf`)** (`app/src/main/res/font/fredoka.ttf`, `app/src/main/assets/fonts/Fredoka.ttf`): tipografía de Milena Brandão y Hafontia (The Fredoka Project Authors, Google Fonts) — licencia **SIL Open Font License 1.1**.
- **Pacifico (`Pacifico-Regular.ttf`)** (`app/src/main/assets/fonts/Pacifico-Regular.ttf`): tipografía de Vernon Adams, Jacques Le Bailly, Botjo Nikoltchev y Ani Petrova (Google Fonts) — licencia **SIL Open Font License 1.1**.
- **Gradle Wrapper** (`gradle/wrapper/gradle-wrapper.jar`): herramienta de build de Gradle Inc. — licencia **Apache-2.0**.
- **Reproductores y librerías principales**: `libmpv` (`mpv-android` / GPLv2+ & LGPLv2.1+), AndroidX Media3 / ExoPlayer (**Apache-2.0**) y Jetpack Compose (**Apache-2.0**).
