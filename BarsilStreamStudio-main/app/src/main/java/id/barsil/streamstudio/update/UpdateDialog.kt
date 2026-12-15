package id.barsil.streamstudio.update

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.FrameActivity
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.service.OverlayModeService
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Dialog pembaruan seperti aplikasi pada umumnya. Tidak muncul selagi siaran, supaya live tidak terganggu. */
@Composable
fun UpdateDialog(vm: UpdateViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(false) }
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val overlayOn by OverlayModeService.running.collectAsStateWithLifecycle()
    val frameOn by FrameActivity.running.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.checkIfStale()
        onPauseOrDispose {}
    }
    // Setelah unduhan selesai, dialog ditampilkan lagi walau tadi disembunyikan.
    LaunchedEffect(st is UpdateState.Ready) { if (st is UpdateState.Ready) hidden = false }

    val live = overlayOn || frameOn || stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR
    val s = st
    val release = when (s) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Ready -> s.release
        is UpdateState.Error -> s.retry
        else -> null
    } ?: return
    if (hidden || live) return

    AlertDialog(
        onDismissRequest = { hidden = true },
        icon = { Icon(Icons.Default.SystemUpdate, null, Modifier.size(40.dp), tint = BarsilColors.Accent) },
        title = {
            Text(if (s is UpdateState.Ready) tr("Siap dipasang", "Ready to install") else tr("Pembaruan tersedia", "Update available"),
                Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val mb = if (release.size > 0) " · " + (release.size / 1_048_576.0).let { String.format("%.1f MB", it) } else ""
                Text(tr("Versi ", "Version ") + "${UpdateCheck.versionName(vm.currentCode)} → ${UpdateCheck.versionName(release.code)}$mb", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                if (release.notes.isNotEmpty()) {
                    Text(tr("Perubahan terbaru", "What's new"), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        release.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                when (s) {
                    is UpdateState.Downloading -> {
                        LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(tr("Mengunduh… ${s.percent}%", "Downloading… ${s.percent}%"), style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Ready -> Text(s.note ?: tr("Pengaturan dan scene Anda tetap tersimpan.", "Your settings and scenes are kept."),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    is UpdateState.Error -> Text(s.msg, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (s) {
                is UpdateState.Available -> Button({ vm.download(release) }) { Text(tr("Perbarui", "Update")) }
                is UpdateState.Ready -> Button({ vm.install(release) }) { Text(tr("Pasang", "Install")) }
                is UpdateState.Error -> Button({ vm.download(release) }) { Text(tr("Coba lagi", "Try again")) }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton({ hidden = true }) {
                Text(if (s is UpdateState.Downloading) tr("Sembunyikan", "Hide") else tr("Nanti", "Later"))
            }
        }
    )
}
