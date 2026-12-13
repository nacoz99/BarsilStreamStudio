package id.barsil.streamstudio.ui.donasi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.LocalBarInset
import id.barsil.streamstudio.ui.theme.*

private val Verified = Color(0xFF22C55E)

private fun ago(t: Long): String {
    val m = ((System.currentTimeMillis() - t) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> tr("baru saja", "just now")
        m < 60 -> tr("$m menit lalu", "$m min ago")
        m < 1440 -> tr("${m / 60} jam lalu", "${m / 60} h ago")
        else -> tr("${m / 1440} hari lalu", "${m / 1440} days ago")
    }
}

private fun howTo(p: DonationPlatform): String = when (p) {
    DonationPlatform.SOCIABUZZ -> tr("Di Sociabuzz: TRIBE → Edit & Settings → Integrations → Webhook → ON, tempel link, lalu Test Notification.",
        "In Sociabuzz: TRIBE → Edit & Settings → Integrations → Webhook → ON, paste the link, then Test Notification.")
    else -> tr("Buka dashboard ${p.title}, cari menu Webhook atau Integrasi, tempel link ini, simpan, lalu kirim notifikasi tes dari sana.",
        "Open the ${p.title} dashboard, find the Webhook or Integration menu, paste this link, save, then send a test notification from there.")
}

@Composable
fun DonasiScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    remember { DonationRelay.init(ctx); true }
    val s by DonationRelay.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<DonationPlatform?>(null) }
    var resetting by remember { mutableStateOf<DonationPlatform?>(null) }
    var soundMenu by remember { mutableStateOf(false) }
    val pads = remember { SoundboardRepository(ctx.applicationContext).load() }
    val clip = LocalClipboardManager.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, tr("Kembali", "Back")) }
            Box(Modifier.weight(1f)) {
                ScreenHeader(tr("Integrasi Donasi", "Donation Integration")) {
                    val n = s.lastAt.size
                    StatusPill(tr("$n/${DonationPlatform.values().size} terverifikasi", "$n/${DonationPlatform.values().size} verified"),
                        if (n > 0) Verified else BarsilColors.Muted)
                }
            }
        }
        HintText(tr("Salin link webhook tiap platform ke dashboard platform itu. Tanpa token: link itu sendiri kuncinya, jadi jangan dibagikan atau tampil di siaran. Centang hijau muncul saat kiriman pertama masuk.",
            "Copy each platform's webhook link into that platform's dashboard. No token needed: the link itself is the key, so don't share it or show it on stream. The green check appears when the first delivery arrives."))

        DockPanel(tr("Relay donasi", "Donation relay")) {
            val on = s.status != RelayStatus.OFF
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (s.status) {
                    RelayStatus.ON -> tr("Tersambung", "Connected")
                    RelayStatus.CONNECTING -> tr("Menyambungkan…", "Connecting…")
                    RelayStatus.ERROR -> tr("Terputus, mencoba lagi…", "Disconnected, retrying…")
                    RelayStatus.OFF -> tr("Belum tersambung", "Not connected")
                }, Modifier.weight(1f), color = if (s.status == RelayStatus.ON) Verified else BarsilColors.Muted,
                    style = MaterialTheme.typography.titleSmall)
                Button({ if (on) DonationRelay.disconnect() else DonationRelay.connect(ctx) }, shape = RoundedCornerShape(10.dp)) {
                    Text(if (on) tr("Putuskan", "Disconnect") else tr("Sambungkan", "Connect"))
                }
            }
            SwitchRow(tr("Sambung otomatis saat Go Live", "Connect automatically on Go Live"), s.autoConnect, { DonationRelay.setAutoConnect(it) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Suara saat donasi", "Donation sound"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Box {
                    OutlinedButton({ soundMenu = true }, shape = RoundedCornerShape(10.dp)) {
                        Text(pads.firstOrNull { it.id == s.soundId }?.name ?: tr("Tidak ada", "None"))
                    }
                    DropdownMenu(soundMenu, { soundMenu = false }) {
                        DropdownMenuItem({ Text(tr("Tidak ada", "None")) }, { DonationRelay.setSound(null); soundMenu = false })
                        pads.forEach { p -> DropdownMenuItem({ Text(p.name) }, { DonationRelay.setSound(p.id); soundMenu = false }) }
                    }
                }
            }
            if (pads.isEmpty()) HintText(tr("Tambahkan suara di Soundboard dulu agar bisa dipilih di sini.", "Add a sound in the Soundboard first to pick it here."))
        }

        DonationPlatform.values().forEach { p ->
            val last = s.lastAt[p]
            val link = s.links[p] ?: ""
            val shape = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(BarsilColors.Panel)
                .border(1.dp, if (last != null) Verified.copy(alpha = 0.5f) else BarsilColors.Line, shape)) {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == p) null else p }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Color(p.color)), Alignment.Center) {
                        Text(p.title.take(2), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Setup ${p.title}", style = MaterialTheme.typography.titleSmall)
                        Text(if (last != null) tr("Terverifikasi · donasi terakhir ${ago(last)}", "Verified · last donation ${ago(last)}")
                            else tr("Link siap · tempel di dashboard", "Link ready · paste it in the dashboard"),
                            color = if (last != null) Verified else BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (last != null) Verified else BarsilColors.Line))
                    Icon(if (open == p) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
                if (open == p) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Sebagian link disamarkan supaya tidak terbaca bila layar ikut tersiar.
                    Text(link.dropLast(14) + "••••••••••••••", style = MaterialTheme.typography.bodySmall)
                    Button({ clip.setText(AnnotatedString(link)) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                        Text(tr("SALIN LINK WEBHOOK", "COPY WEBHOOK LINK"))
                    }
                    HintText(howTo(p))
                    Row {
                        TextButton({ DonationRelay.sendTest(ctx, p) }) { Text(tr("Tes relay", "Test relay")) }
                        TextButton({ resetting = p }) { Text(tr("Ganti link", "New link"), color = BarsilColors.Live) }
                    }
                }
            }
        }

        DockPanel(tr("Donasi masuk", "Incoming donations")) {
            if (s.history.isEmpty()) HintText(tr("Belum ada donasi.", "No donations yet."))
            s.history.take(10).forEach { d ->
                Column {
                    Text(d.name + (if (d.amount > 0) " · " + DonationRelay.rupiah(d.amount) else ""), style = MaterialTheme.typography.titleSmall)
                    if (d.message.isNotEmpty()) Text(d.message, style = MaterialTheme.typography.bodySmall)
                    HintText(d.platform.title + " · " + ago(d.time) + if (d.test) tr(" · percobaan", " · test") else "")
                }
            }
        }
    }

    resetting?.let { p ->
        AlertDialog(onDismissRequest = { resetting = null },
            title = { Text(tr("Ganti link ${p.title}?", "New ${p.title} link?")) },
            text = { Text(tr("Link lama tidak dipakai lagi. Anda harus menempel link baru di dashboard ${p.title}.", "The old link stops being used. You must paste the new one into the ${p.title} dashboard.")) },
            confirmButton = { TextButton({ DonationRelay.resetLink(p); resetting = null }) { Text(tr("GANTI", "REPLACE")) } },
            dismissButton = { TextButton({ resetting = null }) { Text(tr("BATAL", "CANCEL")) } })
    }
}
