package id.barsil.streamstudio.ui.scenes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.preview.TransitionTry
import id.barsil.streamstudio.ui.preview.canMove
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.HintText

/** Memutar transisi antara dua scene pengguna tanpa mengganti scene yang sedang aktif atau tayang. */
@Composable
fun TryTransitionDialog(state: SceneState, onPick: (TransitionType) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val busy = stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR
    var fromId by remember { mutableStateOf(state.activeId) }
    var toId by remember { mutableStateOf(state.scenes.firstOrNull { it.id != state.activeId }?.id ?: state.activeId) }
    var run by remember { mutableIntStateOf(0) }
    val from = state.scenes.firstOrNull { it.id == fromId } ?: state.scenes.first()
    val to = state.scenes.firstOrNull { it.id == toId } ?: state.scenes.first()

    @Composable
    fun chips(label: String, selected: String, pick: (String) -> Unit) =
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            state.scenes.forEach { sc -> FilterChip(sc.id == selected, { pick(sc.id) }, { Text(sc.name) }) }
        }

    AlertDialog(onDismissRequest = onClose,
        title = { Text(tr("Coba transisi", "Try the transition")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                chips(tr("Dari", "From"), from.id) { fromId = it }
                chips(tr("Ke", "To"), to.id) { toId = it }
                TransitionTry(from, to, state.transition, state.transitionMs, cfg?.portrait == true, busy, run)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransitionType.values().forEach { t -> FilterChip(t == state.transition, { onPick(t) }, { Text(t.label) }) }
                }
                if (from.id == to.id) HintText(tr("Pilih dua scene yang berbeda.", "Pick two different scenes."))
                else if (state.transition.moveStyle >= 0 && !canMove(from, to))
                    HintText(tr("Tidak ada elemen yang berubah tempat, jadi hanya memudar.", "Nothing changes place, so it only fades."))
                HintText(tr("Gaya yang dipilih di sini langsung dipakai saat siaran.", "The style picked here is used while streaming."))
            }
        },
        confirmButton = { TextButton({ run++ }) { Text(tr("PUTAR ULANG", "REPLAY")) } },
        dismissButton = { TextButton(onClose) { Text(tr("TUTUP", "CLOSE")) } })
}
