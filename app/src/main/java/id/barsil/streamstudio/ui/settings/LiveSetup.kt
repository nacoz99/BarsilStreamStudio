package id.barsil.streamstudio.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.data.DestPhase
import id.barsil.streamstudio.data.LiveDest
import id.barsil.streamstudio.data.LiveDestinations
import id.barsil.streamstudio.data.LiveStatus
import id.barsil.streamstudio.data.ProLock
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText
import id.barsil.streamstudio.ui.theme.ScreenHeader
import id.barsil.streamstudio.ui.theme.StatusPill

private val Warn = Color(0xFFF59E0B)
private val Good = Color(0xFF10B981)

/** Judul layar dengan lencana status di kanan, sama seperti judul tab lainnya. */
@Composable
fun LiveSetupHeader(chip: String) {
    ScreenHeader(tr("Setelan Live", "Live setup")) { StatusPill(chip, BarsilColors.Accent) }
}

private fun hostOf(url: String) = url.substringAfter("://").substringBefore('/').substringBefore(':')

/** Daftar tujuan siaran dengan kotak centang, ringkasan upload, dan tombol Atur otomatis. */
@Composable
fun DestinationsSection(streaming: Boolean, perDestMbps: Float, onChanged: () -> Unit, onAuto: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val list by LiveDestinations.list.collectAsState()
    val status by LiveStatus.dests.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    var autoInfo by remember { mutableStateOf(false) }
    val selected = list.count { it.selected }

    DockPanel(tr("Tujuan siaran", "Destinations") + " · " + tr("$selected dipilih", "$selected selected")) {
        list.forEachIndexed { i, d ->
            key(d.id) {
                if (i > 0) HorizontalDivider(color = BarsilColors.Line)
                DestRow(d, if (streaming) status[d.id] else null,
                    onToggle = {
                        when {
                            streaming -> Toast.makeText(ctx, tr("Hentikan siaran dulu untuk mengubah tujuan.", "Stop the stream first to change destinations."), Toast.LENGTH_SHORT).show()
                            d.selected -> { LiveDestinations.update(ctx, d.id) { it.copy(selected = false) }; onChanged() }
                            !d.ready -> editing = d.id
                            ProLock.canAddDestination(ctx, selected) -> { LiveDestinations.update(ctx, d.id) { it.copy(selected = true) }; onChanged() }
                        }
                    },
                    onEdit = {
                        if (streaming) Toast.makeText(ctx, tr("Hentikan siaran dulu untuk mengubah tujuan.", "Stop the stream first to change destinations."), Toast.LENGTH_SHORT).show()
                        else editing = d.id
                    })
            }
        }
        val n = list.count { it.selected && it.ready }
        HintText(
            if (n == 0) tr("Belum ada tujuan yang siap", "No destination is ready yet")
            else tr("$n tujuan", "$n destinations") + " · " + tr("butuh upload ± ", "needs upload ± ") + "%.1f Mbps".format(n * perDestMbps))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onAuto, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.5.dp, BarsilColors.Accent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = BarsilColors.Accent)) {
                Icon(Icons.Default.AutoFixHigh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Atur otomatis", "Auto setup"), fontWeight = FontWeight.Bold)
            }
            IconButton({ autoInfo = true }) { Icon(Icons.Default.Info, tr("Info", "Info"), tint = BarsilColors.Muted) }
        }
    }

    editing?.let { id ->
        list.firstOrNull { it.id == id }?.let { d ->
            DestDialog(d, onDismiss = { editing = null },
                onSave = { nd ->
                    LiveDestinations.update(ctx, nd.id) { nd.copy(selected = it.selected || ProLock.canAddDestination(ctx, selected)) }
                    editing = null; onChanged()
                },
                onClear = {
                    LiveDestinations.update(ctx, d.id) { it.copy(key = "", selected = false, rejectedTail = "") }
                    editing = null; onChanged()
                })
        }
    }
    if (autoInfo) AlertDialog(onDismissRequest = { autoInfo = false },
        title = { Text(tr("Atur otomatis", "Auto setup")) },
        text = { Text(tr(
            "Bitrate video disesuaikan dengan jumlah tujuan. Satu video yang sama dikirim ke setiap platform, jadi kebutuhan upload dikali jumlah tujuan. " +
                "Patokan yang dipakai total sekitar 8 Mbps; bila internet Anda lebih kencang, naikkan bitrate sendiri di bagian Video.",
            "The video bitrate is adjusted to the number of destinations. The same video is sent to every platform, so the upload needed is multiplied by the number of destinations. " +
                "The target is about 8 Mbps in total; if your internet is faster, raise the bitrate yourself in the Video section.")) },
        confirmButton = { TextButton({ autoInfo = false }) { Text("OK") } })
}

@Composable
private fun DestRow(d: LiveDest, phase: DestPhase?, onToggle: () -> Unit, onEdit: () -> Unit) {
    val p = LiveDestinations.platform(d.platform)
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(d.selected, { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = BarsilColors.Accent, uncheckedColor = BarsilColors.Muted))
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(p.color)), Alignment.Center) {
            Text(p.code, color = if (p.darkText) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val keyTxt = "•••• " + d.keyTail
            val (text, color) = when {
                d.selected && phase == DestPhase.LIVE -> tr("Tersambung", "Connected") to Good
                d.selected && phase == DestPhase.CONNECTING -> tr("Menghubungkan…", "Connecting…") to BarsilColors.Muted
                d.selected && phase == DestPhase.RECONNECTING -> tr("Menyambung ulang…", "Reconnecting…") to Warn
                d.selected && phase == DestPhase.FAILED -> tr("Gagal terhubung — cek stream key", "Could not connect — check the stream key") to Warn
                d.rejectedTail.isNotEmpty() && d.rejectedTail == d.keyTail ->
                    tr("Key $keyTxt ditolak ${p.name} di live terakhir — ganti stream key", "Key $keyTxt was rejected by ${p.name} in the last live — change the stream key") to Warn
                d.key.isNotBlank() ->
                    (if (p.keyOnly) tr("Stream key $keyTxt", "Stream key $keyTxt") else "${hostOf(d.url)} · key $keyTxt") to BarsilColors.Muted
                else -> (if (p.keyOnly) tr("Isi stream key", "Enter stream key") else tr("Isi server RTMP", "Enter RTMP server")) to BarsilColors.Muted
            }
            Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onEdit) { Text(tr("Atur", "Edit"), color = BarsilColors.Accent, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun DestDialog(d: LiveDest, onDismiss: () -> Unit, onSave: (LiveDest) -> Unit, onClear: () -> Unit) {
    val p = LiveDestinations.platform(d.platform)
    var url by remember(d.id) { mutableStateOf(d.url.ifBlank { p.server }) }
    var key by remember(d.id) { mutableStateOf(d.key) }
    var show by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(p.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(p.hintId, p.hintEn), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(url, { url = it; err = null }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Server RTMP", "RTMP server")) })
                OutlinedTextField(key, { key = it; err = null }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Stream key") },
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) } })
                err?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({
                val u = url.trim(); val k = key.filter { !it.isWhitespace() }
                when {
                    !(u.startsWith("rtmp://") || u.startsWith("rtmps://")) ->
                        err = tr("Server harus diawali rtmp:// atau rtmps://", "The server must start with rtmp:// or rtmps://")
                    k.isEmpty() -> err = tr("Stream key belum diisi.", "The stream key is empty.")
                    else -> onSave(d.copy(url = u, key = k, rejectedTail = ""))
                }
            }) { Text(tr("Simpan", "Save")) }
        },
        dismissButton = {
            Row {
                if (d.key.isNotBlank()) TextButton(onClear) { Text(tr("Hapus data", "Clear"), color = BarsilColors.Live) }
                TextButton(onDismiss) { Text(tr("Batal", "Cancel")) }
            }
        })
}

/** Bilah bawah: pengingat charger dan tombol Go Live (atau Stop saat sedang siaran). */
@Composable
fun GoLiveBar(streaming: Boolean, onGoLive: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    var info by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(BarsilColors.Panel)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Bolt, null, Modifier.size(18.dp), tint = BarsilColors.Accent)
            Text(tr("Colokkan charger selama live", "Keep the charger plugged in while live"), Modifier.weight(1f),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodyMedium)
            IconButton({ info = true }, Modifier.size(32.dp)) { Icon(Icons.Default.Info, null, tint = BarsilColors.Muted) }
        }
        Button(if (streaming) onStop else onGoLive, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp),
            colors = if (streaming) ButtonDefaults.buttonColors(containerColor = BarsilColors.Live, contentColor = Color.White)
                     else ButtonDefaults.buttonColors(containerColor = BarsilColors.Accent, contentColor = Color.White)) {
            Icon(if (streaming) Icons.Default.Stop else Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(if (streaming) tr("STOP", "STOP") else "GO LIVE", fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false },
        title = { Text(tr("Colokkan charger", "Plug in the charger")) },
        text = { Text(tr("Siaran memakai banyak tenaga dan membuat HP panas. Colokkan charger supaya baterai tidak habis di tengah live.",
            "Streaming uses a lot of power and heats up the phone. Plug in the charger so the battery does not run out mid-stream.")) },
        confirmButton = { TextButton({ info = false }) { Text("OK") } })
}
