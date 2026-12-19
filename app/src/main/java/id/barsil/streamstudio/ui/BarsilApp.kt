package id.barsil.streamstudio.ui

import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.data.LiveLauncher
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
import id.barsil.streamstudio.ui.song.SongRequestScreen
import id.barsil.streamstudio.ui.song.YouTubeMiniPlayerHost
import id.barsil.streamstudio.ui.sources.SourcesScreen
import id.barsil.streamstudio.ui.studio.StudioScreen
import id.barsil.streamstudio.ui.theme.BarsilColors

private enum class Tab(val route: String, val icon: ImageVector) {
    Studio("studio", Icons.Default.Videocam),
    Koneksi("koneksi", Icons.Default.Sensors),
    Scenes("scenes", Icons.Default.Layers),
    Sources("sources", Icons.Default.AddPhotoAlternate),
    Audio("audio", Icons.Default.GraphicEq),
    Settings("settings", Icons.Default.Settings);

    val label: String get() = if (this == Koneksi) tr("Koneksi", "Connect") else name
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
            val barInset = 82.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            CompositionLocalProvider(LocalBarInset provides barInset) {
                // Pindah tab langsung tanpa animasi. Bawaan NavHost adalah fade 700 ms yang membuat dua layar berat
                // digambar bersamaan, dan itulah yang terasa patah-patah.
                NavHost(nav, "studio", Modifier.padding(top = pad.calculateTopPadding()).imePadding(),
                    enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None }) {
                    composable("studio") { StudioScreen(onOpenSong = { nav.navigate("song") { launchSingleTop = true } }) }
                    composable("settings") { SettingsScreen(updater, onGoLive = {
                        LiveLauncher.requestStart()
                        nav.navigate("studio") { popUpTo("studio"); launchSingleTop = true }
                    }) }
                    composable("scenes") { ScenesScreen(onEditSources = { nav.navigate("sources") { popUpTo("studio"); launchSingleTop = true } }) }
                    composable("sources") { SourcesScreen(onBack = { nav.popBackStack() }) }
                    composable("audio") { AudioScreen() }
                    composable("koneksi") { KoneksiScreen(onOpenDock = { nav.navigate("dock") { launchSingleTop = true } },
                        onOpenDonasi = { nav.navigate("donasi") { launchSingleTop = true } }) }
                    composable("donasi") { DonasiScreen(onBack = { nav.popBackStack() }) }
                    composable("song") { SongRequestScreen(onBack = { nav.popBackStack() },
                        onConnect = { nav.navigate("koneksi") { popUpTo("studio"); launchSingleTop = true } }) }
                    composable("dock") { DockScreen(onBack = { nav.popBackStack() }) }
                }
            }
            YouTubeMiniPlayerHost(
                Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 90.dp)
            )
            val tabs = Tab.values()
            val sel = tabs.indexOfFirst { current == it.route || (it == Tab.Koneksi && (current == "dock" || current == "donasi")) ||
                (it == Tab.Studio && current == "song") }
            // Editor Sources memakai layar penuh, jadi bar menu disembunyikan di sana.
            val onTab: (Int) -> Unit = { i -> nav.navigate(tabs[i].route) { popUpTo("studio"); launchSingleTop = true } }
            if (current != "sources") {
                LiquidTabBar(tabs.map { it.label to it.icon }, sel, Modifier.align(Alignment.BottomCenter), onTab)
            }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(tr("$name — belum diimplementasikan (tahap berikutnya)", "$name — not implemented yet (next stage)"), color = BarsilColors.Muted)
}
