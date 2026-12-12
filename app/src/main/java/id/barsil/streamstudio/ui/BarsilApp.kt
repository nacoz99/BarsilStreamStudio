package id.barsil.streamstudio.ui

import id.barsil.streamstudio.ui.preview.PreviewWidgetHost
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import id.barsil.streamstudio.update.UpdateState
import id.barsil.streamstudio.update.UpdateViewModel
import id.barsil.streamstudio.ui.audio.AudioScreen
import id.barsil.streamstudio.ui.chat.DockScreen
import id.barsil.streamstudio.ui.chat.KoneksiScreen
import id.barsil.streamstudio.ui.scenes.ScenesScreen
import id.barsil.streamstudio.ui.settings.SettingsScreen
import id.barsil.streamstudio.ui.sources.SourcesScreen
import id.barsil.streamstudio.ui.studio.StudioScreen
import id.barsil.streamstudio.ui.theme.BarsilColors

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Studio("studio", "Studio", Icons.Default.Videocam),
    Koneksi("koneksi", "Koneksi", Icons.Default.Sensors),
    Scenes("scenes", "Scenes", Icons.Default.Layers),
    Sources("sources", "Sources", Icons.Default.AddPhotoAlternate),
    Audio("audio", "Audio", Icons.Default.GraphicEq),
    Settings("settings", "Settings", Icons.Default.Settings)
}

/** Tinggi ruang yang dipakai bar menu melayang di bawah layar. Dipakai tiap layar sebagai padding bawah. */
val LocalBarInset = compositionLocalOf { 0.dp }

@Composable
fun BarsilApp() {
    val nav = rememberNavController()
    val updater: UpdateViewModel = viewModel()
    val upState by updater.state.collectAsStateWithLifecycle()
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { updater.check() }
    PreviewWidgetHost()
    (upState as? UpdateState.Available)?.let { a ->
        if (!dismissed) AlertDialog(onDismissRequest = { dismissed = true },
            title = { Text("Pembaruan tersedia") },
            text = { Text("Build ${a.code} sudah siap. Android akan menampilkan tombol Install setelah unduhan selesai.") },
            confirmButton = { TextButton({ updater.downloadAndInstall(a); dismissed = true }) { Text("UNDUH & PASANG") } },
            dismissButton = { TextButton({ dismissed = true }) { Text("NANTI") } })
    }
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    Scaffold(containerColor = BarsilColors.Background) { pad ->
        Box(Modifier.fillMaxSize()) {
            // Isi layar memanjang sampai ke tepi bawah (terlihat di belakang bar, seperti Instagram);
            // tiap layar memberi ruang kosong di ujung bawah sebesar LocalBarInset supaya item terakhir tidak tertutup.
            val barInset = 64.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            CompositionLocalProvider(LocalBarInset provides barInset) {
                NavHost(nav, "studio", Modifier.padding(top = pad.calculateTopPadding()).imePadding()) {
                    composable("studio") { StudioScreen() }
                    composable("settings") { SettingsScreen(updater) }
                    composable("scenes") { ScenesScreen() }
                    composable("sources") { SourcesScreen() }
                    composable("audio") { AudioScreen() }
                    composable("koneksi") { KoneksiScreen(onOpenDock = { nav.navigate("dock") { launchSingleTop = true } }) }
                    composable("dock") { DockScreen(onBack = { nav.popBackStack() }) }
                }
            }
            FloatingTabBar(current, Modifier.align(Alignment.BottomCenter)) { t ->
                nav.navigate(t.route) { popUpTo("studio"); launchSingleTop = true }
            }
        }
    }
}

/** Bar menu melayang ramping: ikon saja, tab aktif menampilkan label. Bisa digeser kiri-kanan bila tidak muat. */
@Composable
private fun FloatingTabBar(current: String?, modifier: Modifier = Modifier, onSelect: (Tab) -> Unit) {
    val tabs = Tab.values()
    val list = rememberLazyListState()
    val sel = tabs.indexOfFirst { current == it.route || (it == Tab.Koneksi && current == "dock") }
    LaunchedEffect(sel) { if (sel >= 0) list.animateScrollToItem(sel, scrollOffset = -80) }
    Surface(
        modifier = modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth(),
        shape = CircleShape, color = BarsilColors.Panel, shadowElevation = 0.dp, tonalElevation = 0.dp
    ) {
        LazyRow(state = list, contentPadding = PaddingValues(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(tabs) { i, t ->
                val on = i == sel
                val tint by animateColorAsState(if (on) BarsilColors.Cyan else BarsilColors.Muted, label = "tint")
                val bg by animateColorAsState(if (on) Color.White.copy(alpha = 0.09f) else Color.Transparent, label = "bg")
                Row(
                    Modifier.animateContentSize().height(42.dp).clip(CircleShape).background(bg)
                        .clickable { onSelect(t) }.padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                ) {
                    Icon(t.icon, t.label, Modifier.size(22.dp), tint = tint)
                    if (on) {
                        Spacer(Modifier.width(6.dp))
                        Text(t.label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text("$name — belum diimplementasikan (tahap berikutnya)", color = BarsilColors.Muted)
}
