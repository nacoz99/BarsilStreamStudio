package id.barsil.streamstudio.ui.scenes

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.preview.CanvasPreview
import id.barsil.streamstudio.ui.sources.SourcesViewModel
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText

/**
 * Pratinjau scene aktif beserta saklar tampil/sembunyi tiap elemennya, supaya scene bisa dicek dan diatur cepat
 * (juga saat siaran) tanpa pindah ke tab Sources.
 */
@Composable
fun ActiveScenePanel(state: SceneState, onEdit: () -> Unit, sources: SourcesViewModel = viewModel()) {
    val ctx = LocalContext.current
    val scene = state.scenes.first { it.id == state.activeId }
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val busy = stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR

    DockPanel(tr("Scene aktif: ${scene.name}", "Active scene: ${scene.name}")) {
        CanvasPreview(scene, portrait = cfg?.portrait == true, busy = busy, interactive = false,
            transition = state.transition, transitionMs = state.transitionMs, portraitHeight = 260.dp)
        if (scene.sources.isEmpty()) HintText(tr("Scene ini masih kosong.", "This scene is empty."))
        // Layer teratas ditulis paling atas, sama seperti di tab Sources.
        scene.sources.asReversed().forEach { src ->
            key(src.id) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).alpha(if (src.visible) 1f else 0.45f)) {
                        Text(src.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(src.type.label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton({ sources.update(scene.id, src.copy(visible = !src.visible)) }) {
                        Icon(if (src.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            tr("Tampil/Sembunyi", "Show/Hide"), tint = if (src.visible) BarsilColors.Cyan else BarsilColors.Muted)
                    }
                }
            }
        }
        Button(onEdit, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text(tr("Atur elemen", "Edit elements"))
        }
    }
}
