package id.barsil.streamstudio.update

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

@Composable
fun UpdateCard(vm: UpdateViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pembaruan aplikasi", style = MaterialTheme.typography.titleSmall)
        Text("Versi terpasang: build ${vm.currentCode}", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        val s = st
        Text(when (s) {
            UpdateState.Idle -> ""
            UpdateState.Checking -> "Memeriksa…"
            UpdateState.UpToDate -> "Sudah versi terbaru."
            is UpdateState.Available -> "Tersedia: build ${s.code}"
            is UpdateState.Downloading -> "Mengunduh ${s.percent}%"
            is UpdateState.Error -> s.msg
        })
        if (s is UpdateState.Downloading) LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.check() }, enabled = s !is UpdateState.Checking && s !is UpdateState.Downloading) { Text("CEK PEMBARUAN") }
            if (s is UpdateState.Available) Button({ vm.downloadAndInstall(s) }) { Text("UNDUH & PASANG") }
        }
    }
}
