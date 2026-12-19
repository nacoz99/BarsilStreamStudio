package id.barsil.streamstudio.ui.preview

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.service.WebWidget
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Widget untuk pratinjau (saat belum siaran). Hidup di tingkat aplikasi, bukan di layar pratinjau,
 * supaya alert dan mediashare tidak terputus ketika pindah tab.
 */
object PreviewWidgets {
    val frames = MutableStateFlow<Map<String, Bitmap>>(emptyMap())

    /** Jumlah layar pratinjau yang sedang terlihat. 0 = tidak ada yang melihat, widget tidak perlu digambar. */
    val viewers = MutableStateFlow(0)
    fun attach() { viewers.value += 1 }
    fun detach() { viewers.value = (viewers.value - 1).coerceAtLeast(0) }

    fun key(s: Source, url: String, portrait: Boolean): String {
        val (w, h) = widgetPageSize(s, portrait)
        return "${s.id}|$url|$w|$h|${s.muted}"
    }
}

/** Dipasang sekali di akar aplikasi: menjalankan widget yang tampil di scene aktif. */
@Composable
fun PreviewWidgetHost() {
    val ctx = LocalContext.current
    val sceneRepo = remember { SceneRepository(ctx.applicationContext) }
    val scenes by AppCache.scenes.collectAsStateWithLifecycle()
    val cfg by AppCache.settings.collectAsStateWithLifecycle()
    val stream by StreamStateHolder.state.collectAsState()
    // Saat siaran, widget dijalankan oleh layanan siaran; yang di sini ditutup agar suaranya tidak dobel.
    val overlayOn by id.barsil.streamstudio.service.OverlayModeService.running.collectAsState()
    val frameOn by id.barsil.streamstudio.FrameActivity.running.collectAsState()
    val watching by PreviewWidgets.viewers.collectAsState()
    val busy = overlayOn || frameOn || stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR

    val portrait = cfg?.portrait == true
    val active = scenes?.let { s -> s.scenes.first { it.id == s.activeId } }
    val wanted = if (busy || cfg == null || active == null) emptyMap() else
        active.sources.filter { it.visible && !it.smooth && it.type == SourceType.BROWSER }.mapNotNull { s ->
            normalizeWidgetUrl(s.uri)?.let { url -> PreviewWidgets.key(s, url, portrait) to (s to url) }
        }.toMap()

    val running = remember { mutableMapOf<String, WebWidget>() }
    LaunchedEffect(wanted.keys.toSet()) {
        running.keys.filter { it !in wanted }.forEach { running.remove(it)?.destroy() }
        PreviewWidgets.frames.value = PreviewWidgets.frames.value.filterKeys { it in wanted }
        wanted.forEach { (key, pair) ->
            if (key in running) return@forEach
            val (s, url) = pair
            val (pageW, pageH) = widgetPageSize(s, portrait)
            val fit = minOf(1f, 720f / maxOf(pageW, pageH))
            val widget = WebWidget(ctx, url, (pageW * fit).toInt().coerceAtLeast(32), (pageH * fit).toInt().coerceAtLeast(32),
                pageW, pageH, s.name, sound = !s.muted, tracked = false)
            widget.paused = PreviewWidgets.viewers.value == 0
            widget.onFrame = { PreviewWidgets.frames.value = PreviewWidgets.frames.value + (key to it) }
            running[key] = widget
        }
    }
    // Tidak ada pratinjau yang terlihat (tab Audio, Settings, atau aplikasi di latar): berhenti menggambar.
    LaunchedEffect(watching) { running.values.forEach { it.paused = watching == 0 } }
    DisposableEffect(Unit) {
        onDispose {
            running.values.forEach { it.destroy() }
            running.clear()
            PreviewWidgets.frames.value = emptyMap()
        }
    }
}
