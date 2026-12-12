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
import androidx.compose.ui.text.style.TextAlign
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
            // Ruang kosong di bawah supaya isi layar tidak tertutup bar melayang.
            NavHost(nav, "studio", Modifier.padding(pad).padding(bottom = 88.dp)) {
                composable("studio") { StudioScreen() }
                composable("settings") { SettingsScreen(updater) }
                composable("scenes") { ScenesScreen() }
                composable("sources") { SourcesScreen() }
                composable("audio") { AudioScreen() }
                composable("koneksi") { KoneksiScreen(onOpenDock = { nav.navigate("dock") { launchSingleTop = true } }) }
                composable("dock") { DockScreen(onBack = { nav.popBackStack() }) }
            }
            FloatingTabBar(current, Modifier.align(Alignment.BottomCenter)) { t ->
                nav.navigate(t.route) { popUpTo("studio"); launchSingleTop = true }
            }
        }
    }
}

/** Bar menu melayang berbentuk kapsul; bisa digeser kiri-kanan bila tab tidak muat di layar. */
@Composable
private fun FloatingTabBar(current: String?, modifier: Modifier = Modifier, onSelect: (Tab) -> Unit) {
    val tabs = Tab.values()
    val list = rememberLazyListState()
    val sel = tabs.indexOfFirst { current == it.route || (it == Tab.Koneksi && current == "dock") }
    LaunchedEffect(sel) { if (sel >= 0) list.animateScrollToItem(sel, scrollOffset = -120) }
    Surface(
        modifier = modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
        shape = RoundedCornerShape(50), color = BarsilColors.Panel, shadowElevation = 10.dp, tonalElevation = 2.dp
    ) {
        LazyRow(state = list, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(tabs) { i, t ->
                val on = i == sel
                val tint = if (on) BarsilColors.Cyan else BarsilColors.Muted
                Column(
                    Modifier.width(76.dp).clip(RoundedCornerShape(50))
                        .background(if (on) BarsilColors.Background else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onSelect(t) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(t.icon, t.label, tint = tint)
                    Text(t.label, color = tint, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text("$name — belum diimplementasikan (tahap berikutnya)", color = BarsilColors.Muted)
}
