package id.barsil.streamstudio.ui.song

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.*
import id.barsil.streamstudio.ui.LocalBarInset
import id.barsil.streamstudio.ui.theme.*
import kotlinx.coroutines.launch

private fun clock(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

/** Sampul lagu; ikon not bila belum ada atau gagal diunduh. */
@Composable
private fun Cover(url: String, size: Dp) {
    val bitmap by produceState(AvatarCache.peek(url), url) { value = if (url.isBlank()) null else AvatarCache.fetch(url) }
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(BarsilColors.PanelHigh), Alignment.Center) {
        val b = bitmap
        if (b == null) Icon(Icons.Default.MusicNote, null, tint = BarsilColors.Muted, modifier = Modifier.size(size / 2))
        else Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun NowPlaying(s: SongState, coverSize: Dp) {
    val item = s.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(item?.track?.cover.orEmpty(), coverSize)
        Column(Modifier.weight(1f)) {
            Text(item?.track?.title ?: tr("Belum ada lagu", "No song yet"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item?.track?.artist ?: tr("Penonton mengetik !play judul lagu", "Viewers type !play song title"),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (item == null) SongRequest.phaseLabel(s.phase) else "@${item.requester} · ${SongRequest.phaseLabel(s.phase)}",
                color = BarsilColors.Cyan, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    LinearProgressIndicator(progress = { if (s.durationMs > 0) (s.positionMs.toFloat() / s.durationMs).coerceIn(0f, 1f) else 0f },
        modifier = Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(clock(s.positionMs), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(clock(s.durationMs), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Controls(s: SongState) {
    val playing = s.phase == SongPhase.PLAYING || s.phase == SongPhase.LOADING
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton({ SongRequest.previous() }) { Icon(Icons.Default.SkipPrevious, tr("Sebelumnya", "Previous")) }
        FilledIconButton({ SongRequest.playPause() }) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, tr("Putar atau jeda", "Play or pause"))
        }
        IconButton({ SongRequest.next() }) { Icon(Icons.Default.SkipNext, tr("Berikutnya (skip)", "Next (skip)")) }
        IconButton({ SongRequest.stop() }) { Icon(Icons.Default.Stop, "Stop") }
    }
}

/** Lagu YouTube yang sedang diputar: sampul, judul, status, progres, dan menit:detik yang berjalan. */
@Composable
private fun YoutubeNow(coverSize: Dp) {
    val track by SongRequest.youtubeTrack.collectAsStateWithLifecycle()
    val pos by SongRequest.youtubePositionMs.collectAsStateWithLifecycle()
    val dur by SongRequest.youtubeDurationMs.collectAsStateWithLifecycle()
    val playing by SongRequest.youtubePlaying.collectAsStateWithLifecycle()
    val t = track
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(if (t == null) "" else "https://i.ytimg.com/vi/${t.id}/hqdefault.jpg", coverSize)
        Column(Modifier.weight(1f)) {
            Text(t?.title ?: tr("Belum ada lagu", "No song yet"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t?.channel ?: tr("Penonton mengetik !play judul lagu", "Viewers type !play song title"),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (t == null) tr("Menunggu request", "Waiting for requests") else if (playing) tr("Diputar", "Playing") else tr("Siap diputar", "Ready"),
                color = BarsilColors.Cyan, style = MaterialTheme.typography.labelMedium)
        }
    }
    LinearProgressIndicator(progress = { if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(clock(pos), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(clock(dur), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

/** Play/Pause dipegang pemutar YouTube sendiri (tombol di pemutarnya), jadi di sini hanya Sebelumnya, Berikutnya, Stop. */
@Composable
private fun YoutubeControls() {
    val track by SongRequest.youtubeTrack.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton({ SongRequest.previous() }) { Icon(Icons.Default.SkipPrevious, tr("Sebelumnya", "Previous")) }
        IconButton({ SongRequest.next() }, enabled = track != null) { Icon(Icons.Default.SkipNext, tr("Berikutnya (skip)", "Next (skip)")) }
        IconButton({ SongRequest.stop() }, enabled = track != null) { Icon(Icons.Default.Stop, "Stop") }
    }
}

/** Kartu ringkas di layar Studio. */
@Composable
fun SongStudioCard(onOpen: () -> Unit) {
    val set by SongRequest.settings.collectAsStateWithLifecycle()
    DockPanel("Song Request", action = { TextButton(onOpen) { Text(if (set.enabled) tr("ATUR", "MANAGE") else tr("BUKA", "OPEN")) } }) {
        if (!set.enabled) Box(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
            HintText(tr("Mati. Penonton bisa minta lagu lewat chat TikTok.", "Off. Let viewers request songs from TikTok chat."))
        } else if (set.source == "youtube") {
            val ytQueue by SongRequest.youtubeQueue.collectAsStateWithLifecycle()
            YoutubeNow(56.dp)
            YoutubeControls()
            Text(tr("Antrean: ${ytQueue.size}", "Queue: ${ytQueue.size}"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelMedium)
        } else {
            val s by SongRequest.state.collectAsStateWithLifecycle()
            NowPlaying(s, 56.dp)
            Controls(s)
            Text(tr("Antrean: ${s.queue.size}", "Queue: ${s.queue.size}"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Kenapa suara musik tidak (atau belum pasti) masuk siaran; null bila masuk. */
@Composable
private fun routeProblem(audio: AudioSettings?, spotify: Boolean): String? {
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val capture by AudioLevels.playback.collectAsStateWithLifecycle()
    val busy = stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR
    return when {
        Build.VERSION.SDK_INT < 29 -> tr("HP ini di bawah Android 10: suara lagu tidak bisa masuk siaran lewat aplikasi.",
            "This phone is below Android 10: song audio cannot be added to the stream by the app.")
        spotify && audio?.internalOn == false -> tr("Jalur \"Suara HP\" sedang MATI, jadi lagu Spotify tidak terdengar penonton.",
            "The \"Phone audio\" channel is OFF, so viewers will not hear Spotify.")
        !spotify && audio?.alertOn == false -> tr("Jalur \"Alert & Soundboard\" sedang MATI, jadi lagu tidak terdengar penonton.",
            "The \"Alerts & Soundboard\" channel is OFF, so viewers will not hear the song.")
        busy && !capture -> tr("Siaran ini dimulai tanpa izin tangkap suara. Stop lalu mulai lagi dan izinkan rekam layar.",
            "This stream started without audio capture permission. Stop, start again, and allow screen capture.")
        else -> null
    }
}

@Composable
fun SongRequestScreen(onBack: () -> Unit, onConnect: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val set by SongRequest.settings.collectAsStateWithLifecycle()
    val s by SongRequest.state.collectAsStateWithLifecycle()
    val audio by AppCache.audio.collectAsStateWithLifecycle()
    val chat by AppCache.chat.collectAsStateWithLifecycle()
    val scenes by AppCache.scenes.collectAsStateWithLifecycle()
    val connected by TikTokChatHub.activeFlow.collectAsStateWithLifecycle()
    val chatStatus by TikTokChatHub.status.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var youtubeQuery by remember { mutableStateOf("") }
    var youtubeResults by remember { mutableStateOf(emptyList<YouTubeTrack>()) }
    var youtubeSelected by remember { mutableStateOf<YouTubeTrack?>(null) }
    var youtubeBusy by remember { mutableStateOf(false) }
    var youtubeError by remember { mutableStateOf("") }
    var youtubeKey by remember { mutableStateOf(YouTubeApi.key(ctx)) }
    var floating by remember { mutableStateOf(SongOverlay.shown) }
    val account = chat?.sources?.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }?.ref
    val scene = scenes?.let { st -> st.scenes.firstOrNull { it.id == st.activeId } }
    val playerUri = Market.elementUri("song_player")
    val inScene = scene?.sources?.any { it.uri == playerUri && it.visible } == true

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, tr("Kembali", "Back")) }
            Box(Modifier.weight(1f)) { ScreenHeader("Song Request") }
        }

        DockPanel(tr("Fitur", "Feature")) {
            SwitchRow(tr("Aktifkan Song Request", "Enable Song Request"), set.enabled, { on -> SongRequest.update { it.copy(enabled = on) } },
                tr("Perintah chat: !play judul, !queue, !song", "Chat commands: !play title, !queue, !song"))
            if (set.enabled) {
                if (account == null) {
                    HintText(tr("Belum ada akun TikTok aktif. Tambahkan akun Anda (misalnya anandaa.el) di tab Koneksi.",
                        "No active TikTok account. Add yours (for example anandaa.el) in the Connect tab."))
                    OutlinedButton(onConnect, Modifier.fillMaxWidth()) { Text(tr("BUKA KONEKSI", "OPEN CONNECT")) }
                } else {
                    HintText("Chat @${account.removePrefix("@")}: " + if (connected) tr("tersambung / menyambung", "connected / connecting")
                        else tr("belum tersambung (otomatis saat live)", "not connected (connects when you go live)"))
                    if (chatStatus.isNotBlank()) HintText(chatStatus)
                    if (!connected) OutlinedButton({
                        TikTokChatHub.monitoring = true
                        TikTokChatHub.ensure(account, BuildConfig.EULER_API_KEY)
                    }, Modifier.fillMaxWidth()) { Text(tr("SAMBUNGKAN CHAT SEKARANG", "CONNECT CHAT NOW")) }
                }
                if (set.source != "youtube") routeProblem(audio, set.source == "spotify")?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                val spot = set.source == "spotify"
                if (set.source != "youtube" && ((spot && audio?.internalOn == false) || (!spot && audio?.alertOn == false))) OutlinedButton({
                    scope.launch {
                        val repo = AudioRepository(ctx.applicationContext)
                        audio?.let { repo.save(if (spot) it.copy(internalOn = true) else it.copy(alertOn = true)) }
                    }
                }, Modifier.fillMaxWidth()) { Text(if (spot) tr("NYALAKAN JALUR SUARA HP", "TURN ON PHONE AUDIO") else tr("NYALAKAN JALUR ALERT", "TURN ON ALERT CHANNEL")) }
                if (set.source != "youtube") HintText(tr("Pakai headset agar lagu tidak masuk lagi lewat mic (gema).",
                    "Use headphones so the music is not picked up again by the mic (echo)."))
            }
        }

        if (set.enabled && set.source != "youtube") {
            DockPanel(tr("Sedang diputar", "Now playing")) {
                NowPlaying(s, 96.dp)
                Controls(s)
                s.notice?.let { Text(it.text, color = if (it.error) BarsilColors.Live else BarsilColors.Cyan,
                    style = MaterialTheme.typography.bodySmall) }
                if (s.searching > 0) HintText(tr("Mencari ${s.searching} lagu…", "Searching ${s.searching} songs…"))
            }

            DockPanel(tr("Tambah lagu / coba", "Add a song / try it")) {
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("!play " + tr("judul atau penyanyi - judul", "title or artist - title")) })
                Button({ SongRequest.requestFromHost(query); query = "" }, Modifier.fillMaxWidth(), enabled = query.trim().length >= 2) {
                    Text(tr("CARI & TAMBAHKAN", "SEARCH & ADD"))
                }
            }

            DockPanel(tr("Antrean (${s.queue.size}/${set.maxQueue})", "Queue (${s.queue.size}/${set.maxQueue})"),
                action = if (s.queue.isEmpty()) null else ({ TextButton({ SongRequest.clearQueue() }) { Text(tr("KOSONGKAN", "CLEAR")) } })) {
                if (s.queue.isEmpty()) HintText(tr("Antrean kosong.", "The queue is empty."))
                s.queue.forEachIndexed { i, q ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${i + 1}", color = BarsilColors.Muted)
                        Cover(q.track.cover, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(q.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text("${q.track.artist} · @${q.requester} · ${clock(q.track.durationSec * 1000)}", maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton({ SongRequest.remove(q.key) }) { Icon(Icons.Default.Close, tr("Hapus dari antrean", "Remove from queue")) }
                    }
                }
            }

            DockPanel("Overlay") {
                if (inScene) HintText(tr("Pemutar sudah ada di scene \"${scene?.name}\". Atur posisinya di tab Sources.",
                    "The player is in scene \"${scene?.name}\". Position it in the Sources tab."))
                else Button({
                    val target = scene ?: return@Button
                    scope.launch {
                        val item = Market.items.first { it.id == "song_player" }
                        val portrait = AppCache.settings.value?.portrait == true
                        SceneRepository(ctx.applicationContext).addPlaced(target.id, Market.elementSource(item, portrait))
                    }
                }, Modifier.fillMaxWidth(), enabled = scene != null) { Text(tr("TAMPILKAN DI SIARAN", "SHOW ON STREAM")) }
                OutlinedButton({ SongOverlay.toggle(ctx); floating = SongOverlay.shown }, Modifier.fillMaxWidth()) {
                    Text(if (floating) tr("TUTUP PEMUTAR MELAYANG", "CLOSE FLOATING PLAYER") else tr("BUKA PEMUTAR MELAYANG", "OPEN FLOATING PLAYER"))
                }
            }
        }

        if (set.enabled && set.source == "youtube") {
            val ytQueue by SongRequest.youtubeQueue.collectAsStateWithLifecycle()
            val ytNotice by SongRequest.youtubeNotice.collectAsStateWithLifecycle()
            DockPanel("YouTube · Song Request") {
                HintText("Penonton bisa mengetik !play judul lagu. Jika YouTube menolak autoplay, tekan tombol Play satu kali pada pemutar.")
                val ytHidden by SongRequest.ytHidden.collectAsStateWithLifecycle()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Tampilkan kotak pemutar YouTube di layar", "Show the YouTube player box on screen"), Modifier.weight(1f))
                    Switch(!ytHidden, { SongRequest.setYtHidden(!it) })
                }
                if (ytHidden) HintText(tr("Kotak pemutar disembunyikan, lagu tetap berputar. Nyalakan sebentar bila YouTube meminta Anda menekan Play.",
                    "The player box is hidden and the song keeps playing. Turn it on briefly if YouTube asks you to tap Play."))
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("!play judul lagu") })
                Button({ SongRequest.requestFromHost(query); query = "" }, Modifier.fillMaxWidth(), enabled = query.trim().length >= 2) {
                    Text("COBA REQUEST")
                }
                if (ytNotice.isNotBlank()) Text(ytNotice, color = BarsilColors.Cyan, style = MaterialTheme.typography.bodySmall)
                Text("Sedang diputar", style = MaterialTheme.typography.titleSmall)
                YoutubeNow(72.dp)
                YoutubeControls()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Antrean (${ytQueue.size}/${set.maxQueue})", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { SongRequest.clearYouTubeQueue() }, enabled = ytQueue.isNotEmpty()) { Text("KOSONGKAN") }
                }
                ytQueue.forEachIndexed { index, entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}.", color = BarsilColors.Muted)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(entry.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${entry.track.channel} · @${entry.requester}", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { SongRequest.removeYouTubeQueue(index) }) { Icon(Icons.Default.Close, "Hapus") }
                    }
                }
            }
        }

        DockPanel(tr("Pengaturan", "Settings")) {
            Setting(tr("Volume musik", "Music volume"), "${(set.volume * 100).toInt()}%", set.volume, 0f..1f, 0) { v ->
                SongRequest.update { it.copy(volume = v) } }
            Setting(tr("Maksimum antrean", "Maximum queue"), "${set.maxQueue}", set.maxQueue.toFloat(), 1f..30f, 28) { v ->
                SongRequest.update { it.copy(maxQueue = Math.round(v)) } }
            Setting(tr("Jeda request per penonton", "Cooldown per viewer"), "${set.cooldownSec} s", set.cooldownSec.toFloat(), 0f..300f, 19) { v ->
                SongRequest.update { it.copy(cooldownSec = Math.round(v / 15f) * 15) } }
            Setting(tr("Durasi lagu maksimum", "Maximum song length"), clock(set.maxDurationSec * 1000), set.maxDurationSec.toFloat(), 120f..900f, 25) { v ->
                SongRequest.update { it.copy(maxDurationSec = Math.round(v / 30f) * 30) } }
            SwitchRow(tr("Pemberitahuan request di overlay", "Request notices on the overlay"), set.notify, { on ->
                SongRequest.update { it.copy(notify = on) } })
            Text(tr("Sumber lagu", "Song source"), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(set.source == "spotify", { SongRequest.update { it.copy(source = "spotify") } }, { Text("Spotify") })
                FilterChip(set.source == "youtube", { SongRequest.update { it.copy(source = "youtube") } }, { Text("YouTube") })
            }
            when (set.source) {
                "spotify" -> SpotifySetup()
                "youtube" -> YouTubeSetup(
                    apiKey = youtubeKey, onApiKeyChange = { youtubeKey = it },
                    query = youtubeQuery, onQueryChange = { youtubeQuery = it },
                    results = youtubeResults, selected = youtubeSelected,
                    busy = youtubeBusy, error = youtubeError,
                    onSaveKey = { YouTubeApi.saveKey(ctx, youtubeKey) },
                    onSearch = {
                        scope.launch {
                            youtubeBusy = true; youtubeError = ""
                            try { youtubeResults = YouTubeApi.search(ctx, youtubeQuery); if (youtubeResults.isEmpty()) youtubeError = tr("Tidak ada hasil.", "No results.") }
                            catch (e: Exception) { youtubeError = e.message ?: "Pencarian gagal." }
                            finally { youtubeBusy = false }
                        }
                    }, onSelect = {
                        youtubeSelected = it
                        SongRequest.selectYouTube(it)
                    }
                )
                else -> HintText(tr("Audius: katalog terbuka, kebanyakan musisi independen, diputar langsung oleh aplikasi ini.",
                    "Audius: an open catalogue, mostly independent artists, played by this app."))
            }
            HintText(tr("Mengganti sumber menghentikan lagu dan mengosongkan antrean. TikTok tetap bisa membatasi siaran karena hak cipta.",
                "Changing the source stops the song and clears the queue. TikTok may still restrict a stream over copyright."))
        }
    }
}

/** Persistent YouTube player hosted above NavHost so tab changes do not destroy its WebView. */
@Composable
fun YouTubeMiniPlayerHost(modifier: Modifier = Modifier) {
    val playerSettings by SongRequest.settings.collectAsStateWithLifecycle()
    val selected by SongRequest.youtubeTrack.collectAsStateWithLifecycle()
    val track = selected?.takeIf { playerSettings.source == "youtube" } ?: return
    val hidden by SongRequest.ytHidden.collectAsStateWithLifecycle()
    key(track.id) {
        // Disembunyikan = kotak dikecilkan jadi 2 dp dan nyaris transparan, tetapi WebView-nya tetap hidup
        // dengan ukuran penuh di dalamnya (dipotong), jadi lagu tetap berputar dan tidak dimuat ulang.
        Column(
            modifier = (if (hidden) modifier.size(2.dp).clipToBounds().alpha(0.01f)
                else modifier.width(224.dp).clip(RoundedCornerShape(14.dp)).background(BarsilColors.PanelHigh).padding(6.dp)),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!hidden) TextButton({ SongRequest.setYtHidden(true) }, Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(tr("Sembunyikan pemutar", "Hide player"), style = MaterialTheme.typography.labelSmall)
            }
            Text(track.title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.channel, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            AndroidView(factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                            val target = request.url.toString()
                            if (target.startsWith("intent://")) {
                                return try {
                                    val intent = android.content.Intent.parseUri(target, android.content.Intent.URI_INTENT_SCHEME)
                                    val fallback = intent.getStringExtra("browser_fallback_url")
                                    try { view.context.startActivity(intent) } catch (_: Exception) {
                                        if (!fallback.isNullOrBlank()) view.loadUrl(fallback) else view.loadUrl("https://www.youtube.com/")
                                    }
                                    true
                                } catch (_: Exception) { true }
                            }
                            val u = request.url
                            // Jangan biarkan pemutar pindah ke situs YouTube (tombol "Tonton video di YouTube").
                            if (u.host == "m.youtube.com" || u.host == "youtu.be" || u.path.orEmpty().startsWith("/watch")) return true
                            return !(target.startsWith("https://") || target.startsWith("http://"))
                        }
                    }
                    addJavascriptInterface(object {
                        @JavascriptInterface fun progress(position: Double, duration: Double) {
                            SongRequest.updateYouTubeProgress((position * 1000).toInt(), (duration * 1000).toInt())
                        }
                        @JavascriptInterface fun ended() { SongRequest.nextYouTube() }
                        @JavascriptInterface fun failed(code: Int) { SongRequest.onYouTubeError(code) }
                        @JavascriptInterface fun stateChanged(state: Int) { SongRequest.updateYouTubePlaying(state == 1) }
                    }, "BarsilPlayer")
                    loadDataWithBaseURL("https://streamstudio.barsil.id", """<!doctype html><html><head>
                        <meta name="viewport" content="width=device-width,initial-scale=1">
                        <style>html,body,#player{margin:0;width:100%;height:200px;background:#000;overflow:hidden}</style>
                        <script src="https://www.youtube.com/iframe_api"></script></head>
                        <body><div id="player"></div><script>
                        var yt; function onYouTubeIframeAPIReady(){ yt=new YT.Player('player',{height:'200',width:'100%',videoId:'${track.id}',
                          playerVars:{autoplay:1,playsinline:1,controls:1,rel:0,origin:'https://streamstudio.barsil.id'},events:{onReady:function(e){e.target.playVideo();setInterval(function(){try{BarsilPlayer.progress(yt.getCurrentTime()||0,yt.getDuration()||0)}catch(e){}},500)},
                          onStateChange:function(e){try{BarsilPlayer.stateChanged(e.data)}catch(x){} if(e.data===YT.PlayerState.ENDED)BarsilPlayer.ended()},onError:function(e){try{BarsilPlayer.failed(e.data)}catch(x){}}}}); }
                        </script></body></html>""", "text/html", "UTF-8", null)
                }
            }, modifier = Modifier.requiredWidth(212.dp).requiredHeight(200.dp))
        }
    }
}

@Composable
private fun YouTubeSetup(
    apiKey: String, onApiKeyChange: (String) -> Unit,
    query: String, onQueryChange: (String) -> Unit,
    results: List<YouTubeTrack>, selected: YouTubeTrack?, busy: Boolean, error: String,
    onSaveKey: () -> Unit, onSearch: () -> Unit, onSelect: (YouTubeTrack) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HintText(tr(
            "YouTube memakai pemutar resmi yang terlihat di aplikasi. Video YouTube tidak diekstrak menjadi audio dan tidak otomatis masuk ke siaran TikTok. Untuk pencarian, buat API key YouTube Data API v3 di Google Cloud Console.",
            "YouTube uses its official visible player. YouTube video is not extracted into audio and is not automatically sent to TikTok LIVE. Search requires a YouTube Data API v3 key from Google Cloud Console."
        ))
        OutlinedTextField(apiKey, onApiKeyChange, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("YouTube Data API Key") })
        OutlinedButton(onSaveKey, Modifier.fillMaxWidth()) { Text(tr("SIMPAN API KEY", "SAVE API KEY")) }
        OutlinedTextField(query, onQueryChange, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(tr("Cari video YouTube", "Search YouTube videos")) })
        Button(onSearch, Modifier.fillMaxWidth(), enabled = query.trim().length >= 2 && !busy && apiKey.isNotBlank()) {
            Text(if (busy) tr("MENCARI…", "SEARCHING…") else tr("CARI DI YOUTUBE", "SEARCH YOUTUBE"))
        }
        if (error.isNotBlank()) Text(error, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
        // Keep search results above the WebView so its touch surface cannot cover result rows.
        results.forEach { item ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(BarsilColors.PanelHigh)
                    .clickable { onSelect(item) }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Cover("https://i.ytimg.com/vi/${item.id}/hqdefault.jpg", 64.dp)
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.channel, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
        selected?.let { track ->
            Text(tr("Sedang dipilih", "Selected video"), style = MaterialTheme.typography.labelMedium, color = BarsilColors.Cyan)
            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(track.channel, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            HintText(tr("Pemutar tetap berjalan di mini-player saat Anda membuka menu lain.",
                "The player stays active in the mini-player while you open other menus."))
        }
    }
}

@Composable
private fun Setting(label: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(value, color = BarsilColors.Muted)
        }
        Slider(current, onChange, valueRange = range, steps = steps)
    }
}

/** Spotify: Client ID buatan pengguna sendiri (gratis), login lewat browser. Tidak ada secret di aplikasi. */
@Composable
private fun SpotifySetup() {
    val ctx = LocalContext.current
    val linked by SpotifyApi.linked.collectAsStateWithLifecycle()
    val msg by SpotifyApi.message.collectAsStateWithLifecycle()
    var client by remember { mutableStateOf(SpotifyApi.clientId) }
    HintText(tr("Lagu diputar oleh aplikasi Spotify di HP ini (wajib Spotify Premium, aplikasinya harus terpasang dan pernah diputar). Suaranya masuk siaran lewat jalur Suara HP.",
        "Songs are played by the Spotify app on this phone (Spotify Premium required; the app must be installed and have played something). The sound reaches the stream through the Phone audio channel."))
    if (linked) {
        Text(tr("Spotify tersambung", "Spotify connected"), color = BarsilColors.Cyan, style = MaterialTheme.typography.titleSmall)
        OutlinedButton({ SpotifyApi.logout() }, Modifier.fillMaxWidth()) { Text(tr("PUTUSKAN SPOTIFY", "DISCONNECT SPOTIFY")) }
    } else {
        HintText(tr("1. Buka developer.spotify.com/dashboard, buat app (gratis).\n2. Isi Redirect URI persis: ${SpotifyApi.REDIRECT}\n3. Salin Client ID ke bawah, lalu tekan Hubungkan.",
            "1. Open developer.spotify.com/dashboard and create an app (free).\n2. Set the Redirect URI exactly: ${SpotifyApi.REDIRECT}\n3. Paste the Client ID below, then tap Connect."))
        OutlinedTextField(client, { client = it.trim().take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Client ID") })
        Button({
            SpotifyApi.clientId = client
            val url = SpotifyApi.loginUrl()
            if (url != null) ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), enabled = client.length == 32) { Text(tr("HUBUNGKAN SPOTIFY", "CONNECT SPOTIFY")) }
    }
    if (msg.isNotBlank()) HintText(msg)
}
