package id.barsil.streamstudio.ui.studio

import id.barsil.streamstudio.data.tr
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.ui.platform.LocalDensity
import id.barsil.streamstudio.service.SoundboardOverlayService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.SoundPad
import id.barsil.streamstudio.data.SoundboardRepository
import id.barsil.streamstudio.service.SoundboardPlayer
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.HintText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PadColors = listOf(
    Color(0xFF3B82F6), Color(0xFF10B981), Color(0xFFF59E0B),
    Color(0xFF8B5CF6), Color(0xFFEF4444), Color(0xFF14B8A6)
)

@Composable
fun SoundboardPanel(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { SoundboardRepository(ctx.applicationContext) }
    var pads by remember { mutableStateOf(repo.load()) }
    var editing by remember { mutableStateOf<SoundPad?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val playing by SoundboardPlayer.playing.collectAsState()
    // Ukuran dock diingat: tinggi bisa ditarik, atau diperkecil sampai judulnya saja.
    val ui = remember { ctx.getSharedPreferences("soundboard_overlay", Context.MODE_PRIVATE) }
    var dockHeight by remember { mutableFloatStateOf(ui.getFloat("dock_h", 300f)) }
    var small by remember { mutableStateOf(ui.getBoolean("dock_small", false)) }
    val density = LocalDensity.current.density
    val floating by SoundboardOverlayService.running.collectAsState()
    fun toggleFloating() {
        when {
            floating -> SoundboardOverlayService.stop(ctx)
            Settings.canDrawOverlays(ctx) -> id.barsil.streamstudio.data.ProLock.ifPro(ctx) { SoundboardOverlayService.start(ctx) }
            else -> {
                Toast.makeText(ctx, tr("Aktifkan \"Tampilkan di atas aplikasi lain\", lalu kembali dan tekan tombol ini lagi.",
                    "Turn on \"Display over other apps\", then come back and tap this button again."), Toast.LENGTH_LONG).show()
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val added = withContext(Dispatchers.IO) { uris.mapNotNull { repo.import(it) } }
            msg = if (added.size < uris.size) tr("Ada file yang gagal ditambahkan (maksimal 30 MB per file).", "Some files could not be added (maximum 30 MB per file).") else null
            pads = pads + added
            repo.save(pads)
        }
    }

    Surface(shape = RoundedCornerShape(10.dp), color = BarsilColors.Panel) {
    Column(Modifier.fillMaxWidth().then(if (small) Modifier else Modifier.height(dockHeight.dp))
        .padding(start = 12.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Soundboard", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = BarsilColors.Cyan)
            if (playing.isNotEmpty()) TextButton({ SoundboardPlayer.stopAll() }) { Text(tr("STOP SEMUA", "STOP ALL")) }
            IconButton({ toggleFloating() }) {
                Icon(Icons.Default.PictureInPicture, tr("Soundboard melayang", "Floating soundboard"), Modifier.size(20.dp),
                    tint = if (floating) BarsilColors.Cyan else BarsilColors.Muted)
            }
            IconButton({ small = !small; ui.edit().putBoolean("dock_small", small).apply() }) {
                Icon(if (small) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    if (small) tr("Perbesar", "Expand") else tr("Perkecil", "Minimize"), Modifier.size(22.dp))
            }
            IconButton(onClose) { Icon(Icons.Default.Close, tr("Tutup soundboard", "Close soundboard"), Modifier.size(20.dp)) }
        }
        if (!small) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pads.isEmpty()) HintText(tr("Belum ada suara. Tambahkan file audio sendiri, lalu ketuk tombolnya untuk memutar.", "No sounds yet. Add your own audio files, then tap a button to play."))
        pads.chunked(3).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, pad ->
                    PadButton(pad, PadColors[(r * 3 + c) % PadColors.size], pad.id in playing, Modifier.weight(1f),
                        onTap = { SoundboardPlayer.toggle(repo.fileOf(pad), pad.id, pad.volume) },
                        onHold = { editing = pad })
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        OutlinedButton({ picker.launch(arrayOf("audio/*")) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(tr("Tambah suara", "Add sound"))
        }
        msg?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
        if (pads.isNotEmpty()) HintText(tr("Ketuk untuk memutar atau menghentikan. Tahan lama untuk ubah nama, volume, atau hapus.", "Tap to play or stop. Long press to rename, change volume, or delete."))
        }
        // Pegangan: tarik ke bawah untuk memperbesar, ke atas untuk memperkecil.
        if (!small) Box(Modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { ui.edit().putFloat("dock_h", dockHeight).apply() },
                onDragCancel = { ui.edit().putFloat("dock_h", dockHeight).apply() }) { change, amount ->
                change.consume()
                dockHeight = (dockHeight + amount / density).coerceIn(160f, 700f)
            }
        }, Alignment.Center) {
            Box(Modifier.size(width = 48.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(BarsilColors.Muted))
        }
    }
    }

    editing?.let { pad ->
        EditPadDialog(pad,
            onSave = { updated ->
                pads = pads.map { if (it.id == updated.id) updated else it }
                repo.save(pads); editing = null
            },
            onDelete = {
                SoundboardPlayer.stop(pad.id)
                repo.remove(pad)
                pads = pads.filter { it.id != pad.id }
                repo.save(pads); editing = null
            },
            onClose = { editing = null })
    }
}

@Composable
private fun PadButton(pad: SoundPad, color: Color, active: Boolean, modifier: Modifier, onTap: () -> Unit, onHold: () -> Unit) {
    Box(
        modifier.height(64.dp).clip(RoundedCornerShape(14.dp))
            .background(if (active) color else color.copy(alpha = 0.35f))
            .pointerInput(pad) { detectTapGestures(onTap = { onTap() }, onLongPress = { onHold() }) },
        Alignment.Center
    ) {
        Text(pad.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(6.dp))
    }
}

@Composable
private fun EditPadDialog(pad: SoundPad, onSave: (SoundPad) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var name by remember(pad.id) { mutableStateOf(pad.name) }
    var vol by remember(pad.id) { mutableFloatStateOf(pad.volume) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Ubah suara", "Edit sound")) },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(24) }, singleLine = true, label = { Text(tr("Nama tombol", "Button name")) })
                Spacer(Modifier.height(12.dp))
                Text("Volume ${(vol * 100).toInt()}%")
                Slider(vol, { vol = it }, valueRange = 0.1f..1f)
            }
        },
        confirmButton = { TextButton({ onSave(pad.copy(name = name.ifBlank { pad.name }, volume = vol)) }) { Text(tr("Simpan", "Save")) } },
        dismissButton = {
            TextButton(onDelete, colors = ButtonDefaults.textButtonColors(contentColor = BarsilColors.Live)) { Text(tr("Hapus", "Delete")) }
        }
    )
}
