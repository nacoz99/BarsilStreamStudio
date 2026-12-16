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
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

private const val WA_NUMBER = "62895626900570"
private const val TG_USER = "anandaael"

private fun openLink(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "Tidak ada aplikasi untuk membuka tautan ini.", Toast.LENGTH_SHORT).show()
    }
}

/** Kartu kontak admin: tombol langsung membuka WhatsApp atau Telegram. */
@Composable
fun ContactAdminCard() {
    val ctx = LocalContext.current
    val me by Account.user.collectAsState()
    DockPanel(tr("Hubungi admin", "Contact admin")) {
        Text(tr("Gratis: 3 scene, 7 elemen per scene, 4 transisi bawaan. Hubungi admin untuk Pro, bantuan, atau saran.",
            "Free: 3 scenes, 7 elements per scene, 4 built-in transitions. Contact the admin for Pro, help, or feedback."),
            color = BarsilColors.Muted)
        Button({
            val u = me
            val hello = if (u != null)
                tr("Halo admin, saya pengguna Barsil Stream Studio.\nID: ${u.publicId}\nEmail: ${u.email}",
                    "Hi admin, I'm a Barsil Stream Studio user.\nID: ${u.publicId}\nEmail: ${u.email}")
            else tr("Halo admin, saya pengguna Barsil Stream Studio.", "Hi admin, I'm a Barsil Stream Studio user.")
            openLink(ctx, "https://wa.me/$WA_NUMBER?text=" + Uri.encode(hello))
        }, Modifier.fillMaxWidth()) { Text("WHATSAPP") }
        OutlinedButton({ openLink(ctx, "https://t.me/$TG_USER") }, Modifier.fillMaxWidth()) { Text("TELEGRAM") }
    }
}
