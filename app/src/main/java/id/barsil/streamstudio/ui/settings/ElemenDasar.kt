package id.barsil.streamstudio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.data.SceneRepository
import id.barsil.streamstudio.data.SourceType
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private sealed interface Aksi {
    /** Menambahkan source ke scene yang sedang aktif. */
    data class Tambah(val type: SourceType, val judul: String = "") : Aksi
    /** Membuka tab Audio. */
    object BukaAudio : Aksi
    /** Fitur belum dibuat: tampil redup dan tidak bisa diketuk. */
    object Segera : Aksi
}

private class Elemen(val emoji: String, val nama: String, val aksi: Aksi)

private val ELEMEN = listOf(
    Elemen("📝", "Teks", Aksi.Tambah(SourceType.TEXT)),
    Elemen("🖼️", "Gambar", Aksi.Tambah(SourceType.IMAGE)),
    Elemen("🎥", "Video", Aksi.Segera),
    Elemen("🔷", "Bentuk", Aksi.Segera),
    Elemen("➖", "Pembatas", Aksi.Segera),
    Elemen("📷", "Kamera", Aksi.Tambah(SourceType.CAMERA_BACK)),
    Elemen("🔌", "Webcam USB (OTG)", Aksi.Tambah(SourceType.CAMERA_USB)),
    Elemen("📱", "Share Screen", Aksi.Tambah(SourceType.SCREEN)),
    Elemen("👥", "Friend Cam", Aksi.Segera),
    Elemen("🔗", "Embed / URL", Aksi.Tambah(SourceType.BROWSER, "Embed / URL")),
    Elemen("🏃", "Teks Berjalan", Aksi.Segera),
    Elemen("🎧", "Song Request", Aksi.Segera),
    Elemen("🎤", "Lyrics", Aksi.Segera),
    Elemen("🔊", "Audio", Aksi.BukaAudio),
)

/** Kumpulan elemen dasar, gaya sama dengan aplikasi referensi. Ketuk untuk menambah ke scene aktif. */
@Composable
fun ElemenDasar(onOpenSources: () -> Unit, onOpenAudio: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Elemen Dasar", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
        Text("Ketuk untuk menambahkan ke scene yang sedang aktif. Yang redup belum tersedia.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        ELEMEN.chunked(3).forEach { baris ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                baris.forEach { e ->
                    val aktif = e.aksi !is Aksi.Segera
                    Column(
                        Modifier.weight(1f).heightIn(min = 92.dp).clip(RoundedCornerShape(14.dp))
                            .background(BarsilColors.Panel).alpha(if (aktif) 1f else 0.4f)
                            .clickable(enabled = aktif) {
                                when (val a = e.aksi) {
                                    is Aksi.Tambah -> scope.launch {
                                        val repo = SceneRepository(ctx)
                                        val st = repo.state.first()
                                        repo.addSource(st.activeId, a.type, a.judul)
                                        val scene = st.scenes.first { it.id == st.activeId }
                                        info = "${e.nama} ditambahkan ke ${scene.name}."
                                    }
                                    Aksi.BukaAudio -> onOpenAudio()
                                    Aksi.Segera -> {}
                                }
                            }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(e.emoji, fontSize = 26.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(e.nama, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        if (!aktif) Text("Segera", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                repeat(3 - baris.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        info?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), color = BarsilColors.Cyan, style = MaterialTheme.typography.bodySmall)
                TextButton(onOpenSources) { Text("BUKA SOURCES") }
            }
        }
    }
}
