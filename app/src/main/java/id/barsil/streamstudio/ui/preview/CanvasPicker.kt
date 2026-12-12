package id.barsil.streamstudio.ui.preview

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Dua tombol besar untuk memilih arah siaran. [portrait] null = pengaturan belum terbaca. */
@Composable
fun CanvasPicker(portrait: Boolean?, enabled: Boolean, onPick: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            FilterChip(portrait == true, { onPick(true) }, { Text("Potret (HP berdiri)") },
                Modifier.weight(1f), enabled = enabled)
            FilterChip(portrait == false, { onPick(false) }, { Text("Lanskap (HP miring)") },
                Modifier.weight(1f), enabled = enabled)
        }
        if (!enabled) Text("Hentikan siaran untuk mengganti arah.", color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Selama layar Studio terbuka, layar dikunci mengikuti arah siaran (hanya untuk scene kamera HP),
 * jadi pengguna otomatis memegang HP dengan benar. Di tab lain layar kembali bebas.
 */
@Composable
fun OrientationLock(camera: Boolean, portrait: Boolean?) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity, camera, portrait) {
        activity?.requestedOrientation = when {
            !camera || portrait == null -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}
