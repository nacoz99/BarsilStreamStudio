package id.barsil.streamstudio.ui.scenes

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
fun ScenesScreen(vm: ScenesViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var nameDialog by remember { mutableStateOf<Pair<String?, String>?>(null) } // (id atau null=baru, teks)
    var deleting by remember { mutableStateOf<Scene?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Scenes", "${s.scenes.size} scene") {
            Button({ nameDialog = null to "Scene ${s.scenes.size + 1}" }, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Tambah")
            }
        }
        DockPanel("Daftar scene") {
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
                            if (active) Text("AKTIF", color = BarsilColors.Cyan, style = MaterialTheme.typography.labelSmall)
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Menu", tint = BarsilColors.Muted) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Ubah nama") }, { menu = false; nameDialog = sc.id to sc.name })
                                DropdownMenuItem({ Text("Gandakan") }, { menu = false; vm.duplicate(sc.id) })
                                if (s.scenes.size > 1) DropdownMenuItem({ Text("Hapus") }, { menu = false; deleting = sc })
                            }
                        }
                    }
                }
            }
            HintText("Ketuk scene untuk memilihnya.")
        }
        DockPanel("Transisi") {
            TransitionPicker(s.transition) { vm.transition(it) }
            if (s.transition != TransitionType.CUT) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Durasi", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                TRANSITION_DURATIONS.forEach { ms ->
                    FilterChip(s.transitionMs == ms, { vm.transitionMs(ms) }, { Text("${ms / 1000f} dtk") })
                }
            }
            HintText("Saat siaran, pergantian scene memakai transisi ini.")
        }
    }

    nameDialog?.let { (id, initial) ->
        var text by remember(id) { mutableStateOf(initial) }
        AlertDialog(onDismissRequest = { nameDialog = null },
            title = { Text(if (id == null) "Scene baru" else "Ubah nama") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton({
                if (text.isNotBlank()) { if (id == null) vm.add(text) else vm.rename(id, text); nameDialog = null }
            }) { Text("SIMPAN") } },
            dismissButton = { TextButton({ nameDialog = null }) { Text("BATAL") } })
    }
    deleting?.let { sc ->
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text("Hapus scene?") }, text = { Text("\"${sc.name}\" akan dihapus.") },
            confirmButton = { TextButton({ vm.delete(sc.id); deleting = null }) { Text("HAPUS") } },
            dismissButton = { TextButton({ deleting = null }) { Text("BATAL") } })
    }
}
