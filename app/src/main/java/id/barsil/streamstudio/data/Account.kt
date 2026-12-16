package id.barsil.streamstudio.data

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Akun yang sedang masuk. [publicId] adalah ID pendek yang dikirim pengguna ke admin untuk aktivasi Pro. */
data class AccountInfo(val uid: String, val email: String, val name: String, val publicId: String)

/** Status Pro dari Firestore. [until] kosong = Pro tanpa batas waktu. */
data class ProStatus(val enabled: Boolean = false, val until: Long? = null) {
    fun activeNow() = enabled && (until == null || until > System.currentTimeMillis())
}

/**
 * Login Google (lewat Firebase) dan status Pro per akun.
 *
 * Dokumen Firestore `users/{uid}`: email, name, publicId, pro (boolean), proUntil (timestamp, opsional), createdAt, lastLogin.
 * Aplikasi hanya boleh membaca dokumennya sendiri; `pro` diubah admin lewat Firebase Console.
 */
object Account {
    private val _user = MutableStateFlow<AccountInfo?>(null)
    val user: StateFlow<AccountInfo?> = _user
    private val _pro = MutableStateFlow(ProStatus())
    val pro: StateFlow<ProStatus> = _pro
    /** false sampai Firebase selesai memeriksa apakah sudah pernah login. */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    private var started = false
    private var listener: ListenerRegistration? = null
    private var appCtx: Context? = null

    private fun prefs() = appCtx!!.getSharedPreferences("account", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        if (started) return
        started = true
        appCtx = ctx.applicationContext
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            val u = auth.currentUser
            listener?.remove(); listener = null
            if (u == null) {
                _user.value = null; _pro.value = ProStatus()
            } else {
                val info = AccountInfo(u.uid, u.email.orEmpty(), u.displayName.orEmpty(), "BSS-" + u.uid.take(6).uppercase())
                _user.value = info
                // Status terakhir yang diketahui dipakai dulu, supaya pengguna Pro tidak kehilangan fitur saat offline.
                _pro.value = ProStatus(prefs().getBoolean("pro_${u.uid}", false),
                    prefs().getLong("until_${u.uid}", 0L).takeIf { it > 0 })
                watch(info)
            }
            _ready.value = true
        }
    }

    private fun watch(info: AccountInfo) {
        val doc = FirebaseFirestore.getInstance().collection("users").document(info.uid)
        doc.get().addOnSuccessListener { snap ->
            if (!snap.exists()) {
                doc.set(mapOf("email" to info.email, "name" to info.name, "publicId" to info.publicId,
                    "pro" to false, "createdAt" to FieldValue.serverTimestamp()))
            } else {
                doc.update(mapOf("email" to info.email, "name" to info.name, "lastLogin" to FieldValue.serverTimestamp()))
            }
        }
        listener = doc.addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
            val until = (snap.get("proUntil") as? Timestamp)?.toDate()?.time
            val status = ProStatus(snap.getBoolean("pro") == true, until)
            _pro.value = status
            prefs().edit().putBoolean("pro_${info.uid}", status.enabled).putLong("until_${info.uid}", until ?: 0L).apply()
        }
    }

    fun signOut() { FirebaseAuth.getInstance().signOut() }
}
