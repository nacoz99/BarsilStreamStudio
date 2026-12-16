package id.barsil.streamstudio.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import id.barsil.streamstudio.data.Account
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Akun Google, ID untuk aktivasi Pro, dan status Pro. */
@Composable
fun AccountCard() {
    val ctx = LocalContext.current
    val user by Account.user.collectAsState()
    val pro by Account.pro.collectAsState()
    val me = user ?: return
    val active = pro.activeNow()

    DockPanel(tr("Akun & Pro", "Account & Pro")) {
        Text(me.name.ifBlank { me.email }, style = MaterialTheme.typography.titleMedium)
        if (me.name.isNotBlank()) Text(me.email, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BarsilColors.PanelHigh).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("ID kamu", "Your ID"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                Text(me.publicId, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            TextButton({
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("ID", me.publicId))
                Toast.makeText(ctx, tr("ID disalin", "ID copied"), Toast.LENGTH_SHORT).show()
            }) { Text(tr("SALIN", "COPY")) }
        }

        Surface(shape = RoundedCornerShape(50), color = if (active) BarsilColors.Accent else BarsilColors.PanelHigh) {
            Text(
                when {
                    !active -> tr("GRATIS", "FREE")
                    pro.until == null -> "PRO"
                    else -> "PRO · " + tr("sampai ", "until ") + SimpleDateFormat("d MMM yyyy", Locale("id")).format(Date(pro.until!!)),
                },
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp), fontWeight = FontWeight.Bold,
                color = if (active) Color.White else BarsilColors.Muted, style = MaterialTheme.typography.labelLarge)
        }

        if (!active) Button({
            val text = tr("Halo, saya mau mengaktifkan Pro di Barsil Stream Studio.\nID: ${me.publicId}\nEmail: ${me.email}",
                "Hi, I'd like to activate Pro in Barsil Stream Studio.\nID: ${me.publicId}\nEmail: ${me.email}")
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        }, Modifier.fillMaxWidth()) { Text(tr("KIRIM ID KE ADMIN UNTUK AKTIVASI PRO", "SEND ID TO ADMIN TO ACTIVATE PRO")) }

        OutlinedButton({
            GoogleSignIn.getClient(ctx, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut()
            Account.signOut()
        }, Modifier.fillMaxWidth()) { Text(tr("KELUAR", "SIGN OUT")) }
    }
}

/** Dipakai untuk mengunci fitur: tampilkan [content] bila Pro, selain itu kartu ajakan. */
@Composable
fun ProGate(featureName: String, content: @Composable () -> Unit) {
    val pro by Account.pro.collectAsState()
    if (pro.activeNow()) content()
    else DockPanel("$featureName · PRO") {
        Text(tr("Fitur ini khusus pengguna Pro. Buka Settings → Akun & Pro untuk mengaktifkannya.",
            "This feature is for Pro users. Open Settings → Account & Pro to activate it."), color = BarsilColors.Muted)
    }
}
