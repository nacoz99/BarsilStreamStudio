package id.barsil.streamstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import id.barsil.streamstudio.data.Account
import id.barsil.streamstudio.data.ProLock

/** True bila akun Pro aktif. Tampilan ikut diperbarui begitu status Pro berubah. */
@Composable
fun rememberPro(): Boolean {
    val p by Account.pro.collectAsState()
    return p.activeNow()
}

/** True bila pengguna gratis sudah mencapai batas scene. */
@Composable
fun rememberAtSceneLimit(count: Int): Boolean = !rememberPro() && count >= ProLock.MAX_SCENES

/** True bila pengguna gratis sudah mencapai batas elemen dalam satu scene. */
@Composable
fun rememberAtSourceLimit(count: Int): Boolean = !rememberPro() && count >= ProLock.MAX_SOURCES
