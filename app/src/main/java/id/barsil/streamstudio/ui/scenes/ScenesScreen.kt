package id.barsil.streamstudio.ui.scenes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.Scene
import id.barsil.streamstudio.data.TRANSITION_DURATIONS
import id.barsil.streamstudio.data.TransitionType
import id.barsil.streamstudio.ui.theme.BarsilColors

@Composable
fun ScenesScreen(vm: ScenesViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var nameDialog by remember { mutableStateOf<Pair<String?, String>?>(null) } // (id atau null=baru, teks)
    var deleting by remember { mutableStateOf<Scene?>(null) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scenes", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan, modifier = Modifier.weight(1f))
            Button({ nameDialog = null to "Scene ${s.scenes.size + 1}" }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Tambah")
            }
        }
        TransitionPicker(s.transition) { vm.transition(it) }
        if (s.transition != TransitionType.CUT) Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Durasi", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            TRANSITION_DURATIONS.forEach { ms ->
                FilterChip(s.transitionMs == ms, { vm.transitionMs(ms) }, { Text("${ms / 1000f} dtk") })
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.scenes, key = { it.id }) { sc ->
                val active = sc.id == s.activeId
                var menu by remember { mutableStateOf(false) }
                Card(Modifier.fillMaxWidth().clickable { vm.select(sc.id) }, shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = BarsilColors.Panel)) {
                    Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sc.name, style = MaterialTheme.typography.titleSmall)
                            if (active) Text("AKTIF", color = BarsilColors.Cyan, style = MaterialTheme.typography.labelSmall)
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Ubah nama") }, { menu = false; nameDialog = sc.id to sc.name })
                                DropdownMenuItem({ Text("Gandakan") }, { menu = false; vm.duplicate(sc.id) })
                                if (s.scenes.size > 1) DropdownMenuItem({ Text("Hapus") }, { menu = false; deleting = sc })
                            }
                        }
                    }
                }
            }
        }
        Text("Ketuk scene untuk memilihnya. Saat siaran, pergantian memakai transisi di atas.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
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
