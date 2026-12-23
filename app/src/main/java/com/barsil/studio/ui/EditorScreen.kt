package com.barsil.studio.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.barsil.studio.media.videoClip
import com.barsil.studio.project.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun EditorScreen(project: Project, onChange: (Project) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var clips by remember {
        mutableStateOf(project.clips.ifEmpty {
            runCatching { listOf(videoClip(context, Uri.parse(project.uri))) }.getOrDefault(emptyList())
        })
    }
    var undo by remember { mutableStateOf(listOf<List<Clip>>()) }
    var redo by remember { mutableStateOf(listOf<List<Clip>>()) }
    var position by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var userScroll by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(60f) } // dp per detik
    val player = remember { ExoPlayer.Builder(context).build() }
    val total = clips.sumOf { it.lengthMs }

    fun save(new: List<Clip>) {
        clips = new
        onChange(project.copy(clips = new, editedAt = System.currentTimeMillis()))
    }
    fun edit(new: List<Clip>) {
        if (new == clips) {
            Toast.makeText(context, "Geser garis putih ke posisi lain di klip", Toast.LENGTH_SHORT).show()
            return
        }
        player.pause(); undo = (undo + listOf(clips)).takeLast(50); redo = emptyList(); save(new)
    }
    fun seek(ms: Long) {
        position = ms.coerceIn(0, clips.sumOf { it.lengthMs })
        val (i, at) = clips.locate(position)
        player.seekTo(i, at)
    }

    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LaunchedEffect(clips) {
        player.setMediaItems(clips.map {
            MediaItem.Builder().setUri(it.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(it.startMs).setEndPositionMs(it.endMs).build()
            ).build()
        })
        player.prepare()
        seek(position)
    }
    LaunchedEffect(player) {
        while (true) {
            playing = player.isPlaying
            if (playing && !userScroll) position = clips.startOf(player.currentMediaItemIndex) + player.currentPosition
            delay(30)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { videoClip(context, uri) }
            .onSuccess { edit(clips + it) }
            .onFailure { Toast.makeText(context, "Video gagal ditambahkan", Toast.LENGTH_LONG).show() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Kembali") }
            Spacer(Modifier.weight(1f))
            TextButton({ player.pause(); redo = redo + listOf(clips); save(undo.last()); undo = undo.dropLast(1) },
                enabled = undo.isNotEmpty()) { Text("Undo") }
            TextButton({ player.pause(); undo = undo + listOf(clips); save(redo.last()); redo = redo.dropLast(1) },
                enabled = redo.isNotEmpty()) { Text("Redo") }
        }
        AndroidView({ PlayerView(it).apply { this.player = player; useController = false } },
            Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            TextButton({ player.pause(); seek(position - 33) }) { Text("-1 frame") }
            Button({
                if (playing) player.pause() else {
                    if (player.playbackState == Player.STATE_ENDED) seek(0)
                    player.play()
                }
            }) { Text(if (playing) "Jeda" else "Putar") }
            TextButton({ player.pause(); seek(position + 33) }) { Text("+1 frame") }
        }
        Text("${time(position)} / ${time(total)}", Modifier.align(Alignment.CenterHorizontally))

        val scroll = rememberScrollState()
        val dragged by scroll.interactionSource.collectIsDraggedAsState()
        val pxPerMs = LocalDensity.current.density * zoom / 1000f
        LaunchedEffect(dragged) { if (dragged) { userScroll = true; player.pause() } }
        LaunchedEffect(scroll.value, userScroll) { if (userScroll) seek((scroll.value / pxPerMs).toLong()) }
        LaunchedEffect(userScroll, dragged, scroll.isScrollInProgress) {
            if (userScroll && !dragged && !scroll.isScrollInProgress) { delay(100); userScroll = false }
        }
        LaunchedEffect(position, zoom, userScroll, scroll.maxValue) {
            if (!userScroll) scroll.scrollTo((position * pxPerMs).toInt())
        }
        val active = clips.locate(position).first
        BoxWithConstraints(Modifier.fillMaxWidth().height(72.dp)) {
            val half = maxWidth / 2
            Row(Modifier.horizontalScroll(scroll).padding(vertical = 8.dp)) {
                Spacer(Modifier.width(half))
                clips.forEachIndexed { i, c ->
                    ClipStrip(c, (c.lengthMs / 1000f * zoom).dp, i == active)
                }
                Spacer(Modifier.width(half))
            }
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Color.White))
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            val some = clips.isNotEmpty()
            TextButton({ edit(clips.split(position)) }, enabled = some) { Text("Split") }
            TextButton({
                val start = clips.startOf(active)
                val new = clips.trimStart(position)
                edit(new); position = start
            }, enabled = some) { Text("Mulai di sini") }
            TextButton({ edit(clips.trimEnd(position)) }, enabled = some) { Text("Akhiri di sini") }
            TextButton({ edit(clips.filterIndexed { i, _ -> i != active }) }, enabled = clips.size > 1) { Text("Hapus") }
            TextButton({ edit(clips.take(active + 1) + clips.drop(active)) }, enabled = some) { Text("Duplikat") }
            TextButton({ picker.launch(arrayOf("video/*")) }) { Text("Tambah video") }
            TextButton({ zoom = (zoom * 1.5f).coerceAtMost(300f) }) { Text("Zoom +") }
            TextButton({ zoom = (zoom / 1.5f).coerceAtLeast(8f) }) { Text("Zoom −") }
        }
    }
}

@Composable
private fun ClipStrip(clip: Clip, width: androidx.compose.ui.unit.Dp, active: Boolean) {
    val context = LocalContext.current
    val count = (width.value / 56).toInt().coerceIn(1, 20)
    val frames by produceState(emptyList<Bitmap?>(), clip, count) {
        value = withContext(Dispatchers.IO) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, Uri.parse(clip.uri))
                List(count) { i ->
                    val at = clip.startMs + clip.lengthMs * i / count
                    r.getScaledFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 112, 112)
                }
            } catch (e: Exception) { emptyList() } finally { r.release() }
        }
    }
    Row(Modifier.width(width).fillMaxHeight().background(Color(0xFF2C2C2E))
        .border(if (active) 2.dp else 1.dp, if (active) Color.White else Color.Black)) {
        frames.forEach { f ->
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (f != null) Image(f.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

private fun time(ms: Long) = String.format(Locale.US, "%02d:%04.1f", ms / 60000, ms % 60000 / 1000f)
