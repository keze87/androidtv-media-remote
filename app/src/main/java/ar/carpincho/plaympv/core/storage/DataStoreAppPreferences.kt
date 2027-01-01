/**
 * DataStoreAppPreferences.kt — Repositorio de preferencias y credenciales sobre Jetpack DataStore.
 *
 * Carga el snapshot de DataStore de forma 100% asíncrona en `Dispatchers.IO` (sin `runBlocking`
 * en el constructor), cifra credenciales con `CredentialVault`, conserva los blobs cifrados si
 * falla el descifrado/cifrado marcando el servidor para reingreso, y elimina el archivo legacy
 * `carpincho_plaympv_prefs` sin migración.
 *
 * Uso: instanciar vía `DataStoreAppPreferences.create(context)` desde `AppContainer`.
 */
package ar.carpincho.plaympv.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ar.carpincho.plaympv.core.media.LastState
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.SERVIDORES_DEFAULT
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.CarpinchoLog
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.util.concurrent.ConcurrentHashMap

private val Context.carpinchoDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "carpincho_quincho_prefs",
)

class DataStoreAppPreferences(
    private val dataStore: DataStore<Preferences>,
    private val vault: CredentialVault,
    private val ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AppPreferences {
    private val json = CarpinchoNetwork.json
    private val lock = Any()
    private val writeChannel = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val initDeferred = CompletableDeferred<Unit>()
    private val inicializadoState = MutableStateFlow(false)

    // Conserva los blobs cifrados originales cuando falla decrypt/encrypt para nunca pisarlos con vacío
    private val blobsCifradosPorServidorId = ConcurrentHashMap<String, Pair<String?, String?>>()

    @Volatile
    private var snapshot: Preferences = emptyPreferences()

    companion object {
        private const val LEGACY_PREFS_NAME = "carpincho_plaympv_prefs"
        private val KEY_LAST_STATE = stringPreferencesKey("last_state")
        private val KEY_SERVERS = stringPreferencesKey("servers_list")
        private val KEY_FAILED_CREDENTIAL_BLOBS = stringPreferencesKey("failed_credential_blobs")
        private val KEY_LAST_SERVER_ID = stringPreferencesKey("last_server_id")
        private val KEY_SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        private val KEY_SORT_MODE = stringPreferencesKey("sort_mode")
        private val KEY_PENDING_PLAYBACK = stringPreferencesKey("pending_playback")
        private val KEY_PLAYER_SETTINGS = stringPreferencesKey("player_settings")
        private val KEY_VIDEO_PROGRESS = stringPreferencesKey("video_progress_map")
        private const val MAX_PROGRESS_ENTRIES = 200

        fun limpiarLegacySharedPrefs(context: Context) {
            try {
                context.applicationContext.deleteSharedPreferences(LEGACY_PREFS_NAME)
            } catch (e: Exception) {
                CarpinchoLog.w("DataStorePrefs", "No pude borrar SharedPreferences legacy", e)
            }
        }

        fun create(context: Context): DataStoreAppPreferences {
            val appCtx = context.applicationContext
            limpiarLegacySharedPrefs(appCtx)
            return DataStoreAppPreferences(
                dataStore = appCtx.carpinchoDataStore,
                vault = AndroidKeystoreCredentialVault(),
            )
        }
    }

    init {
        ioScope.launch {
            try {
                val initial = dataStore.data.first()
                synchronized(lock) {
                    if (snapshot.asMap().isEmpty()) {
                        snapshot = initial
                    } else {
                        val merged = initial.toMutablePreferences()
                        snapshot.asMap().forEach { (k, v) ->
                            @Suppress("UNCHECKED_CAST")
                            merged[k as Preferences.Key<Any>] = v
                        }
                        snapshot = merged.toPreferences()
                    }
                }
            } catch (e: Exception) {
                CarpinchoLog.e("DataStorePrefs", "Error leyendo snapshot inicial de DataStore", e)
            } finally {
                inicializadoState.value = true
                initDeferred.complete(Unit)
                CarpinchoLog.d(
                    "DataStorePrefs",
                    "DataStore inicializado: keys=${snapshot.asMap().size}, " +
                        "tieneServidores=${snapshot[KEY_SERVERS] != null}, " +
                        "tieneBackups=${snapshot[KEY_FAILED_CREDENTIAL_BLOBS] != null}",
                )
            }
            for (op in writeChannel) {
                op()
            }
        }
    }

    override fun estaInicializado(): Boolean = inicializadoState.value

    override suspend fun awaitInicializacion() {
        initDeferred.await()
    }

    private fun updateAsync(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        writeChannel.trySend {
            try {
                dataStore.edit { prefs ->
                    transform(prefs)
                }
            } catch (e: Exception) {
                CarpinchoLog.e("DataStorePrefs", "Error persistiendo preferencias", e)
            }
        }
    }

    internal fun flushForTesting() {
        val done = CompletableDeferred<Unit>()
        writeChannel.trySend {
            done.complete(Unit)
        }
        runBlocking {
            initDeferred.await()
            done.await()
            snapshot = dataStore.data.first()
        }
    }

    override fun cargarEstado(): LastState? {
        val raw = snapshot[KEY_LAST_STATE] ?: return null
        return try {
            json.decodeFromString<LastState>(raw)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun guardarEstado(estado: LastState) {
        val encoded = json.encodeToString(estado)
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_LAST_STATE] = encoded
            snapshot = mutable.toPreferences()
        }
        updateAsync { it[KEY_LAST_STATE] = encoded }
    }

    @Serializable
    private data class BlobsCifradosBackup(
        val usuario: String? = null,
        val password: String? = null,
    )

    private fun leerBackupsBlobs(prefs: Preferences = snapshot): MutableMap<String, BlobsCifradosBackup> {
        val raw = prefs[KEY_FAILED_CREDENTIAL_BLOBS] ?: return mutableMapOf()
        return try {
            json.decodeFromString<Map<String, BlobsCifradosBackup>>(raw).toMutableMap()
        } catch (_: IllegalArgumentException) {
            mutableMapOf()
        }
    }

    private fun actualizarBackupsBlobs(backups: Map<String, BlobsCifradosBackup>) {
        val encoded = if (backups.isEmpty()) null else json.encodeToString(backups)
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            if (encoded == null) mutable.remove(KEY_FAILED_CREDENTIAL_BLOBS) else mutable[KEY_FAILED_CREDENTIAL_BLOBS] = encoded
            snapshot = mutable.toPreferences()
        }
        updateAsync {
            if (encoded == null) it.remove(KEY_FAILED_CREDENTIAL_BLOBS) else it[KEY_FAILED_CREDENTIAL_BLOBS] = encoded
        }
    }

    override fun cargarServidores(): List<ServidorConfig> {
        val raw =
            snapshot[KEY_SERVERS] ?: run {
                CarpinchoLog.d(
                    "DataStorePrefs",
                    "cargarServidores: sin KEY_SERVERS en snapshot (inicializado=${inicializadoState.value})",
                )
                return SERVIDORES_DEFAULT
            }
        return try {
            val backups = leerBackupsBlobs()
            var backupsCambio = false
            val resultado =
                json.decodeFromString<List<ServidorConfig>>(raw).map { srv ->
                    val encUser = srv.usuario?.takeIf { it.isNotBlank() }
                    val encPass = srv.password?.takeIf { it.isNotEmpty() }

                    val userRes = encUser?.let { vault.decrypt(it) }
                    val passRes = encPass?.let { vault.decrypt(it) }

                    val falloDescifrado =
                        (userRes != null && userRes !is VaultResult.Ok) ||
                            (passRes != null && passRes !is VaultResult.Ok)

                    if (falloDescifrado) {
                        CarpinchoLog.w(
                            "DataStorePrefs",
                            "cargarServidores[${srv.id}/${srv.alias}]: fallo descifrado " +
                                "(user=${userRes?.javaClass?.simpleName}, pass=${passRes?.javaClass?.simpleName})",
                        )
                        blobsCifradosPorServidorId[srv.id] = encUser to encPass
                        val nuevoBackup = BlobsCifradosBackup(encUser, encPass)
                        if (backups[srv.id] != nuevoBackup) {
                            backups[srv.id] = nuevoBackup
                            backupsCambio = true
                        }
                        srv.copy(
                            usuario = null,
                            password = null,
                            requiereReingresarCredenciales = true,
                        )
                    } else {
                        CarpinchoLog.d(
                            "DataStorePrefs",
                            "cargarServidores[${srv.id}/${srv.alias}]: ok " +
                                "(tieneUser=${encUser != null}, tienePass=${encPass != null})",
                        )
                        blobsCifradosPorServidorId.remove(srv.id)
                        if (backups.remove(srv.id) != null) {
                            backupsCambio = true
                        }
                        srv.copy(
                            usuario = if (userRes is VaultResult.Ok) userRes.value else null,
                            password = if (passRes is VaultResult.Ok) passRes.value else null,
                            requiereReingresarCredenciales = false,
                        )
                    }
                }
            if (backupsCambio) {
                actualizarBackupsBlobs(backups)
            }
            CarpinchoLog.d(
                "DataStorePrefs",
                "cargarServidores: total=${resultado.size}, " +
                    "requierenReingreso=${resultado.count { it.requiereReingresarCredenciales }}",
            )
            resultado
        } catch (e: SerializationException) {
            CarpinchoLog.e("DataStorePrefs", "Error deserializando servidores", e)
            emptyList()
        } catch (e: IllegalArgumentException) {
            CarpinchoLog.e("DataStorePrefs", "Payload inválido de servidores", e)
            emptyList()
        }
    }

    override fun guardarServidores(lista: List<ServidorConfig>): Boolean {
        val backups = leerBackupsBlobs()
        val cifrados = mutableListOf<ServidorConfig>()
        val idsResueltos = mutableListOf<String>()

        for (srv in lista) {
            val blobPrevio =
                blobsCifradosPorServidorId[srv.id]
                    ?: backups[srv.id]?.let { it.usuario to it.password }
            val userInput = srv.usuario?.takeIf { it.isNotBlank() }
            val passInput = srv.password?.takeIf { it.isNotEmpty() }

            if (srv.requiereReingresarCredenciales && userInput == null && passInput == null && blobPrevio != null) {
                CarpinchoLog.d(
                    "DataStorePrefs",
                    "guardarServidores[${srv.id}/${srv.alias}]: preservando blob cifrado previo",
                )
                cifrados +=
                    srv.copy(
                        usuario = blobPrevio.first,
                        password = blobPrevio.second,
                    )
            } else {
                val userEnc =
                    if (userInput != null) {
                        when (val res = vault.encrypt(userInput)) {
                            is VaultResult.Ok -> res.value
                            else -> {
                                CarpinchoLog.e(
                                    "DataStorePrefs",
                                    "guardarServidores[${srv.id}/${srv.alias}]: fallo cifrando usuario (${res.javaClass.simpleName})",
                                )
                                return false
                            }
                        }
                    } else {
                        null
                    }
                val passEnc =
                    if (passInput != null) {
                        when (val res = vault.encrypt(passInput)) {
                            is VaultResult.Ok -> res.value
                            else -> {
                                CarpinchoLog.e(
                                    "DataStorePrefs",
                                    "guardarServidores[${srv.id}/${srv.alias}]: fallo cifrando clave (${res.javaClass.simpleName})",
                                )
                                return false
                            }
                        }
                    } else {
                        null
                    }
                idsResueltos += srv.id
                cifrados +=
                    srv.copy(
                        usuario = userEnc,
                        password = passEnc,
                        requiereReingresarCredenciales = false,
                    )
            }
        }

        val idsPresentes = lista.mapTo(mutableSetOf()) { it.id }
        idsResueltos.forEach { id ->
            blobsCifradosPorServidorId.remove(id)
            backups.remove(id)
        }
        blobsCifradosPorServidorId.keys.retainAll(idsPresentes)
        backups.keys.retainAll(idsPresentes)

        val encoded = json.encodeToString(cifrados)
        CarpinchoLog.d(
            "DataStorePrefs",
            "guardarServidores: guardados=${cifrados.size}, backups=${backups.size}, bytes=${encoded.length}",
        )
        val encodedBackups = if (backups.isEmpty()) null else json.encodeToString(backups)
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_SERVERS] = encoded
            if (encodedBackups == null) {
                mutable.remove(KEY_FAILED_CREDENTIAL_BLOBS)
            } else {
                mutable[KEY_FAILED_CREDENTIAL_BLOBS] = encodedBackups
            }
            snapshot = mutable.toPreferences()
        }
        updateAsync { prefs ->
            prefs[KEY_SERVERS] = encoded
            if (encodedBackups == null) {
                prefs.remove(KEY_FAILED_CREDENTIAL_BLOBS)
            } else {
                prefs[KEY_FAILED_CREDENTIAL_BLOBS] = encodedBackups
            }
        }
        return true
    }

    override fun cargarUltimoServidorId(): String? = snapshot[KEY_LAST_SERVER_ID]

    override fun guardarUltimoServidorId(id: String?) {
        val clean = id?.takeIf { it.isNotBlank() }
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            if (clean == null) mutable.remove(KEY_LAST_SERVER_ID) else mutable[KEY_LAST_SERVER_ID] = clean
            snapshot = mutable.toPreferences()
        }
        updateAsync {
            if (clean == null) it.remove(KEY_LAST_SERVER_ID) else it[KEY_LAST_SERVER_ID] = clean
        }
    }

    override fun mostrarOcultos(): Boolean = snapshot[KEY_SHOW_HIDDEN] ?: false

    override fun setMostrarOcultos(valor: Boolean) {
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_SHOW_HIDDEN] = valor
            snapshot = mutable.toPreferences()
        }
        updateAsync { it[KEY_SHOW_HIDDEN] = valor }
    }

    override fun modoOrdenDefault(): SortMode {
        val raw = snapshot[KEY_SORT_MODE] ?: SortMode.SIZE.name
        return SortMode.entries.firstOrNull { it.name == raw } ?: SortMode.SIZE
    }

    override fun setModoOrdenDefault(modo: SortMode) {
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_SORT_MODE] = modo.name
            snapshot = mutable.toPreferences()
        }
        updateAsync { it[KEY_SORT_MODE] = modo.name }
    }

    override fun cargarReproduccionPendiente(): String? = snapshot[KEY_PENDING_PLAYBACK]

    override fun guardarReproduccionPendiente(url: String?) {
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            if (url == null) mutable.remove(KEY_PENDING_PLAYBACK) else mutable[KEY_PENDING_PLAYBACK] = url
            snapshot = mutable.toPreferences()
        }
        updateAsync {
            if (url == null) it.remove(KEY_PENDING_PLAYBACK) else it[KEY_PENDING_PLAYBACK] = url
        }
    }

    override fun cargarPlayerSettings(): PlayerSettings {
        val raw = snapshot[KEY_PLAYER_SETTINGS] ?: return PlayerSettings()
        return try {
            json.decodeFromString<PlayerSettings>(raw).sanitized()
        } catch (_: SerializationException) {
            PlayerSettings()
        } catch (_: IllegalArgumentException) {
            PlayerSettings()
        }
    }

    override fun guardarPlayerSettings(settings: PlayerSettings) {
        val encoded = json.encodeToString(settings.sanitized())
        synchronized(lock) {
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_PLAYER_SETTINGS] = encoded
            snapshot = mutable.toPreferences()
        }
        updateAsync { it[KEY_PLAYER_SETTINGS] = encoded }
    }

    override fun cargarTodosProgresos(): Map<String, VideoProgress> {
        val raw = snapshot[KEY_VIDEO_PROGRESS] ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, VideoProgress>>(raw)
        } catch (_: SerializationException) {
            emptyMap()
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }

    override fun guardarProgresoVideo(
        urlLimpia: String,
        progreso: VideoProgress?,
    ) {
        val encoded: String
        synchronized(lock) {
            val mapa = cargarTodosProgresos().toMutableMap()
            if (progreso == null) {
                mapa.remove(urlLimpia)
            } else {
                mapa.remove(urlLimpia)
                mapa[urlLimpia] = progreso
                while (mapa.size > MAX_PROGRESS_ENTRIES) {
                    val primero = mapa.keys.firstOrNull() ?: break
                    mapa.remove(primero)
                }
            }
            encoded = json.encodeToString(mapa)
            val mutable = snapshot.toMutablePreferences()
            mutable[KEY_VIDEO_PROGRESS] = encoded
            snapshot = mutable.toPreferences()
            // La cola debe respetar el mismo orden que las mutaciones del snapshot.
            updateAsync { it[KEY_VIDEO_PROGRESS] = encoded }
        }
    }
}
