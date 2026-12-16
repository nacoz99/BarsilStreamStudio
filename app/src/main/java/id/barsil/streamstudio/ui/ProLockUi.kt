package id.barsil.streamstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import id.barsil.streamstudio.data.Account

/** True bila akun Pro aktif. Tampilan ikut diperbarui begitu status Pro berubah. */
@Composable
fun rememberPro(): Boolean {
    val p by Account.pro.collectAsState()
    return p.activeNow()
}
