package id.barsil.streamstudio.ui.studio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/** Jam per detik. Hanya composable yang membaca nilainya yang digambar ulang, bukan seluruh layar. [active] false = berhenti berdetak. */
@Composable
fun rememberNowMs(active: Boolean = true): State<Long> = produceState(System.currentTimeMillis(), active) {
    value = System.currentTimeMillis()
    while (active) { delay(1000); value = System.currentTimeMillis() }
}
