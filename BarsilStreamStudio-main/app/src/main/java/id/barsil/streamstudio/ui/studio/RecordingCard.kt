package id.barsil.streamstudio.ui.studio

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.RecInfo
import id.barsil.streamstudio.data.RecordingStore
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Hasil rekaman terakhir: putar, bagikan, atau hapus. Hanya tampil saat tidak ada siaran/rekaman berjalan. */
@Composable
fun RecordingCard(busy: Boolean) {
    val ctx = LocalContext.current
    val last by RecordingStore.last.collectAsStateWithLifecycle()
    val note by RecordingStore.note.collectAsStateWithLifecycle()
    if (busy) return
    note?.let { n ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(n, Modifier.weight(1f), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            TextButton({ RecordingStore.clearNote() }) { Text("OK") }
        }
    }
    val rec: RecInfo = last ?: return
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(12.dp), color = BarsilColors.Panel) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Rekaman terakhir", "Latest recording"), fontWeight = FontWeight.Bold, color = BarsilColors.Cyan,
                style = MaterialTheme.typography.labelLarge)
            val sec = rec.durationMs / 1000
            val mb = rec.sizeBytes / 1_048_576.0
            Text(rec.name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            Text("%02d:%02d · %.1f MB".format(sec / 60, sec % 60, mb) +
                if (rec.inGallery) tr(" · di galeri (Movies/BarsilStreamStudio)", " · in gallery (Movies/BarsilStreamStudio)")
                else tr(" · di folder aplikasi", " · in the app folder"),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            if (rec.inGallery) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(rec.uri), "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }, Modifier.weight(1f).height(40.dp), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("PUTAR", "PLAY"))
                }
                OutlinedButton({
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(rec.uri))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }, Modifier.weight(1f).height(40.dp), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("BAGIKAN", "SHARE"))
                }
                IconButton({ confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Hapus", "Delete"), tint = BarsilColors.Live) }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Hapus rekaman?", "Delete the recording?")) },
        text = { Text(tr("File video ini akan dihapus dari HP.", "This video file will be deleted from the phone.")) },
        confirmButton = { TextButton({ RecordingStore.delete(ctx, rec); confirmDelete = false }) { Text(tr("HAPUS", "DELETE"), color = BarsilColors.Live) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("BATAL", "CANCEL")) } })
}
