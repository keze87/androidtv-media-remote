/**
 * AppContainer.kt — Contenedor manual de dependencias para El Quincho del Carpincho.
 *
 * Centraliza la creación de clientes HTTP (`DufsApi`, `DragonApi`, `LinksApi`, `RockolaApi`),
 * el motor de audio de Rockola, el repositorio de preferencias y la `ViewModelProvider.Factory`
 * para mantener a `MainActivity` enfocada únicamente en navegación y lanzamiento de reproductores.
 *
 * Uso: instanciar `AppContainer(applicationContext)` en `MainActivity` y usar `viewModelFactory()`.
 */
package ar.carpincho.plaympv.core

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ar.carpincho.plaympv.core.discovery.ServiciosDisponibles
import ar.carpincho.plaympv.core.discovery.SuiteServiceProber
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.storage.AppPreferences
import ar.carpincho.plaympv.core.storage.DataStoreAppPreferences
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.archivos.DufsApi
import ar.carpincho.plaympv.feature.archivos.OkHttpDufsClient
import ar.carpincho.plaympv.feature.dragon.DragonApi
import ar.carpincho.plaympv.feature.dragon.DragonViewModel
import ar.carpincho.plaympv.feature.dragon.OkHttpDragonClient
import ar.carpincho.plaympv.feature.links.LinksApi
import ar.carpincho.plaympv.feature.links.LinksViewModel
import ar.carpincho.plaympv.feature.links.OkHttpLinksClient
import ar.carpincho.plaympv.feature.rockola.ExoRockolaAudioEngine
import ar.carpincho.plaympv.feature.rockola.OkHttpRockolaClient
import ar.carpincho.plaympv.feature.rockola.RockolaApi
import ar.carpincho.plaympv.feature.rockola.RockolaPlaybackEngine
import ar.carpincho.plaympv.feature.rockola.RockolaViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class AppContainer(
    context: Context,
) {
    private val appContext: Context = context.applicationContext

    val dufsClient: DufsApi by lazy { OkHttpDufsClient() }
    val linksClient: LinksApi by lazy { OkHttpLinksClient() }
    val dragonClient: DragonApi by lazy { OkHttpDragonClient() }
    val rockolaClient: RockolaApi by lazy { OkHttpRockolaClient() }
    val rockolaAudioEngine: RockolaPlaybackEngine by lazy { ExoRockolaAudioEngine(appContext) }
    val prefsRepo: AppPreferences by lazy { DataStoreAppPreferences.create(appContext) }
    val thumbnailManager: ThumbnailManager by lazy { ThumbnailManager(appContext) }
    val mediaInspector: MediaInspector by lazy { MediaInspector(appContext) }

    val suiteServiceProber: SuiteServiceProber by lazy {
        SuiteServiceProber { host, alias, servidor ->
            if (host.isNullOrBlank()) {
                ServiciosDisponibles()
            } else {
                val sondaConfig =
                    listOf(
                        ServidorConfig(
                            id = "active",
                            alias = alias,
                            host = host,
                            puertoLinks = servidor?.puertoLinks ?: 17292,
                            puertoDragon = servidor?.puertoDragon ?: 17296,
                            puertoRockola = servidor?.puertoRockola ?: 17290,
                        ),
                    )
                val (linksOut, dragonOut, rockolaOut) =
                    coroutineScope {
                        val linksDef = async { linksClient.buscarServidorActivo(sondaConfig, null) }
                        val dragonDef = async { dragonClient.buscarServidorActivo(sondaConfig, null) }
                        val rockolaDef = async { rockolaClient.buscarServidorActivo(sondaConfig, null) }
                        Triple(linksDef.await(), dragonDef.await(), rockolaDef.await())
                    }
                val linksOk = linksOut as? ServiceConnectionOutcome.Success
                val dragonOk = dragonOut as? ServiceConnectionOutcome.Success
                val rockolaOk = rockolaOut as? ServiceConnectionOutcome.Success
                ServiciosDisponibles(
                    linksApiBase = linksOk?.apiBaseUrl,
                    dragonApiBase = dragonOk?.apiBaseUrl,
                    rockolaApiBase = rockolaOk?.apiBaseUrl,
                    aliasSugerido = linksOk?.serverAlias ?: dragonOk?.serverAlias ?: rockolaOk?.serverAlias,
                )
            }
        }
    }

    fun viewModelFactory(): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                when {
                    modelClass.isAssignableFrom(BrowserViewModel::class.java) ->
                        BrowserViewModel(
                            dufsApi = dufsClient,
                            prefs = prefsRepo,
                            suiteDiscovery = suiteServiceProber,
                            onPurgarMiniaturas = thumbnailManager::purgarPorHosts,
                        ) as T
                    modelClass.isAssignableFrom(DragonViewModel::class.java) -> DragonViewModel(dragonClient) as T
                    modelClass.isAssignableFrom(LinksViewModel::class.java) -> LinksViewModel(linksClient) as T
                    modelClass.isAssignableFrom(RockolaViewModel::class.java) ->
                        RockolaViewModel(rockolaClient, rockolaAudioEngine) as T
                    else -> throw IllegalArgumentException("ViewModel desconocido: $modelClass")
                }
        }
}
