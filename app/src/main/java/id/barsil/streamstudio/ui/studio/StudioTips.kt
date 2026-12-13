package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel

/**
 * Pengingat tetap di bagian paling bawah Studio: izin yang dibutuhkan dan cara supaya siaran tidak lag.
 * Sengaja bukan bagian dari tata letak Studio, jadi tidak bisa disembunyikan.
 */
@Composable
fun StudioTips() {
    val ctx = LocalContext.current
    // Status izin diperiksa ulang setiap kembali ke aplikasi (misalnya dari halaman pengaturan HP).
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var asked by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        // Ditolak permanen: Android tidak menampilkan dialog lagi, jadi buka halaman izin aplikasi.
        val activity = ctx as? Activity
        if (!granted && activity != null && !activity.shouldShowRequestPermissionRationale(asked))
            openSettings(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }
    fun request(permission: String) { asked = permission; ask.launch(permission) }
    fun has(permission: String) = ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

    val mic = remember(refresh) { has(Manifest.permission.RECORD_AUDIO) }
    val camera = remember(refresh) { has(Manifest.permission.CAMERA) }
    val notif = remember(refresh) { Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS) }
    val overlay = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val battery = remember(refresh) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }

    DockPanel("Agar siaran lancar") {
        Text("Aktifkan semua izin ini sebelum mulai live:", style = MaterialTheme.typography.bodyMedium)
        PermissionRow("Mikrofon", "Supaya suara Anda terdengar", mic) { request(Manifest.permission.RECORD_AUDIO) }
        PermissionRow("Kamera", "Untuk kamera depan, belakang, dan webcam", camera) { request(Manifest.permission.CAMERA) }
        if (Build.VERSION.SDK_INT >= 33)
            PermissionRow("Notifikasi", "Status siaran di bilah notifikasi", notif) { request(Manifest.permission.POST_NOTIFICATIONS) }
        // APK dari luar Play Store: Android 13+ bisa memblokir izin ini sampai "setelan terbatas" diizinkan.
        // Status setelan itu tidak bisa dibaca aplikasi, jadi barisnya tampil selama izin overlay belum aktif.
        if (Build.VERSION.SDK_INT >= 33 && !overlay)
            PermissionRow("Izinkan setelan terbatas",
                "Kalau izin di bawah abu-abu atau diblokir: tekan BUKA, ketuk ⋮ kanan atas, pilih Izinkan setelan terbatas",
                false, "BUKA") { openSettings(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
        PermissionRow("Tampil di atas aplikasi lain", "Untuk chat melayang saat main game", overlay) {
            openSettings(ctx, Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }
        PermissionRow("Akses baterai tak terbatas", "Pilih Izinkan supaya siaran tidak dimatikan HP di latar belakang", battery) {
            // Dialog Izinkan langsung; kalau HP tidak punya, buka daftar pengaturannya.
            if (!openSettings(ctx, Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS))
                openSettings(ctx, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, withPackage = false) }

        HorizontalDivider()
        Text("Supaya tidak lag:", style = MaterialTheme.typography.bodyMedium)
        listOf(
            "Setelah posisi overlay diatur, matikan pratinjau lewat ikon mata.",
            "HP panas atau gambar patah-patah: pakai Mode adem di Settings (720p, 30 FPS).",
            "Bitrate jangan lebih dari sekitar 70% kecepatan upload internet Anda.",
            "Tutup aplikasi lain yang tidak dipakai dan matikan penghemat baterai.",
            "Sembunyikan widget URL, video, dan overlay yang tidak dipakai.",
            "Jaga HP tetap dingin: lepas casing atau pakai cooler, apalagi untuk 1080p 60 FPS.",
            "Saat diminta izin rekam layar, pilih Seluruh layar."
        ).forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", color = BarsilColors.Cyan)
                Text(it, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PermissionRow(title: String, hint: String, on: Boolean, action: String = "AKTIFKAN", onEnable: () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (on) Icons.Default.CheckCircle else Icons.Default.Warning, if (on) "Aktif" else "Belum aktif",
            Modifier.size(20.dp), tint = if (on) Color(0xFF10B981) else Color(0xFFF59E0B))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (!on) TextButton(onEnable) { Text(action) }
    }

private fun openSettings(ctx: Context, action: String, withPackage: Boolean = true): Boolean {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (withPackage) intent.data = Uri.parse("package:${ctx.packageName}")
    return runCatching { ctx.startActivity(intent) }.isSuccess
}
