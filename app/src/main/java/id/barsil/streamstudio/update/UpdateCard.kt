package id.barsil.streamstudio.update

import id.barsil.streamstudio.data.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel

@Composable
fun UpdateCard(vm: UpdateViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    DockPanel(tr("Pembaruan aplikasi", "App update")) {
        Text(tr("Versi terpasang: build ${vm.currentCode}", "Installed version: build ${vm.currentCode}"), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        val s = st
        Text(when (s) {
            UpdateState.Idle -> ""
            UpdateState.Checking -> tr("Memeriksa…", "Checking…")
            UpdateState.UpToDate -> tr("Sudah versi terbaru.", "You have the latest version.")
            is UpdateState.Available -> tr("Tersedia: build ${s.code}", "Available: build ${s.code}")
            is UpdateState.Downloading -> tr("Mengunduh ${s.percent}%", "Downloading ${s.percent}%")
            is UpdateState.Error -> s.msg
        })
        if (s is UpdateState.Downloading) LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.check() }, enabled = s !is UpdateState.Checking && s !is UpdateState.Downloading) { Text(tr("CEK PEMBARUAN", "CHECK FOR UPDATE")) }
            if (s is UpdateState.Available) Button({ vm.downloadAndInstall(s) }) { Text(tr("UNDUH & PASANG", "DOWNLOAD & INSTALL")) }
        }
    }
}
