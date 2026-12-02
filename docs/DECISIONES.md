# Decisiones de Arquitectura (`PlayMPV`)

Este documento registra las decisiones técnicas vigentes de **El Quincho del Carpincho**.

## 1. Contenedor manual (`AppContainer`) en lugar de Hilt o Koin
- **Decisión:** Se centralizó la creación de dependencias y `ViewModelProvider.Factory` en `core/AppContainer.kt` sin agregar Hilt ni Koin.
- **Justificación:** La app tiene 4 ViewModels, 4 clientes HTTP sin estado y 1 repositorio de preferencias. Un contenedor manual explícito evita generación de código (`kapt`/`ksp`), mantiene compilaciones rápidas y permite inyectar fakes directamente en tests JVM y `androidTest`.

## 2. Jetpack DataStore + Android Keystore sin `runBlocking`, aislamiento de `:player` y sin migración legacy
- **Decisión:** Se reemplazó `SharedPreferences` (`SharedPreferencesRepository` eliminado) por `DataStoreAppPreferences` respaldado por `CredentialVault` (`AndroidKeystoreCredentialVault` con AES/GCM/NoPadding y resultado tipado `VaultResult`), borrando `carpincho_plaympv_prefs` sin migrar datos previos. `CarpinchoApplication.onCreate()` solo inicializa `AppContainer` y precarga `DataStore` en el proceso principal (`esProcesoPrincipal`), sin tocar DataStore ni Keystore desde `:player`.
- **Justificación:** `SharedPreferences` no es seguro ante escrituras concurrentes y guardaba claves en texto plano. `DataStoreAppPreferences` hidrata su snapshot asíncronamente en `Dispatchers.IO` (sin `runBlocking` en el hilo principal), serializa escrituras FIFO mediante `Channel`, persiste los blobs cifrados en una clave separada (`failed_credential_blobs`) si falla el descifrado para no perderlos entre reinicios del proceso, y devuelve error visible a la UI si falla `encrypt` al guardar nuevas credenciales.

## 3. Contrato único `HttpResult<T>`, `ServiceConnectionOutcome` y política de 3 reintentos
- **Decisión:** Todas las operaciones REST de `DufsApi`, `DragonApi`, `LinksApi` y `RockolaApi` (`obtenerDirectorio`, `borrarArchivo`, `obtenerEstado`, `resolverUrlDufs`, `iniciarDescarga`, `detenerDescarga`, `guardarHistorial`, `obtenerLinks`, `obtenerProgresos`, `guardarProgreso`, `borrarLink`, `refrescarLink`, `obtenerBiblioteca`, `obtenerLetra`, `enviarComando`) usan `HttpResult<out T>` (`Ok`, `Unauthorized`, `NotFound`, `HttpError`, `Timeout`, `Offline`, `Malformed`) con `toUserMessage()` y `CarpinchoNetwork.executeWithRetry` (hasta 3 intentos ante fallos transitorios, propagando `CancellationException`). Además, el descubrimiento de Dr@gón, Links y Rockola unifica su resultado en `ServiceConnectionOutcome` (`Success` / `Failed`) y `CarpinchoNetwork.checkHealth`.
- **Justificación:** Elimina `Boolean`/`null` ambiguos, evita duplicar jerarquías de conexión por módulo, centraliza la redacción de secretos en `CarpinchoLog` y muestra errores claros en la UI.

## 4. `network_security_config.xml`, `http-header-fields` y validación LAN en OkHttp
- **Decisión:** Se desactivó `allowBackup` (`false`), se exigió HTTPS en dominios externos (YouTube/Google) manteniendo `cleartextTrafficPermitted="true"` en `base-config` (limitación de Android XML que no soporta rangos CIDR), se implementó `CarpinchoNetwork.esHostPrivadoOLocal(host)` (con soporte IPv4 RFC 1918, loopback `::1`, link-local `fe80::/10`, ULA `fc00::/7` y `.local`/`.lan`) conectado a un `Interceptor` en `CarpinchoNetwork.sharedClient` (`validarCleartextPermitido`) que bloquea HTTP cleartext hacia hosts públicos, y se migró `MpvLauncher` para enviar `Authorization` por `http-header-fields` en `libmpv`.
- **Justificación:** Los servidores domésticos corren en IPs LAN privadas sin TLS, mientras que el tráfico externo nunca debe degradarse a HTTP ni las credenciales deben viajar en URLs.

## 5. Calidad estricta en CI, R8 en release y Gradle 9.8.0 + Toolchain 21
- **Decisión:** Se activó `isMinifyEnabled = true` e `isShrinkResources = true` en `release` con reglas ProGuard/R8 para `kotlinx.serialization`, `libmpv`, `Media3` y `DataStore`; se quitó `ignoreFailures` de `ktlint` y `detekt`; se agregó `koverVerify` (piso 23 % de líneas) y job `e2e-emulator` en GitHub Actions.
- **Justificación:** Asegura tamaño y ofuscación en release sin regresiones y evita que el CI ignore violaciones de estilo, complejidad o cobertura.

## 6. Aislamiento de features (`SuiteServiceProber`) y orden FIFO en WebSocket de Rockola
- **Decisión:** `BrowserViewModel` (`feature/archivos`) consulta servicios hermanos mediante la interfaz `SuiteServiceProber` (`core/discovery`) implementada en `AppContainer`, sin importar clientes de `dragon`, `links` ni `rockola`. En `RockolaViewModel`, todos los callbacks de `RockolaWsListener` se encolan en un `Channel` secuencial con token de generación (`wsSessionGen`) para descartar eventos tardíos de sesiones reemplazadas.
- **Justificación:** Mantiene cada *feature* aislado y evita condiciones de carrera o reconexiones fantasmas ante caídas de red en Android TV.
