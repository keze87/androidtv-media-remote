/**
 * MainModalState.kt — Estado `rememberSaveable` de navegación y modales de `MainActivity`.
 *
 * Centraliza la pestaña activa y los diálogos modales de reanudación, menú contextual y
 * selección de reproductor para que sobrevivan a rotaciones o recreación del proceso.
 */
package ar.carpincho.plaympv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.feature.dragon.DragonFileItem
import ar.carpincho.plaympv.feature.dragon.DragonTorrentItem
import ar.carpincho.plaympv.feature.links.LinkItem
import kotlinx.serialization.encodeToString

@Stable
internal class MainModalState(
    initialTab: AppTab = AppTab.DUFS,
) {
    var tabActiva by mutableStateOf(initialTab)
    var itemParaReanudar by mutableStateOf<Pair<BrowserItem, VideoProgress>?>(null)
    var linkParaReanudar by mutableStateOf<Pair<LinkItem, Long>?>(null)
    var linkParaMenuContextual by mutableStateOf<LinkItem?>(null)
    var linkParaDefinirPosicion by mutableStateOf<LinkItem?>(null)
    var itemParaElegirMotor by mutableStateOf<BrowserItem?>(null)
    var episodioParaReanudar by mutableStateOf<Pair<DragonTorrentItem, DragonFileItem>?>(null)
    var episodioParaMenuContextual by mutableStateOf<Pair<DragonTorrentItem, DragonFileItem>?>(null)
    var episodioParaElegirMotor by mutableStateOf<Pair<DragonTorrentItem, DragonFileItem>?>(null)
    var lanzandoReproduccion by mutableStateOf(false)
}

@Composable
internal fun rememberMainModalState(): MainModalState {
    val tabSaver =
        Saver<AppTab, String>(
            save = { it.name },
            restore = { raw -> AppTab.entries.firstOrNull { it.name == raw } ?: AppTab.DUFS },
        )
    var savedTab by rememberSaveable(stateSaver = tabSaver) { mutableStateOf(AppTab.DUFS) }
    var savedItemReanudar by rememberSaveable(stateSaver = jsonNullableSaver<Pair<BrowserItem, VideoProgress>>()) {
        mutableStateOf(null)
    }
    var savedLinkReanudar by rememberSaveable(stateSaver = jsonNullableSaver<Pair<LinkItem, Long>>()) {
        mutableStateOf(null)
    }
    var savedLinkMenu by rememberSaveable(stateSaver = jsonNullableSaver<LinkItem>()) { mutableStateOf(null) }
    var savedLinkPos by rememberSaveable(stateSaver = jsonNullableSaver<LinkItem>()) { mutableStateOf(null) }
    var savedItemMotor by rememberSaveable(stateSaver = jsonNullableSaver<BrowserItem>()) { mutableStateOf(null) }
    var savedEpReanudar by rememberSaveable(stateSaver = jsonNullableSaver<Pair<DragonTorrentItem, DragonFileItem>>()) {
        mutableStateOf(null)
    }
    var savedEpMenu by rememberSaveable(stateSaver = jsonNullableSaver<Pair<DragonTorrentItem, DragonFileItem>>()) {
        mutableStateOf(null)
    }
    var savedEpMotor by rememberSaveable(stateSaver = jsonNullableSaver<Pair<DragonTorrentItem, DragonFileItem>>()) {
        mutableStateOf(null)
    }
    return androidx.compose.runtime
        .remember {
            object : Any() {
                val state =
                    MainModalState(savedTab).apply {
                        itemParaReanudar = savedItemReanudar
                        linkParaReanudar = savedLinkReanudar
                        linkParaMenuContextual = savedLinkMenu
                        linkParaDefinirPosicion = savedLinkPos
                        itemParaElegirMotor = savedItemMotor
                        episodioParaReanudar = savedEpReanudar
                        episodioParaMenuContextual = savedEpMenu
                        episodioParaElegirMotor = savedEpMotor
                    }
            }.state
        }.also { st ->
            savedTab = st.tabActiva
            savedItemReanudar = st.itemParaReanudar
            savedLinkReanudar = st.linkParaReanudar
            savedLinkMenu = st.linkParaMenuContextual
            savedLinkPos = st.linkParaDefinirPosicion
            savedItemMotor = st.itemParaElegirMotor
            savedEpReanudar = st.episodioParaReanudar
            savedEpMenu = st.episodioParaMenuContextual
            savedEpMotor = st.episodioParaElegirMotor
        }
}

private inline fun <reified T> jsonNullableSaver(): Saver<T?, String> =
    Saver(
        save = { value -> if (value == null) "" else CarpinchoNetwork.json.encodeToString(value) },
        restore = { raw ->
            if (raw.isEmpty()) {
                null
            } else {
                runCatching { CarpinchoNetwork.json.decodeFromString<T>(raw) }.getOrNull()
            }
        },
    )
