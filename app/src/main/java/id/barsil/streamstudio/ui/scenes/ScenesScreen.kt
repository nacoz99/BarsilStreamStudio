package id.barsil.streamstudio.ui.scenes



import id.barsil.streamstudio.data.ProLock
import id.barsil.streamstudio.ui.rememberAtSceneLimit
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.LocalBarInset

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.Scene
import id.barsil.streamstudio.data.TRANSITION_DURATIONS
import id.barsil.streamstudio.data.TransitionType
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText
import id.barsil.streamstudio.ui.theme.ScreenHeader

@Composable
fun ScenesScreen(onEditSources: () -> Unit, vm: ScenesViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var nameDialog by remember { mutableStateOf<Pair<String?, String>?>(null) } // (id atau null=baru, teks)
    var deleting by remember { mutableStateOf<Scene?>(null) }
    var trying by remember { mutableStateOf(false) }
    val sceneAtLimit = rememberAtSceneLimit(s.scenes.size)
    val limitCtx = androidx.compose.ui.platform.LocalContext.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Scenes", tr("${s.scenes.size} scene", "${s.scenes.size} scenes")) {
            Button({ if (sceneAtLimit) { ProLock.canAddScene(limitCtx, s.scenes.size) } else { nameDialog = null to "Scene ${s.scenes.size + 1}" } }, shape = RoundedCornerShape(10.dp)) {
                Icon(if (sceneAtLimit) Icons.Default.Lock else Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text(tr("Tambah", "Add"))
            }
        }
        DockPanel("Sources") {
            // tahap228: jalan masuk ke editor Sources
            val activeScene = s.scenes.firstOrNull { it.id == s.activeId }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(activeScene?.name ?: "-", style = MaterialTheme.typography.titleSmall)
                    Text(tr("${activeScene?.sources?.size ?: 0} elemen di scene aktif", "${activeScene?.sources?.size ?: 0} elements in the active scene"),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Button(onEditSources, shape = RoundedCornerShape(10.dp)) { Text(tr("Edit", "Edit")) }
            }
        }
        DockPanel(tr("Daftar scene", "Scene list")) {
            s.scenes.forEach { sc ->
                key(sc.id) {
                    val active = sc.id == s.activeId
                    var menu by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(if (active) BarsilColors.PanelHigh else Color.Transparent)
                        .clickable { vm.select(sc.id) },
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(32.dp).background(if (active) BarsilColors.Cyan else Color.Transparent))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(sc.name, style = MaterialTheme.typography.titleSmall)
                            if (active) Text(tr("AKTIF", "ACTIVE"), color = BarsilColors.Ink, style = MaterialTheme.typography.labelSmall)
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Menu", tint = BarsilColors.Muted) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(tr("Ubah nama", "Rename")) }, { menu = false; nameDialog = sc.id to sc.name })
                                DropdownMenuItem({ Text(tr("Gandakan", "Duplicate")) }, { menu = false; vm.duplicate(sc.id) })
                                if (s.scenes.size > 1) DropdownMenuItem({ Text(tr("Hapus", "Delete")) }, { menu = false; deleting = sc })
                            }
                        }
                    }
                }
            }
            HintText(tr("Ketuk scene untuk memilihnya.", "Tap a scene to select it."))
        }
        DockPanel(tr("Transisi", "Transition")) {
            TransitionPicker(s.transition, s.transitionMs) { vm.transition(it) }
            if (s.scenes.size > 1) Button({ trying = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                Text(tr("Coba di scene saya", "Try on my scenes"))
            } else HintText(tr("Tambah scene kedua untuk mencoba transisi di scene Anda.", "Add a second scene to try transitions on your scenes."))
            if (s.transition != TransitionType.CUT) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Durasi", "Duration"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                TRANSITION_DURATIONS.forEach { ms ->
                    FilterChip(s.transitionMs == ms, { vm.transitionMs(ms) }, { Text(tr("${ms / 1000f} dtk", "${ms / 1000f} s")) })
                }
            }
            HintText(tr("Saat siaran, pergantian scene memakai transisi ini.", "While streaming, scene changes use this transition."))
            if (s.transition.moveStyle >= 0) HintText(tr("Move paling terlihat bila kedua scene punya elemen yang sama dengan posisi atau ukuran berbeda.",
                "Move shows best when both scenes share elements with a different position or size."))
        }
    }

    nameDialog?.let { (id, initial) ->
        var text by remember(id) { mutableStateOf(initial) }
        AlertDialog(onDismissRequest = { nameDialog = null },
            title = { Text(if (id == null) tr("Scene baru", "New scene") else tr("Ubah nama", "Rename")) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton({
                if (text.isNotBlank()) { if (id == null) vm.add(text) else vm.rename(id, text); nameDialog = null }
            }) { Text(tr("SIMPAN", "SAVE")) } },
            dismissButton = { TextButton({ nameDialog = null }) { Text(tr("BATAL", "CANCEL")) } })
    }
    if (trying) TryTransitionDialog(s, onPick = { vm.transition(it) }, onClose = { trying = false })

    deleting?.let { sc ->
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text(tr("Hapus scene?", "Delete scene?")) }, text = { Text(tr("\"${sc.name}\" akan dihapus.", "\"${sc.name}\" will be deleted.")) },
            confirmButton = { TextButton({ vm.delete(sc.id); deleting = null }) { Text(tr("HAPUS", "DELETE")) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("BATAL", "CANCEL")) } })
    }
}
