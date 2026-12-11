package id.barsil.streamstudio.ui.sources

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.theme.BarsilColors

@Composable
fun SourcesScreen(vm: SourcesViewModel = viewModel()) {
    val ctx = LocalContext.current
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    val scene = s.scenes.first { it.id == s.activeId }
    var expanded by remember { mutableStateOf<String?>(null) }
    var addDialog by remember { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<Source?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pickFor
        if (uri != null && target != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.update(scene.id, target.copy(uri = uri.toString()))
        }
        pickFor = null
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sources", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
                Text("Scene: ${scene.name}", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Button({ addDialog = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Tambah") }
        }
        LayoutPreview(scene.sources)
        if (scene.sources.isEmpty()) Text("Belum ada source di scene ini.", color = BarsilColors.Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            val shown = scene.sources.asReversed()   // layer teratas di paling atas daftar
            items(shown, key = { it.id }) { src ->
                val idx = scene.sources.indexOf(src)
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = BarsilColors.Panel)) {
                    Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { expanded = if (expanded == src.id) null else src.id }) {
                                Text(src.name, style = MaterialTheme.typography.titleSmall)
                                Text(src.type.label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            SmallIcon(if (src.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Tampil/Sembunyi") {
                                vm.update(scene.id, src.copy(visible = !src.visible)) }
                            SmallIcon(Icons.Default.ArrowUpward, "Naik", idx < scene.sources.lastIndex) { vm.move(scene.id, src.id, +1) }
                            SmallIcon(Icons.Default.ArrowDownward, "Turun", idx > 0) { vm.move(scene.id, src.id, -1) }
                            SmallIcon(Icons.Default.Delete, "Hapus") { vm.delete(scene.id, src.id) }
                        }
                        if (expanded == src.id) SourceEditor(src, { vm.update(scene.id, it) }, { pickFor = src
                            picker.launch(arrayOf(if (src.type == SourceType.VIDEO) "video/*" else "image/*")) })
                    }
                }
            }
        }
        Text("Pratinjau di atas hanya tata letak, bukan video. Tampil di siaran: Tahap 4c.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }

    if (addDialog) AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Tambah source") },
        text = { Column { SourceType.values().forEach { t ->
            TextButton({ vm.add(scene.id, t); addDialog = false }) { Text(t.label) } } } },
        confirmButton = {}, dismissButton = { TextButton({ addDialog = false }) { Text("BATAL") } })
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(36.dp), enabled = enabled) { Icon(icon, desc, Modifier.size(20.dp)) }

@Composable
private fun SourceEditor(src: Source, onCommit: (Source) -> Unit, onPick: () -> Unit) {
    var o by remember(src) { mutableStateOf(src) }
    @Composable fun row(label: String, v: Float, lo: Float, set: (Float) -> Source) {
        Text("$label: ${(v * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
        Slider(v, { o = set(it) }, valueRange = lo..1f, onValueChangeFinished = { onCommit(o) })
    }
    Column(Modifier.padding(bottom = 8.dp, end = 8.dp)) {
        row("Opacity", o.opacity, 0f) { o.copy(opacity = it) }
        row("Posisi X", o.x, 0f) { o.copy(x = it) }
        row("Posisi Y", o.y, 0f) { o.copy(y = it) }
        row("Lebar", o.w, 0.05f) { o.copy(w = it) }
        row("Tinggi", o.h, 0.05f) { o.copy(h = it) }
        when (src.type) {
            SourceType.TEXT -> {
                OutlinedTextField(o.text, { o = o.copy(text = it) }, Modifier.fillMaxWidth(), label = { Text("Isi teks") })
                TextButton({ onCommit(o) }) { Text("TERAPKAN TEKS") }
            }
            SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY, SourceType.VIDEO ->
                TextButton(onPick) { Text(if (src.uri.isEmpty()) "PILIH FILE" else "FILE DIPILIH ✓  (GANTI)") }
            else -> {}
        }
    }
}

@Composable
private fun LayoutPreview(sources: List<Source>) {
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel)) {
        sources.filter { it.visible }.forEach { s ->
            val w = s.w.coerceIn(0.05f, 1f); val h = s.h.coerceIn(0.05f, 1f)
            val c = if (s.type == SourceType.SCREEN || s.type == SourceType.CAMERA_FRONT || s.type == SourceType.CAMERA_BACK)
                BarsilColors.Cyan else BarsilColors.Accent
            Box(Modifier.offset(maxWidth * s.x.coerceIn(0f, 1f - w), maxHeight * s.y.coerceIn(0f, 1f - h))
                .size(maxWidth * w, maxHeight * h).alpha(s.opacity.coerceIn(0.1f, 1f))
                .background(c.copy(alpha = 0.3f)).border(1.dp, c)) {
                Text(s.name, fontSize = 10.sp, modifier = Modifier.padding(3.dp), maxLines = 1)
            }
        }
    }
}
