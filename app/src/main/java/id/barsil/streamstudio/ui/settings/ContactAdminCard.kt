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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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

/** Satu baris tombol: langsung chat admin lewat WhatsApp atau Telegram, dengan ID dan email sudah terisi. */
@Composable
fun ContactAdminButtons() {
    val ctx = LocalContext.current
    val me by Account.user.collectAsState()
    val pro by Account.pro.collectAsState()
    val free = !pro.activeNow()
    val hello = if (free)
        tr("Halo admin, saya mau mengaktifkan Pro di Barsil Stream Studio.", "Hi admin, I'd like to activate Pro in Barsil Stream Studio.")
    else tr("Halo admin, saya pengguna Barsil Stream Studio.", "Hi admin, I'm a Barsil Stream Studio user.")
    val u = me
    val msg = if (u != null) hello + "\nID: ${u.publicId}\nEmail: ${u.email}" else hello

    Text(
        if (free) tr("Chat admin untuk aktivasi Pro. Gratis: 3 scene, 7 elemen per scene, 4 transisi.",
            "Chat the admin to activate Pro. Free: 3 scenes, 7 elements per scene, 4 transitions.")
        else tr("Chat admin untuk bantuan atau saran.", "Chat the admin for help or feedback."),
        color = BarsilColors.Muted
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ openLink(ctx, "https://wa.me/$WA_NUMBER?text=" + Uri.encode(msg)) }, Modifier.weight(1f)) { Text("WHATSAPP") }
        OutlinedButton({
            // Telegram tidak bisa mengisi pesan lewat tautan, jadi pesan disalin dan tinggal ditempel.
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("pesan", msg))
            Toast.makeText(ctx, tr("Pesan disalin. Tempel di chat Telegram.", "Message copied. Paste it in the Telegram chat."), Toast.LENGTH_LONG).show()
            openLink(ctx, "https://t.me/$TG_USER")
        }, Modifier.weight(1f)) { Text("TELEGRAM") }
    }
}
