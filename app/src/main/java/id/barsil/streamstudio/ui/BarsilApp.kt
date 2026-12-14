package id.barsil.streamstudio.ui

import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.preview.PreviewWidgetHost
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.update.UpdateDialog
import id.barsil.streamstudio.update.UpdateViewModel
import id.barsil.streamstudio.ui.audio.AudioScreen
import id.barsil.streamstudio.ui.chat.DockScreen
import id.barsil.streamstudio.ui.chat.KoneksiScreen
import id.barsil.streamstudio.ui.donasi.DonasiScreen
import id.barsil.streamstudio.ui.scenes.ScenesScreen
import id.barsil.streamstudio.ui.settings.SettingsScreen
import id.barsil.streamstudio.ui.sources.SourcesScreen
import id.barsil.streamstudio.ui.studio.StudioScreen
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.LocalBack
import id.barsil.streamstudio.ui.home.HomeScreen
import id.barsil.streamstudio.ui.analytics.AnalyticsScreen

private enum class Tab(val route: String, val icon: ImageVector, private val id: String, private val en: String) {
    Home("home", Icons.Default.Home, "Beranda", "Home"),
    Studio("studio", Icons.Default.Videocam, "Studio", "Studio"),
    Koneksi("koneksi", Icons.Default.Forum, "Koneksi", "Connect"),
    Analytics("analytics", Icons.Default.BarChart, "Analitik", "Analytics"),
    Settings("settings", Icons.Default.Settings, "Pengaturan", "Settings");

    val label: String get() = tr(id, en)
}

/** Tinggi ruang yang dipakai bar menu melayang di bawah layar. Dipakai tiap layar sebagai padding bawah. */
val LocalBarInset = compositionLocalOf { 0.dp }

@Composable
fun BarsilApp() {
    val nav = rememberNavController()
    val updater: UpdateViewModel = viewModel()
    PreviewWidgetHost()
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var crash by remember { mutableStateOf(id.barsil.streamstudio.data.CrashLog.read(appCtx)) }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    crash?.let { report ->
        AlertDialog(onDismissRequest = { id.barsil.streamstudio.data.CrashLog.dismiss(appCtx); crash = null },
            title = { Text(tr("Aplikasi tadi tertutup", "The app closed unexpectedly")) },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(tr("Kirim teks ini ke pengembang agar masalahnya bisa diperbaiki:", "Send this text to the developer so it can be fixed:"),
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Text(report, fontSize = 10.sp, lineHeight = 13.sp)
            } },
            confirmButton = { TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(report)) }) { Text(tr("SALIN", "COPY")) } },
            dismissButton = { TextButton({ id.barsil.streamstudio.data.CrashLog.dismiss(appCtx); crash = null }) { Text(tr("TUTUP", "CLOSE")) } })
    }
    UpdateDialog(updater)
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    Scaffold(containerColor = BarsilColors.Background) { pad ->
        Box(Modifier.fillMaxSize()) {
            // Isi layar memanjang sampai ke tepi bawah (terlihat di belakang bar, seperti Instagram);
            // tiap layar memberi ruang kosong di ujung bawah sebesar LocalBarInset supaya item terakhir tidak tertutup.
            val glass = BarsilColors.current.id == "glass"
            val barInset = (if (glass) 82.dp else 68.dp) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            // Layar di luar bar menu (dibuka dari Beranda) mendapat panah kembali.
            val back: (() -> Unit)? = if (current in listOf("scenes", "audio")) ({ nav.popBackStack(); Unit }) else null
            val go: (String) -> Unit = { route -> nav.navigate(route) { popUpTo("home"); launchSingleTop = true } }
            CompositionLocalProvider(LocalBarInset provides barInset, LocalBack provides back) {
                // Pindah tab langsung tanpa animasi. Bawaan NavHost adalah fade 700 ms yang membuat dua layar berat
                // digambar bersamaan, dan itulah yang terasa patah-patah.
                NavHost(nav, "home", Modifier.padding(top = pad.calculateTopPadding()).imePadding(),
                    enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None }) {
                    composable("home") { HomeScreen(go) }
                    composable("analytics") { AnalyticsScreen() }
                    composable("studio") { StudioScreen() }
                    composable("settings") { SettingsScreen(updater) }
                    composable("scenes") { ScenesScreen(onEditSources = { nav.navigate("sources") { popUpTo("home"); launchSingleTop = true } }) }
                    composable("sources") { SourcesScreen(onBack = { nav.popBackStack() }) }
                    composable("audio") { AudioScreen() }
                    composable("koneksi") { KoneksiScreen(onOpenDock = { nav.navigate("dock") { launchSingleTop = true } },
                        onOpenDonasi = { nav.navigate("donasi") { launchSingleTop = true } }) }
                    composable("donasi") { DonasiScreen(onBack = { nav.popBackStack() }) }
                    composable("dock") { DockScreen(onBack = { nav.popBackStack() }) }
                }
            }
            val tabs = Tab.values()
            val sel = tabs.indexOfFirst { current == it.route || (it == Tab.Koneksi && (current == "dock" || current == "donasi")) ||
                (it == Tab.Home && (current == "scenes" || current == "audio")) }
            // Editor Sources memakai layar penuh, jadi bar menu disembunyikan di sana.
            if (current != "sources") {
                val items = tabs.map { it.label to it.icon }
                val pick: (Int) -> Unit = { i -> go(tabs[i].route) }
                if (glass) GlassTabBar(items, sel, Modifier.align(Alignment.BottomCenter), pick)
                else FlatTabBar(items, sel, Modifier.align(Alignment.BottomCenter), pick)
            }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(tr("$name — belum diimplementasikan (tahap berikutnya)", "$name — not implemented yet (next stage)"), color = BarsilColors.Muted)
}
