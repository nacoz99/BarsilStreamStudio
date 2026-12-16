package id.barsil.streamstudio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import id.barsil.streamstudio.R
import id.barsil.streamstudio.data.Account
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors

private fun googleClient(ctx: android.content.Context) = GoogleSignIn.getClient(ctx,
    GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(ctx.getString(R.string.default_web_client_id)).requestEmail().build())

/** Aplikasi baru terbuka setelah pengguna masuk dengan Google. Sesinya diingat, jadi login hanya sekali. */
@Composable
fun LoginGate(content: @Composable () -> Unit) {
    val ready by Account.ready.collectAsState()
    val user by Account.user.collectAsState()
    when {
        !ready -> Box(Modifier.fillMaxSize().background(BarsilColors.Background), Alignment.Center) { CircularProgressIndicator() }
        user == null -> LoginScreen()
        else -> content()
    }
}

@Composable
private fun LoginScreen() {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
            val credential = GoogleAuthProvider.getCredential(account.idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(credential).addOnCompleteListener { t ->
                busy = false
                if (!t.isSuccessful) error = tr("Login gagal: ", "Sign-in failed: ") + (t.exception?.localizedMessage ?: "")
            }
        } catch (e: ApiException) {
            busy = false
            // 12501 = pengguna menutup jendela pilih akun.
            if (e.statusCode != 12501) error = tr("Login gagal (kode ${e.statusCode}). Periksa internet, lalu coba lagi.",
                "Sign-in failed (code ${e.statusCode}). Check your internet and try again.")
        }
    }

    Column(Modifier.fillMaxSize().background(BarsilColors.Background).systemBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(BarsilColors.Accent), Alignment.Center) {
            Text("B", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(20.dp))
        Text("Barsil Stream Studio", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(tr("Masuk dengan Google untuk mulai. Akun dipakai untuk mengaktifkan fitur Pro.",
            "Sign in with Google to get started. Your account is used to activate Pro features."),
            color = BarsilColors.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        Button({
            error = null; busy = true
            val client = googleClient(ctx)
            // signOut dulu supaya daftar akun Google selalu ditampilkan.
            client.signOut().addOnCompleteListener { launcher.launch(client.signInIntent) }
        }, Modifier.fillMaxWidth().height(54.dp), enabled = !busy, shape = RoundedCornerShape(14.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(tr("MASUK DENGAN GOOGLE", "SIGN IN WITH GOOGLE"), fontWeight = FontWeight.Bold)
        }
        error?.let { Text(it, Modifier.padding(top = 12.dp), color = BarsilColors.Live, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall) }
    }
}
