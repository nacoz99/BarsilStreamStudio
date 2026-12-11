package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import id.barsil.streamstudio.data.SettingsRepository
import id.barsil.streamstudio.service.*
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun StudioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by StreamStateHolder.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var localError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == Activity.RESULT_OK && d != null) {
            StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = "Menghubungkan…"))
            ContextCompat.startForegroundService(ctx, StreamService.startIntent(ctx, r.resultCode, d))
        } else localError = "Izin rekam layar dibatalkan."
    }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.RECORD_AUDIO] == true)
            capture.launch(ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE).let { (it as MediaProjectionManager).createScreenCaptureIntent() })
        else localError = "Izin mikrofon diperlukan untuk siaran."
    }

    val busy = state.status != StreamStatus.OFFLINE && state.status != StreamStatus.ERROR
    val live = state.status == StreamStatus.LIVE
    val dur = state.startedAtMs?.let { ((now - it) / 1000).coerceAtLeast(0) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("BARSIL STREAM STUDIO", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
            Spacer(Modifier.weight(1f))
            Text(if (live) "● LIVE" else "○ OFFLINE", color = if (live) BarsilColors.Live else BarsilColors.Muted)
        }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
            .background(BarsilColors.Panel), Alignment.Center) {
            Text(if (busy) "Menyiarkan layar HP Anda" else "Siap menyiarkan layar", color = BarsilColors.Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1f))
            Stat("Durasi", dur?.let { "%02d:%02d:%02d".format(it / 3600, it % 3600 / 60, it % 60) } ?: "00:00:00", Modifier.weight(1f))
        }
        Stat("Koneksi", localError ?: state.message ?: state.status.name, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                localError = null
                scope.launch {
                    val s = SettingsRepository(ctx).settings.first()
                    if (s.rtmpUrl.isBlank() || s.streamKey.isBlank()) {
                        localError = "Isi URL server dan Stream Key di tab Settings dulu."
                    } else {
                        val p = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
                        perms.launch(p.toTypedArray())
                    }
                }
            }, Modifier.weight(1f), enabled = !busy) { Text("START STREAM") }
            OutlinedButton({ StreamService.stop(ctx) }, Modifier.weight(1f), enabled = busy) { Text("STOP STREAM") }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
