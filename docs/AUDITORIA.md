# Auditoría Técnica — El Quincho del Carpincho (`PlayMPV/`)

**Fecha:** 2026-11-28  
**Alcance:** `PlayMPV/app/src/main/**`, `PlayMPV/app/src/test/**`, configuración Gradle y `AndroidManifest.xml` (Fase 0, sin modificar código de la aplicación).

---

## 1. Resumen ejecutivo

`PlayMPV` creció desde un cliente Dufs ("El Cine del Carpincho") hasta unificar 4 módulos de la suite (**Archivos/Dufs**, **Las Series del Dr@gón**, **La Rockola del Carpincho**, **Los Links del Carpincho**) más un visor/login embebido de **YouTube**. La base tiene buena separación de lógica pura en `domain/` (90.4 % de cobertura de líneas), pero la capa de UI, actividades reproductoras y clientes HTTP acumuló deuda técnica importante:

| Métrica | Resultado medido | Observación |
|---|---|---|
| Código fuente (`app/src/main/java`) | **19,237 líneas** en **45 archivos** | 15 archivos superan las 400 líneas (máx. 1,360) |
| Tests unitarios JVM (`testDebugUnitTest`) | **21 suites, 95 tests** (0 fallos) | 0 tests instrumentados (`androidTest`) |
| Cobertura Kover (líneas) | **19.33 %** (2,230 / 11,539) | `domain/` 90.4 %, `data/` 35.2 %, `ui/` 14.2 %, `player/` 0.0 % |
| Cobertura Kover (ramas) | **15.25 %** (1,159 / 7,598) | `MainActivity`, `ui/theme`, `player/` en 0.0 % |
| Android Lint (`./gradlew lint`) | **4 errores, 23 warnings**, 3 info | `NewApi` + `RestrictedApi` en `YouTubeEmbedActivity` |
| Warnings del compilador Kotlin | **2 warnings** (`allWarningsAsErrors`) | `WebSettings.databaseEnabled` deprecado en YouTube |
| Detekt (`1.23.8`, `config/detekt/detekt.yml`) | **328 hallazgos** (en `detekt-baseline.xml`) | 49 `LongMethod`, 38 `LongParameterList`, 33 `CyclomaticComplexMethod` |
| ktlint (`12.1.2`, modo reporte) | **1,520 violaciones** | 1,191 en `main`, 327 en `test`, 2 en `.kts` |
| `UnusedResources` (Lint) | **0 recursos sin uso** | Todos los drawables y fuentes embebidas están referenciados |

### Hallazgos prioritarios
1. **Bug real de ciclo de vida (`MainActivity.kt:88`):** `reproduccionDesdeDragon` es un booleano en memoria sin `savedInstanceState`; si Android recrea `MainActivity` bajo presión de memoria mientras `:player` corre, el resultado de un episodio de Dragon se entrega a `BrowserViewModel`.
2. **Errores de Android Lint bloqueantes (4):** `YouTubeEmbedActivity.kt:382` invoca `webView?.webChromeClient` (API 26) con `minSdk = 24` (`NewApi`), más 3 `RestrictedApi` por `dispatchKeyEvent` (`YouTubeEmbedActivity.kt:572, 668`).
3. **WebSocket Rockola sin reconexión y con race conditions (`RockolaClient.kt`, `RockolaViewModel.kt`):** si cae el WS no reintenta reconectar; cada callback lanza una corrutina independiente; `ExoRockolaAudioEngine.posicionSeg()`/`duracionSeg()` devuelven `0.0` en silencio si se llaman fuera del hilo principal.
4. **Seguridad y credenciales en texto plano (`PreferencesRepository.kt`, `AndroidManifest.xml`, `MpvLauncher.kt`):** `allowBackup="true"` respalda contraseñas en claro de `SharedPreferences`, `usesCleartextTraffic="true"` es global y las credenciales viajan embebidas en `Intent` extras (`user:pass@host`) para `libmpv` y apps externas.
5. **Duplicación fuerte en UI, reproductores y clientes:** `CarpinchoSearchField` está definido en `CarpinchoNavComponents.kt:244` pero **muerto** mientras 4 pantallas duplican `OutlinedTextField`; `PlayerActivity` y `ExoPlayerActivity` duplican `onKeyDown`, OSD, diálogos de pistas y gestión de cola; 4 clientes HTTP duplican sondeo y manejo de errores.

---

## 2. Resultados de herramientas (Fase 0)

> Nota de entorno: Gradle `8.11.1` falla en el sistema si corre con JDK 27 (`27.0.1.1`). Todas las corridas se ejecutaron con `JAVA_HOME=/usr/lib/jvm/java-21-openjdk`.

### 2.1 Tests unitarios y cobertura (Kover `0.9.1`)
- Comando: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew testDebugUnitTest koverXmlReportDebug koverHtmlReportDebug`
- Resultado: **21 suites, 95 tests, 0 fallos, 0 errores, 0 omitidos**.
- Desglose por paquete (Kover XML `app/build/reports/kover/reportDebug.xml`):

| Paquete | Líneas cubiertas | % Líneas | Ramas cubiertas | % Ramas |
|---|---|---|---|---|
| `ar.carpincho.plaympv` | 0 / 651 | 0.0 % | 0 / 235 | 0.0 % |
| `ar.carpincho.plaympv.domain` | 989 / 1,094 | 90.4 % | 681 / 1,799 | 37.9 % |
| `ar.carpincho.plaympv.data` | 357 / 1,015 | 35.2 % | 198 / 851 | 23.3 % |
| `ar.carpincho.plaympv.ui` | 884 / 6,237 | 14.2 % | 280 / 3,180 | 8.8 % |
| `ar.carpincho.plaympv.ui.theme` | 0 / 194 | 0.0 % | 0 / 90 | 0.0 % |
| `ar.carpincho.plaympv.player` | 0 / 2,348 | 0.0 % | 0 / 1,443 | 0.0 % |
| **Total** | **2,230 / 11,539** | **19.33 %** | **1,159 / 7,598** | **15.25 %** |

Puntos ciegos críticos dentro de `data/` y `ui/` (lógica testeable hoy sin cobertura o casi nula):
- `PreferencesRepository.kt`: **0.0 %** (0/45 líneas)
- `DragonClient.kt`: **0.9 %** (1/106 líneas)
- `RockolaClient.kt`: **2.6 %** (3/114 líneas)
- `ThumbnailManager.kt`: **7.1 %** (13/183 líneas)
- `MediaInspector.kt`: **26.8 %** (42/157 líneas)
- `LinksViewModel.kt`: **40.7 %** (114/280 líneas)
- `RockolaViewModel.kt`: **59.5 %** (141/237 líneas)

### 2.2 Android Lint (`./gradlew lint`)
- Reporte: `app/build/reports/lint-results-debug.html` — **4 errores, 23 warnings, 3 info**.
- **Errores (4):**
  - `NewApi` — `YouTubeEmbedActivity.kt:382`: `webView?.webChromeClient?.onHideCustomView()` requiere API 26 (`minSdk = 24`).
  - `RestrictedApi` (×3) — `YouTubeEmbedActivity.kt:572, 668`: `ComponentActivity.dispatchKeyEvent` marcado con `@RestrictTo`.
- **Warnings (23):**
  - `OldTargetApi` (1): `targetSdk = 35` frente a `compileSdk = 36` (`app/build.gradle.kts:52`).
  - `GradleDependency` (11): `core-ktx` (`1.15.0` → `1.19.1`), `activity-compose` (`1.9.3` → `1.13.0`), `lifecycle-*` x3 (`2.8.7` → `2.11.1`), `compose-bom` (`2024.10.01` → `2026.11.01`), `tv-material` (`1.0.0` → `1.1.0`), `media3-*` x3 (`1.5.1` → `1.11.1`), `kotlinx-coroutines-test` (`1.9.0` → `1.10.2`).
  - `ModifierParameter` (5): parámetro `modifier: Modifier = Modifier` no es el primer parámetro opcional en `CarpinchoNavComponents.kt:68, 137, 183, 286` y `CarpinchoTheme.kt:136`.
  - `ChromeOsAbiSupport` (1): `abiFilters += listOf("armeabi-v7a", "arm64-v8a")` (`app/build.gradle.kts:58`).
  - `IconLocation` (4): bitmaps `card_carpincho_*.jpg` en `res/drawable/` sin carpeta de densidad (`drawable-nodpi` o densidades).
  - `IconMissingDensityFolder` (1): faltan `drawable-hdpi`, `drawable-mdpi`, `drawable-xxhdpi`.
- **Info (3):** `AutoboxingStateCreation` (`ExoPlayerActivity.kt:300`, `PlayerDialogs.kt:369, 373`: usan `mutableStateOf(Int)` en vez de `mutableIntStateOf`).
- `UnusedResources`: **0**.

### 2.3 Warnings del compilador Kotlin (`-PwarningsAsErrors=true`)
- Comando: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew compileDebugKotlin --rerun-tasks -PwarningsAsErrors=true`
- Resultado: falla por **2 warnings** tratados como error:
  1. `YouTubeAuthActivity.kt:79:17`: `'var databaseEnabled: Boolean' is deprecated. Deprecated in Java.`
  2. `YouTubeEmbedActivity.kt:281:17`: `'var databaseEnabled: Boolean' is deprecated. Deprecated in Java.`

### 2.4 Detekt (`1.23.8`, baseline en `app/detekt-baseline.xml`)
Configuración agregada en `config/detekt/detekt.yml` (modo reporte con `ignoreFailures = true` y baseline generado). **328 hallazgos** totales en el código actual:

| Regla Detekt | Cantidad | Archivos principales afectados |
|---|---:|---|
| `FunctionNaming` | 64 | Composables en PascalCase (regla estándar sin exclusión `@Composable`) |
| `ReturnCount` | 52 | `UrlAuthHelper`, `DragonScreen`, `BrowserScreen`, `YouTubeEmbedActivity` |
| `LongMethod` | 49 | `DragonScreen`, `RockolaScreen`, `PlayerActivity`, `BrowserScreen`, `ExoPlayerActivity`, `ServerSelectScreen`, `LinksScreen` |
| `LongParameterList` | 38 | Pantallas y diálogos Compose con decenas de lambdas sueltas |
| `CyclomaticComplexMethod` | 33 | `DragonScreen`, `PlayerActivity`, `BrowserScreen`, `ExoPlayerActivity`, `YouTubeEmbedActivity` |
| `MaxLineLength` (>140) | 32 | Pantallas y `MainActivity` |
| `ComplexCondition` | 13 | `BrowserViewModel`, `DragonViewModel`, `UrlAuthHelper`, `YouTubeEmbedActivity` |
| `UnusedImports` | 10 | `DragonClient`, `DufsClient`, `ExoPlayerActivity`, `LinksClient`, `MediaInspector`, `PreferencesRepository`, `RockolaAudioEngine`, `RockolaClient`, `RockolaScreen`, `YouTubeEmbedActivity` |
| `TooManyFunctions` | 9 | `BrowserViewModel`, `DragonViewModel`, `LinksViewModel`, `RockolaViewModel`, `PreferencesRepository`, `ThumbnailManager`, `UrlAuthHelper`, `YouTubeEmbedActivity` |
| `NestedBlockDepth` | 6 | `ExoPlayerActivity.onKeyDown`, `YouTubeEmbedActivity.dispatchKeyEvent`, `MediaInspector.extraerMetadata`, `PlayerFontHelper.asegurarFuentesEmbebidas`, `SubnetDetector.obtenerPrefijoRed`, `SystemFontScanner.leerFamiliaDesdeArchivo` |
| `LargeClass` (>600) | 3 | `MainActivity`, `BrowserViewModel`, `ExoPlayerActivity` |
| `TooGenericExceptionCaught` | 3 | `DragonClient`, `LinksClient`, `RockolaClient` |
| `MatchingDeclarationName` | 2 | `CarpinchoNavComponents.kt`, `CarpinchoTheme.kt` |
| `EmptyFunctionBlock` | 2 | `PlayerActivity` (`MPV.EventObserver`), `BrowserViewModelTest` |
| `UnusedParameter` | 1 | `MediaClassifier.mimeTypePara(nombre: String, ...)` |
| `UnusedPrivateProperty` | 1 | `SystemFontScanner.kt` (variable de loop `i`) |
| Otros (`ExplicitItLambdaParameter` 7, `LoopWithTooManyJumpStatements` 3) | 10 | Varios |

Top archivos por cantidad de hallazgos Detekt: `DragonScreen` (31), `RockolaScreen` (25), `PlayerActivity` (18), `BrowserScreen` (16), `ExoPlayerActivity` (16), `LinksScreen` (15), `ServerSelectScreen` (14), `PlayerDialogs` (12), `BrowserViewModel` (11), `YouTubeEmbedActivity` (11), `UrlAuthHelper` (11).

### 2.5 ktlint (`12.1.2`, modo reporte `ignoreFailures = true`)
- Total: **1,520 violaciones** (`1,191` en `main`, `327` en `test`, `2` en `app/build.gradle.kts`).
- Reglas dominantes en `main`: `multiline-expression-wrapping` (523), `function-signature` (378), `argument-list-wrapping` (85), `function-naming` (64), `blank-line-before-declaration` (47), `no-empty-first-line-in-class-body` (33), `max-line-length` (23), `no-unused-imports` (10).

---

## 3. Catálogo de hallazgos verificados

### 3.1 Arquitectura, tamaño de archivos y organización de paquetes

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Olor** | Alta | `MainActivity.kt:82-949` (949 líneas) | Mezcla host Compose, `ViewModelProvider.Factory` manual (L151-176), 2 `ActivityResultLauncher` (L92-139), 9 `mutableStateOf` de modales/estado UI (L194-203), lógica de armado de intents y reproducción para 4 módulos (L257-470), y un `AlertDialog` inline de Dragon (L658-698). | Extraer creación de dependencias a `AppContainer` manual, mover lambdas de lanzamiento a coordinadores por módulo y dejar `MainActivity` como host fino. |
| **Olor** | Alta | `ui/*.kt` (14 archivos planos) | Mezcla los 4 módulos (`Browser*`, `Dragon*`, `Rockola*`, `Links*`), `Server*`, `PlayerDialogs` y `Dialogs` en un único paquete `ui/`. | Reestructurar por feature: `feature/{archivos,dragon,rockola,links,youtube}`, `player/` y `core/{network,storage,ui,discovery}`. |
| **Olor** | Alta | `DragonScreen.kt` (1,360), `RockolaScreen.kt` (1,184), `BrowserScreen.kt` (1,113), `ServerSelectScreen.kt` (868), `LinksScreen.kt` (845), `PlayerDialogs.kt` (635) | Pantallas monolíticas con subcomponentes, split-views, banners, barras de búsqueda y hasta diálogos en el mismo archivo (ej. `DragonEpisodeContextDialog` en `DragonScreen.kt:1289`, `AlertDialog` en `RockolaScreen.kt:464, 545`). | Dividir por responsabilidad (`*Screen.kt`, `*Components.kt`, `*Dialogs.kt`) manteniendo archivos < 400 líneas. |
| **Olor** | Media | `BrowserViewModel.kt` (833), `DragonViewModel.kt` (564), `LinksViewModel.kt` (472), `RockolaViewModel.kt` (471) | `BrowserViewModel` además sondea Links/Dragon/Rockola al conectar (`BrowserViewModel.kt:286-303`) acoplando el módulo Archivos a los otros 3 clientes. | Extraer descubrimiento multi-servicio de la suite a un coordinador compartido en `core/discovery`. |

### 3.2 Código muerto confirmado

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Muerto** | Media | `CarpinchoNavComponents.kt:244-277` (`CarpinchoSearchField`) | Definido como `@Composable fun CarpinchoSearchField(...)` pero **0 referencias** en `main` ni `test`; en su lugar las 4 pantallas copian `OutlinedTextField`. | Reemplazar los `OutlinedTextField` duplicados en `BrowserScreen`, `DragonScreen`, `RockolaScreen` y `LinksScreen` por `CarpinchoSearchField` (ver §3.4). |
| **Muerto** | Baja | `BrowserViewModel.kt:726-728` (`limpiarMensajes`) | Función pública sin ninguna llamada en `main` ni en `test` (se usan `limpiarInfoMensaje()` y el borrado en `cargarDirectorio`). | Eliminar `limpiarMensajes()`. |
| **Muerto** | Baja | `BrowserViewModel.kt:517-521` (`alternarOrden`) | Solo referenciada en `BrowserViewModelTest.kt`; en `main` la UI usa `seleccionarOrden(modo, direccion)`. | Evaluar eliminar `alternarOrden()` trasladando el test a `seleccionarOrden` o mantener si se expone en algún atajo TV. |
| **Muerto** | Baja | `MediaClassifier.kt:74` (`mimeTypePara(nombre: String, tipo: MediaKind)`) | El parámetro `nombre` nunca se lee dentro de la función (solo hace `when (tipo)`). | Quitar el parámetro sin uso o usarlo si se decide inferir MIME por extensión. |
| **Muerto** | Baja | `SystemFontScanner.kt:126` (y `155`) | Variable de iteración `i` sin uso en `for (i in 0 until numTables)` (detekt `UnusedPrivateProperty`). | Reemplazar por `repeat(numTables)`. |
| **Muerto** | Baja | 10 imports en 10 archivos | `import kotlinx.serialization.json.Json` quedó huérfano en `DragonClient.kt:25`, `DufsClient.kt:21`, `LinksClient.kt:24`, `MediaInspector.kt:29`, `PreferencesRepository.kt:20`, `RockolaClient.kt:24` tras extraer `CarpinchoNetwork`; además `OkHttpClient` en `ExoPlayerActivity.kt:102` y `RockolaAudioEngine.kt:26`, `aspectRatio` en `RockolaScreen.kt:30`, `Composable` en `YouTubeEmbedActivity.kt:52`. | Limpiar los 10 imports muertos. |

### 3.3 Duplicación entre clientes HTTP y descubrimiento de red

*(Nota: la verificación en código muestra que parte ya fue extraída recientemente: `CarpinchoNetwork.kt` centraliza `OkHttpClient` + `Json`, y `ServiceDiscoveryHelper.kt` centraliza la construcción de candidatos de URL para Dragon, Rockola y Links. `SubnetDetector.kt` detecta subred LAN IPv4 y no se solapa con mDNS `.local` en `MpvLauncher.kt`.)*

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Duplicado** | Alta | `DufsClient.kt:37-48`, `DragonClient.kt:34-37`, `RockolaClient.kt:39-42`, `LinksClient.kt:32-35` | Existen **4 jerarquías de resultados de conexión** (`ConnectionOutcome`, `DragonConnectionOutcome`, `RockolaConnectionOutcome`, `LinksConnectionOutcome`) más `DirectoryResult` y `ProbeResult`. | Unificar en un contrato genérico `HttpResult<T>` / `ServiceConnectionOutcome` en `core/network`. |
| **Duplicado** | Alta | `DragonClient.kt:85-107`, `RockolaClient.kt:97-117`, `LinksClient.kt:80-104` | Los 3 repiten el bucle `buscarServidorActivo` (obtener candidatos de `ServiceDiscoveryHelper` → probar endpoint health → devolver `Success` o `Failed` con emoji) y `defaultHttpClient()` (`connectTimeout` 2-3s, `readTimeout` 5-15s, `writeTimeout` 5s). | Extraer un helper/base de descubrimiento HTTP y factory de `OkHttpClient` con presets en `CarpinchoNetwork`. |
| **Duplicado** | Media | `DragonClient.kt:116-204`, `LinksClient.kt:113-217`, `RockolaClient.kt:149-197`, `DufsClient.kt:217-293` | Patrón repetido 15+ veces de construir `Request`, ejecutar `httpClient.newCall(...).execute().use`, chequear `isSuccessful`, deserializar JSON y re-lanzar `CancellationException`. | Extraer `executeJson<T>` / `executeUnit` sobre `OkHttpClient` devolviendo `HttpResult<T>`. |
| **Riesgo** | Media | `DragonClient.kt`, `RockolaClient.kt`, `LinksClient.kt` vs `DufsClient.kt:111, 217` | Solo `DufsClient` implementa el límite de 3 reintentos (`RETRY_DELAY_MS = 250L`) en `probarConexion` y `obtenerDirectorioDetallado`; los otros 3 clientes fallan al primer `IOException`/5xx. | Unificar la política de reintentos (3 intentos con backoff corto en operaciones idempotentes `GET`/`HEAD`) en el cliente HTTP base. |
| **Riesgo** | Media | `DragonClient.kt:257-273`, `LinksClient.kt:222-238`, `RockolaClient.kt:119-140` | `DragonClient` y `LinksClient` validan `status == "ok"` + `service == "dragon"/"links"`. `RockolaClient` chequea `/health` (`status == "ok"`) y `/system/capabilities` (`has_mpv` y `has_edge_tts`). Si un proxy/portal cautivo devuelve HTML 200 o falta un campo, caen en `catch` devolviendo `false` sin distinguir error de formato vs red. | Tipar `HealthCheckResult` y cubrir con golden JSON tests (Fase 4). |

### 3.4 Duplicación en UI, Diálogos y Reproductores

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Duplicado** | Alta | `PlayerActivity.kt` (1,205) vs `ExoPlayerActivity.kt` (972) | `PlayerSharedComponents.kt` (308 líneas) solo comparte `PlaybackResultContract`, `PlayerFontHelper`, `PlayerMediaSessionHelper` y 4 composables (`PlayerLoadingOverlay`, `PlayerTopBar`, `PlayerSeekSection`, `PlayerTransportControls`). Siguen duplicados entre ambas Activities: `onKeyDown` (`PlayerActivity.kt:699-776` vs `ExoPlayerActivity.kt:617-695`), `PlayerOsdOverlay` (`L876-1020`) vs `ExoOsdOverlay` (`L790-895`), `TrackSelectorDialog` (`L1120-1205`) vs `ExoTrackSelectorDialog` (`L898-971`), auto-ocultado OSD (4s), `BackHandler`, armado de cola desde `Intent` y `cerrarReproductor()`/`cerrarConError()`. | Extraer `PlayerKeyHandler`, `PlayerOsdScaffold`, `PlayerTrackDialog` y `PlayerQueueIntentParser` a `player/` compartidos por ambos motores. |
| **Duplicado** | Media | `BrowserScreen.kt:294, 360`, `DragonScreen.kt:282, 338, 383`, `LinksScreen.kt:266, 329`, `RockolaScreen.kt:267` | **8 instancias** de `OutlinedTextField` con idénticos `RoundedCornerShape(14.dp)` y `OutlinedTextFieldDefaults.colors(...)`, ignorando `CarpinchoSearchField` (`CarpinchoNavComponents.kt:244`). | Reemplazar las 8 instancias por `CarpinchoSearchField` (agregando `placeholder` parametrizable y trailing clear opcional). |
| **Duplicado** | Media | `PlayerDialogs.kt:297-325` (`ChoosePlayerDialog`), `LinksDialogs.kt:208-236` (`LinkContextMenuDialog`) | Duplican exactamente el `onPreviewKeyEvent` con `vioKeyDown` para ignorar el `KeyUp` huérfano tras long-press. Mientras tanto, `DragonEpisodeContextDialog` (`DragonScreen.kt:1289`) **no lo tiene**, quedando expuesto a clicks accidentales al soltar OK en TV. | Extraer un modifier `Modifier.ignoreOrphanLongPressConfirm()` en `core/ui` y aplicarlo en todos los menús contextuales. |
| **Olor** | Media | `DragonScreen.kt:1289-1360`, `RockolaScreen.kt:464-540`, `MainActivity.kt:658-698` | Diálogos implementados con `AlertDialog` estándar de Material 3 mezclados dentro de pantallas/Activity en vez de usar `CarpinchoDialogFrame` (`Dialogs.kt:139`) en archivos `*Dialogs.kt`. | Mover a archivos de diálogo de cada feature usando `CarpinchoDialogFrame` para coherencia visual y manejo de IME/scroll. |
| **Olor** | Baja | `YouTubeAuthActivity.kt:75-83` vs `YouTubeEmbedActivity.kt:277-285` | Configuración duplicada de `WebView` + `CookieManager` (`javaScriptEnabled`, `domStorageEnabled`, `databaseEnabled`, `mixedContentMode`, reemplazo `; wv`). | Extraer helper `WebViewDefaults.configurarParaYouTube(...)`. |

### 3.5 Manejo de errores, `!!` y logging

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Bug** | Alta | `MainActivity.kt:397, 557, 597` | 3 operadores `!!` sobre propiedades mutables/de `StateFlow`: `prog!!` (L397, L597) y `uiState.postPlaybackUrl!!` (L557). Aunque precedidos por `if`, si cambia la política o hay recomposición/estado intermedio pueden lanzar `NullPointerException`. | Reemplazar por `let` / smart-cast sobre `val` local. |
| **Riesgo** | Alta | `RockolaClient.kt:123, 133, 212, 274` | `esServidorRockolaValido` usa `runCatching { ... }.getOrDefault(false)` (traga `CancellationException` si la corrutina se cancela mientras hace `execute()`). `onMessage` traga errores de parseo WS en silencio. | Usar `runCatchingCancellable` (relanzando `CancellationException`) y loggear fallos de parseo WS. |
| **Riesgo** | Media | `PreferencesRepository.kt:62, 77, 122, 136` | `catch (_: Exception)` al decodificar JSON de `SharedPreferences` devuelve `null`/`emptyList()`/`emptyMap()`/`PlayerSettings()` sin dejar rastro. Si `servers_list` falla al parsear, el usuario pierde visualmente sus servidores (y si guarda uno nuevo, sobrescribe la lista). | Loggear error de deserialización, intentar respaldo/migración defensiva y evitar sobrescribir datos corruptos sin aviso. |
| **Olor** | Media | 125 bloques `catch`/`runCatching` en `app/src/main/java` y **0 llamadas a `Log.*`** | No existe logging estructurado en toda la app; errores de red en `iniciarDescarga`, `detenerDescarga`, `guardarHistorial`, `guardarProgreso`, `enviarComando`, `ThumbnailManager`, `MediaInspector` devuelven `Boolean`/`null` perdiendo código HTTP y causa raíz. | Introducir `CarpinchoLog` (wrapper liviano sobre `android.util.Log` + redacción automática de `user:pass@` y headers `Authorization`) y migrar clientes a `HttpResult`. |
| **Olor** | Baja | `LinksModels.kt:252, 289` | Bloques `catch (e) {}` vacíos en el JS inline del embed de YouTube. | Mantener mínimo o reportar errores inesperados del bridge si ayuda a diagnosticar embeds rotos. |

### 3.6 Estado, concurrencia y WebSocket de Rockola

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Riesgo** | Alta | `RockolaClient.kt:199-280`, `RockolaViewModel.kt:188-288` | **Sin reconexión automática del WebSocket:** ante pérdida breve de Wi-Fi (`onDesconectado`), solo marca `wsConectado = false, esLocalPlayer = false` y espera recarga manual. Además, cada callback de `WebSocketListener` lanza un `viewModelScope.launch` separado en paralelo, pudiendo procesar eventos fuera de orden (`onStateUpdate` antes que `onClaimResultado`). | Encolar eventos WS en un `Channel` / actor secuencial en `RockolaViewModel` y agregar reconexión exponencial acotada mientras la pestaña Rockola esté activa. |
| **Bug** | Media | `RockolaAudioEngine.kt:147-158` | `posicionSeg()` y `duracionSeg()` retornan `0.0` silenciosamente si `Looper.myLooper() != Looper.getMainLooper()`, acoplando el ticker a que `viewModelScope` use `Dispatchers.Main`. | Documentar contrato de hilo o mantener posición cacheada/atómica actualizada en main thread para evitar lecturas en `0.0`. |
| **Riesgo** | Media | `DragonViewModel.kt:171-172`, `LinksViewModel.kt:137-138` | `cargarDatos` usa `viewModelScope.async` en lugar de `coroutineScope { async ... }`; si se cancela el padre o falla un hijo, la supervisión queda ligada al scope raíz en vez de estructurarse en la llamada. | Envolver con `coroutineScope { ... }`. |
| **Riesgo** | Media | `DragonViewModel.kt:372-414`, `LinksViewModel.kt:346-471`, `BrowserViewModel.kt:653-680` | Operaciones de mutación (`iniciarDescarga`, `confirmarBorrado`, `actualizarDatosLink`) lanzan `viewModelScope.launch` sin `Job` de guarda ni estado `procesando` en UI: doble pulsación en TV puede disparar dos DELETE o dos descargas concurrentes. | Agregar guarda anti-doble disparo por operación o estado `ocupado` en `UiState`. |
| **Olor** | Baja | `YouTubeEmbedActivity.kt:135` | Usa `CoroutineScope(SupervisorJob() + Dispatchers.IO)` manual cancelado en `onDestroy` en lugar de `lifecycleScope`. | Migrar a `lifecycleScope`. |
| **Olor** | Media | `PlayerActivity.kt` (25), `ExoPlayerActivity.kt` (19), `YouTubeEmbedActivity.kt` (16), `MainActivity.kt` (11), `ServerDialogs.kt` (13), `PlayerDialogs.kt` (12) | 138 `mutable*StateOf` repartidos en Activities y diálogos; los 4 ViewModels sí exponen `StateFlow<*UiState>` inmutable. | Consolidar estado de sesión/diálogos en holders de estado por pantalla/reproductor (`PlayerUiState`). |

### 3.7 Persistencia entre procesos (`:player`)

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Bug** | Alta | `MainActivity.kt:88, 101-117` | `PlayerActivity` y `ExoPlayerActivity` corren en `:player` (`AndroidManifest.xml:63, 71`) y devuelven el resultado vía `setResult` (`PlaybackResultContract`), **no** escriben `SharedPreferences` desde `:player` (lo cual es bueno). Sin embargo, `MainActivity` guarda `reproduccionDesdeDragon` en un `var` en memoria sin `onSaveInstanceState`. Si el sistema mata `MainActivity` en TV con poca RAM mientras `:player` reproduce, al volver `reproduccionDesdeDragon` es `false` y el progreso de Dragon termina guardado en Dufs. | Codificar el origen (`DUFS` vs `DRAGON`) y contexto mínimo en el propio contrato del `Intent` / `savedInstanceState` (o `ActivityResult` separado) y persistir `reproduccionPendiente` para Dragon/Links. |
| **Riesgo** | Media | `BrowserViewModel.kt:558-562, 581`, `DragonViewModel.kt:496-515`, `PreferencesRepository.kt:43` | Si `:player` crashea o el usuario fuerza cierre antes de `cerrarReproductor()`, se pierde el progreso porque `:player` no envía actualizaciones periódicas al proceso principal (solo `BrowserViewModel` guarda `KEY_PENDING_PLAYBACK` sin posición). Además, `SharedPreferences` `MODE_PRIVATE` usa `.apply()` asíncrono y bloquearía corrupción si en el futuro se accediera desde `:player`. | Mantener la escritura de disco **exclusivamente en el proceso principal** (migrando a Jetpack DataStore con migración automática desde `SharedPreferences`, previa confirmación con el usuario) y opcionalmente emitir `ResultReceiver` / `Messenger` o broadcast interno con throttling cada ~10s desde `:player`. |

### 3.8 Seguridad y manejo de datos

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Riesgo** | Alta | `PreferencesRepository.kt:43, 84`, `Models.kt:21-31` | `usuario` y `password` de `ServidorConfig` se serializan en **texto plano** dentro de `carpincho_plaympv_prefs.xml`. | Separar credenciales del JSON público y almacenarlas cifradas con Android Keystore (AES-GCM sobre clave en `AndroidKeyStore`, evitando `EncryptedSharedPreferences` que está deprecado en Jetpack Security 1.1+). |
| **Riesgo** | Alta | `AndroidManifest.xml:39` | `android:allowBackup="true"` sin `dataExtractionRules` ni `fullBackupContent`: habilita respaldo en la nube / `adb backup` de credenciales en texto plano. | Cambiar a `android:allowBackup="false"` (o configurar `dataExtractionRules` / `fullBackupContent` excluyendo preferencias sensibles). |
| **Riesgo** | Media | `AndroidManifest.xml:45` | `android:usesCleartextTraffic="true"` aplicado globalmente a toda la app (incluyendo `WebView` de YouTube si cargara subrecursos HTTP). | Definir `network_security_config.xml` restringiendo `cleartextTrafficPermitted="false"` en base y habilitándolo solo donde corresponda (nota técnica: Android `domain-config` no soporta wildcards `*.local` ni rangos CIDR; para LAN arbitraria/IPs dinámicas hay que evaluar declarar política explícita documentada o acotar `YouTubeAuthActivity`/`YouTubeEmbedActivity` a HTTPS estricto). |
| **Riesgo** | Media | `MpvLauncher.kt:92, 105, 118, 216` | Para `libmpv` y apps externas se inyecta `http://user:pass@host/...` en extras del `Intent` y en `Uri` del `ACTION_VIEW`/`createChooser`. Queda expuesto en `dumpsys` y en cualquier app receptora. (Nota: `ExoPlayerActivity` ya usa `EXTRA_AUTH_HEADER` separado, salvo si la URL inicial ya traía auth). | Para `libmpv`, pasar `http-header-fields` (`Authorization: Basic ...`) mediante propiedad/opción de MPV sin embeber credenciales en la URL ni en extras de cola; para app externa mantener solo si es estrictamente necesario y redactar en logs/UI. |

### 3.9 Build, release y repositorio

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Olor** | Media | `app/build.gradle.kts:79`, `app/proguard-rules.pro` | `isMinifyEnabled = false` en `release`, aunque ya existen reglas base en `proguard-rules.pro`. | Evaluar activar `isMinifyEnabled = true` + `isShrinkResources = true` en `release` tras validar R8 con `libmpv` JNI, Media3 y `kotlinx.serialization`. |
| **Olor** | Media | `app/build.gradle.kts:108-134`, `build.gradle.kts:1-9` | Versiones hardcodeadas sin `gradle/libs.versions.toml`; 11 dependencias con versiones nuevas disponibles. | Migrar a Version Catalog (`gradle/libs.versions.toml`). |
| **Olor** | Baja | `app/build.gradle.kts:52-54` | `targetSdk = 35` con `compileSdk = 36`, `versionCode = 1` fijo, sin carpeta `.github/workflows/`. | Subir `targetSdk` a 36 cuando corresponda validar permisos/edge-to-edge, parametrizar `versionCode` y agregar pipeline CI (Fase 4). |
| **Confirmado OK** | — | `PlayMPV/.gitignore`, `local.properties`, `keystore.properties` | Ambos archivos están listados en `PlayMPV/.gitignore:1-2` y `git ls-files` confirma que **no** están versionados en Git. | Mantener así y revisar antes de generar zips o releases. |

### 3.10 Documentación desactualizada

| Tipo | Sev. | Ubicación | Evidencia verificada | Propuesta |
|---|---|---|---|---|
| **Olor** | Media | `PlayMPV/README.md:1-158` | Sigue titulado `# El Cine del Carpincho (PlayMPV)` y documenta únicamente Dufs + `BrowserViewModel`; omite por completo **Dragon**, **Rockola**, **Links**, **YouTube** (`YouTubeEmbedActivity`/`YouTubeAuthActivity`), `CarpinchoNetwork`, `ServiceDiscoveryHelper` y cómo correr análisis/e2e. También hay restos `"CineCarpinchoPlayer"` / `"El Cine del Carpincho"` en `PlayerActivity.kt:225`, `ExoPlayerActivity.kt:203`, `proguard-rules.pro:1`. | Reescribir `README.md` y `docs/DECISIONES.md` en Fase 5 reflejando los 4 módulos y la arquitectura resultante. |

---

## 4. Decisiones arquitectónicas propuestas

1. **Inyección de dependencias (`AppContainer` manual vs Hilt/Koin):**
   - **Recomendación: `AppContainer` manual** (en `core/di` o raíz de la app).
   - **Justificación:** La app tiene 1 solo módulo `:app`, 4 ViewModels con 1–5 dependencias cada uno, 1 repositorio de preferencias y 4 clientes HTTP stateless/ligeros. Agregar Hilt (KSP/kapt + plugin + anotaciones) o Koin sumaría tiempo de compilación, fricción en `:player` multi-proceso y complejidad innecesaria. Un `AppContainer` con interfaces (`DufsApi`, `DragonApi`, `RockolaApi`, `LinksApi`, `AppPreferences`) ya permite inyectar fakes tanto en unit tests como en `androidTest` sin magia en tiempo de compilación.
2. **Persistencia y seguridad (`SharedPreferences` → DataStore + Keystore):**
   - Mantener persistencia **solo en el proceso principal**. `:player` comunica posición/duración/errores por `ActivityResult` (y opcionalmente un `ResultReceiver` / `Messenger` periódico para sobrevivir crashes de `:player`).
   - Migrar preferencias a **Jetpack DataStore (Preferences)** con migración automática de `carpincho_plaympv_prefs` + cifrado de credenciales con **Android Keystore (AES-GCM)**. *(Requiere confirmación del usuario antes de ejecutar en Fase 2 por impactar datos existentes).*
3. **Contrato único de red (`HttpResult<T>`):**
   - `sealed interface HttpResult<out T>` con variantes `Ok(val data: T)`, `Unauthorized(val code: Int)`, `NotFound`, `HttpError(val code: Int, val message: String?)`, `Timeout`, `Offline`, `Malformed(val cause: Throwable?)`, unificando reintentos (máx. 3 en `GET`/`HEAD` idempotentes) y mapeo único a mensajes de UI en español argentino.
4. **Política mínima de logging (`CarpinchoLog`):**
   - Wrapper liviano en `core/network` (o `core/common`) con tags por módulo (`Carpincho.Dufs`, `Carpincho.Dragon`, `Carpincho.Rockola`, `Carpincho.Links`, `Carpincho.Player`, `Carpincho.Storage`).
   - Prohibido loggear contraseñas, headers `Authorization` o URLs con `user:pass@`: sanitización automática antes de emitir `Log.w`/`Log.e` (en JVM tests puede inyectarse no-op).

---

## 5. Hoja de ruta verificada (Fases 1–5) y puntos a confirmar

- **Fase 1 (Limpieza segura):** eliminar los 10 imports muertos, `CarpinchoSearchField` (o conectarlo de una vez si conviene extraerlo limpio), `BrowserViewModel.limpiarMensajes()`, parámetro `nombre` en `MediaClassifier.mimeTypePara`, variable `i` en `SystemFontScanner`; resolver `NewApi`, `RestrictedApi` y `databaseEnabled` deprecado; extraer utilidades repetidas de red, UI de búsqueda/diálogos (`vioKeyDown`) y lógica compartida entre `PlayerActivity` y `ExoPlayerActivity`.
- **Fase 2 (Reestructuración):** migrar a paquetes por *feature*, dividir archivos > 400 líneas, introducir `AppContainer` y `HttpResult<T>` con política unificada de 3 reintentos, reforzar seguridad (`allowBackup=false`, Keystore, `http-header-fields` en `libmpv`) y corregir bugs de ciclo de vida (`reproduccionDesdeDragon` en `:player` ↔ `MainActivity`, WS Rockola).
- **Fase 3 (Edge cases):** tests unitarios para todos los bordes indicados (rutas especiales, 401/403/404/5xx/HTML, LRU, fallback Exo→libmpv, WS reconexión/evicción, payloads desconocidos, D-Pad sin trampas de foco).
- **Fase 4 (Pruebas E2E + CI):** `app/src/androidTest` + `MockWebServer` / fakes WS + fixtures ffmpeg < 1 MB + Gradle Managed Devices + GitHub Actions con umbral de cobertura piso ≥ 19 % subiendo progresivamente.
- **Fase 5 (Cierre):** `README.md`, `docs/DECISIONES.md` e informe final con comparativa antes/después y checklist manual.

### Puntos para confirmar con el usuario antes de cambiar comportamiento
1. **Migración a DataStore + cifrado Keystore de credenciales:** implica migrar `carpincho_plaympv_prefs` de usuarios existentes sin perder servidores ni historial, y decidir si las credenciales ya guardadas en texto plano se re-cifran al primer arranque.
2. **Deshabilitar `allowBackup` (`allowBackup=false`):** evita respaldos automáticos en la nube, lo cual cambia comportamiento al reinstalar/cambiar de TV (más seguro por credenciales).
3. **Política de `cleartextTraffic`:** dado que Dufs/Dragon/Rockola/Links corren en IP LAN arbitraria (no solo `.local`) y Android `network_security_config` no admite rangos CIDR ni `*.local`, ¿preferís mantener `cleartextTrafficPermitted="true"` solo en `<base-config>` restringiendo dominios conocidos (Google/YouTube) a HTTPS, o exigir opt-in por servidor?
4. **Reconexión automática del WebSocket de Rockola y fallback automático ExoPlayer → libmpv:** son cambios de comportamiento observable (hoy Rockola no reconecta solo y ExoPlayer solo muestra Toast invitando a usar libmpv).
