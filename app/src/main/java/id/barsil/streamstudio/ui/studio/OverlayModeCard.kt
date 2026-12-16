package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.FrameActivity
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.ChatOverlayService
import id.barsil.streamstudio.service.OverlayModeService
import id.barsil.streamstudio.ui.chat.ChatViewModel
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel

/** Mode tanpa stream key: sambungkan TikTok, lalu di dalamnya pilih Mulai Sesi (overlay di atas game) atau Frame. */
@Composable
fun OverlayModeCard(busy: Boolean, vm: ChatViewModel = viewModel()) {
    val ctx = LocalContext.current
    val on by OverlayModeService.running.collectAsState()
    val chat by vm.state.collectAsStateWithLifecycle()
    val floating by ChatOverlayService.running.collectAsStateWithLifecycle()
    val status by TikTokChatHub.status.collectAsStateWithLifecycle()
    val tiktok = chat?.sources?.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }
    var note by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var withChat by remember { mutableStateOf(true) }
    val cfg by AppCache.settings.collectAsStateWithLifecycle()

    var frameChat by remember { mutableStateOf(false) }
    fun openFrame() {
        if (frameChat && Settings.canDrawOverlays(ctx) && !floating) id.barsil.streamstudio.data.ProLock.ifPro(ctx) { ChatOverlayService.start(ctx) }
        ctx.startActivity(Intent(ctx, FrameActivity::class.java).putExtra("portrait", cfg?.portrait != false))
    }
    // Izin kamera hanya diminta untuk latar kamera di Frame; ditolak pun Frame tetap dibuka.
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { openFrame() }
    fun overlayAllowed(): Boolean {
        if (Settings.canDrawOverlays(ctx)) return true
        note = tr("Izinkan \"Tampilkan di atas aplikasi lain\", lalu tekan tombolnya lagi.", "Allow \"Display over other apps\", then tap the button again.")
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        return false
    }
    /** [connected] = akun TikTok sudah diisi; tanpa itu chat melayang tidak dibuka. */
    fun go(kind: String, connected: Boolean) {
        note = null
        val chatOn = withChat && connected
        if (kind == "sesi") {
            if (!overlayAllowed()) return
            OverlayModeService.start(ctx)
            if (chatOn) id.barsil.streamstudio.data.ProLock.ifPro(ctx) { ChatOverlayService.start(ctx) }
        } else {
            if (chatOn && !overlayAllowed()) return
            frameChat = chatOn
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openFrame()
            else askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    DockPanel(tr("Tanpa stream key", "Without stream key"), action = { TextButton({ info = true }) { Text("INFO") } }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(tr("Koneksi TikTok", "TikTok connection"), style = MaterialTheme.typography.titleSmall)
                Text(tiktok?.let { tr("@${it.ref} tersimpan", "@${it.ref} saved") } ?: tr("Belum disambungkan", "Not connected"),
                    color = if (tiktok == null) BarsilColors.Live else BarsilColors.Cyan,
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton({ editing = true }) { Text(if (on) tr("Sesi aktif", "Session active") else tr("Sambungkan", "Connect")) }
        }
        if ((on || floating) && status.isNotBlank()) Text(status, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Chat melayang", "Floating chat"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(withChat, { withChat = it; if (!it && floating) ChatOverlayService.stop(ctx) })
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    if (info) AlertDialog(onDismissRequest = { info = false },
        title = { Text(tr("Mulai Sesi dan Frame", "Start Session and Frame")) },
        text = { Text(tr("Tekan Sambungkan, isi username, lalu pilih salah satu.\n\n", "Tap Connect, enter your username, then choose one.\n\n") +
            tr("Mulai Sesi: overlay tampil di atas game. Buka TikTok, lalu live dengan bagikan seluruh layar.\n\n", "Start Session: the overlay shows on top of your game. Open TikTok, then go live sharing the entire screen.\n\n") +
            tr("Frame: scene aktif tampil layar penuh dan layar tetap menyala. Buka TikTok, mulai live bagikan layar, ", "Frame: the active scene fills the screen and the screen stays on. Open TikTok, start a screen-share live, ") +
            tr("lalu kembali ke Frame.\n\n", "then return to Frame.\n\n") +
            tr("Chat, gift, dan follow baru masuk setelah akun TikTok Anda sedang live.", "Chat, gifts, and follows only arrive once your TikTok account is live.")) },
        confirmButton = { TextButton({ info = false }) { Text(tr("Mengerti", "Got it")) } })

    // Satu jendela untuk semuanya: username, mulai, dan akhiri sesi.
    if (editing) {
        var text by remember { mutableStateOf(tiktok?.ref ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        var warned by remember { mutableStateOf<String?>(null) }   // mulai tanpa koneksi perlu ditekan dua kali
        fun save(): Boolean {
            val typed = text.trim()
            if (typed.isNotEmpty() && typed != tiktok?.ref) error = vm.set(ChatPlatform.TIKTOK, typed)
            return error == null
        }
        fun begin(kind: String) {
            if (!save()) return
            val connected = text.isNotBlank() || tiktok != null
            if (!connected && warned != kind) { warned = kind; return }
            editing = false
            go(kind, connected)
        }
        AlertDialog(onDismissRequest = { editing = false },
            title = { Text(if (on) tr("Sesi aktif", "Session active") else tr("Sambungkan TikTok", "Connect TikTok")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (on) {
                        Text(tr("Overlay disembunyikan selama BARSIL terbuka, dan muncul saat Anda pindah ke game.", "The overlay is hidden while BARSIL is open and appears when you switch to your game."),
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                        Button({
                            editing = false
                            val open = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")
                                .firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
                            if (open != null) ctx.startActivity(open) else note = tr("Buka TikTok secara manual.", "Open TikTok manually.")
                        }, Modifier.fillMaxWidth()) { Text(tr("Buka TikTok", "Open TikTok")) }
                        OutlinedButton({
                            editing = false
                            OverlayModeService.stop(ctx); if (floating) ChatOverlayService.stop(ctx)
                        }, Modifier.fillMaxWidth()) { Text(tr("Akhiri sesi", "End session"), color = BarsilColors.Live) }
                    } else {
                        OutlinedTextField(text, { text = it; error = null; warned = null }, singleLine = true,
                            label = { Text(ChatPlatform.TIKTOK.hint) })
                        Text(tr("Cukup username, tanpa kata sandi. Memakai layanan chat tidak resmi.", "Username only, no password. Uses an unofficial chat service."),
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                        error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                        if (warned != null) Text(tr("Belum tersambung: gift, chat, dan follow tidak akan masuk. ", "Not connected: gifts, chat, and follows will not arrive. ") +
                            tr("Tekan sekali lagi untuk tetap mulai.", "Tap once more to start anyway."),
                            color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
                        Button({ begin("sesi") }, Modifier.fillMaxWidth(), enabled = !busy) { Text(tr("Mulai Sesi", "Start Session")) }
                        Button({ begin("frame") }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Frame") }
                    }
                }
            },
            confirmButton = {
                if (!on) TextButton({ if (save()) { editing = false; note = null } }) { Text(tr("SIMPAN", "SAVE")) }
            },
            dismissButton = { TextButton({ editing = false }) { Text(tr("TUTUP", "CLOSE")) } })
    }
}
