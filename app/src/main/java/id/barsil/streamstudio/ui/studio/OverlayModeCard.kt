package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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

/** Mode tanpa stream key: sambungkan TikTok, lalu pilih Mulai Sesi (overlay di atas game) atau Frame. */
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
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)

    var frameChat by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }   // "sesi" / "frame" yang menunggu jawaban
    var asking by remember { mutableStateOf(false) }            // dialog "belum tersambung"
    fun openFrame() {
        if (frameChat && Settings.canDrawOverlays(ctx) && !floating) ChatOverlayService.start(ctx)
        ctx.startActivity(Intent(ctx, FrameActivity::class.java).putExtra("portrait", cfg?.portrait != false))
    }
    // Izin kamera hanya diminta untuk latar kamera di Frame; ditolak pun Frame tetap dibuka.
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { openFrame() }
    fun overlayAllowed(): Boolean {
        if (Settings.canDrawOverlays(ctx)) return true
        note = "Izinkan \"Tampilkan di atas aplikasi lain\", lalu tekan tombolnya lagi."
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
            if (chatOn) ChatOverlayService.start(ctx)
        } else {
            if (chatOn && !overlayAllowed()) return
            frameChat = chatOn
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openFrame()
            else askCamera.launch(Manifest.permission.CAMERA)
        }
    }
    fun begin(kind: String) {
        if (tiktok != null) go(kind, true) else { pending = kind; asking = true }
    }

    DockPanel("Tanpa stream key", action = { TextButton({ info = true }) { Text("INFO") } }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Koneksi TikTok", style = MaterialTheme.typography.titleSmall)
                Text(tiktok?.let { "@${it.ref} tersimpan" } ?: "Belum disambungkan",
                    color = if (tiktok == null) BarsilColors.Live else BarsilColors.Cyan,
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton({ pending = null; editing = true }) { Text(if (tiktok == null) "Sambungkan" else "Ganti") }
        }
        if ((on || floating) && status.isNotBlank()) Text(status, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Chat melayang", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(withChat, { withChat = it; if (!it && floating) ChatOverlayService.stop(ctx) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                if (on) { OverlayModeService.stop(ctx); if (floating) ChatOverlayService.stop(ctx) } else begin("sesi")
            }, Modifier.weight(1f), enabled = on || !busy) { Text(if (on) "Akhiri sesi" else "Mulai Sesi") }
            Button({ begin("frame") }, Modifier.weight(1f), enabled = !busy && !on) { Text("Frame") }
        }
        if (on) OutlinedButton({
            val open = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")
                .firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (open != null) ctx.startActivity(open) else note = "Buka TikTok secara manual."
        }, Modifier.fillMaxWidth()) { Text("Buka TikTok") }
        if (on) Text("Overlay disembunyikan selama BARSIL terbuka, dan muncul saat Anda pindah ke game.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    if (asking) AlertDialog(onDismissRequest = { asking = false },
        title = { Text("Belum tersambung ke live-mu") },
        text = { Text("Overlay tetap tampil, tapi gift, chat, dan follow tidak akan masuk tanpa koneksi ke akun live-mu.\n\n" +
            "Sambungkan TikTok sekarang. Kalau belum live, koneksi menunggu sampai live dimulai di app TikTok.") },
        confirmButton = { TextButton({ asking = false; editing = true }) { Text("Sambungkan & mulai") } },
        dismissButton = { TextButton({
            asking = false
            pending?.let { go(it, false) }
            pending = null
        }) { Text("Mulai tanpa koneksi") } })

    if (info) AlertDialog(onDismissRequest = { info = false },
        title = { Text("Mulai Sesi dan Frame") },
        text = { Text("Mulai Sesi: overlay tampil di atas game. Buka TikTok, lalu live dengan bagikan seluruh layar.\n\n" +
            "Frame: scene aktif tampil layar penuh dan layar tetap menyala. Buka TikTok, mulai live bagikan layar, " +
            "lalu kembali ke Frame.\n\n" +
            "Chat, gift, dan follow baru masuk setelah akun TikTok Anda sedang live.") },
        confirmButton = { TextButton({ info = false }) { Text("Mengerti") } })

    if (editing) {
        var text by remember { mutableStateOf(tiktok?.ref ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { editing = false },
            title = { Text("Sambungkan TikTok") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it; error = null }, singleLine = true, label = { Text(ChatPlatform.TIKTOK.hint) })
                    Text("Cukup username, tanpa kata sandi. Memakai layanan chat tidak resmi.",
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({
                error = vm.set(ChatPlatform.TIKTOK, text)
                if (error == null) {
                    editing = false; note = null
                    pending?.let { go(it, true) }   // "Sambungkan & mulai"
                    pending = null
                }
            }) { Text("SIMPAN") } },
            dismissButton = { TextButton({ editing = false }) { Text("BATAL") } })
    }
}
