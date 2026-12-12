package id.barsil.streamstudio.ui

import id.barsil.streamstudio.ui.preview.PreviewWidgetHost
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
    Scaffold(
        containerColor = BarsilColors.Background,
        bottomBar = {
            NavigationBar(containerColor = BarsilColors.Panel) {
                Tab.values().forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route || (t == Tab.Koneksi && current == "dock"),
                        onClick = { nav.navigate(t.route) { popUpTo("studio"); launchSingleTop = true } },
                        icon = { Icon(t.icon, t.label) }, label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = BarsilColors.Cyan, selectedTextColor = BarsilColors.Cyan,
                            indicatorColor = BarsilColors.Background)
                    )
                }
            }
        }
    ) { pad ->
        NavHost(nav, "studio", Modifier.padding(pad)) {
            composable("studio") { StudioScreen() }
            composable("settings") { SettingsScreen(updater,
                onOpenSources = { nav.navigate("sources") { popUpTo("studio"); launchSingleTop = true } },
                onOpenAudio = { nav.navigate("audio") { popUpTo("studio"); launchSingleTop = true } }) }
            composable("scenes") { ScenesScreen() }
            composable("sources") { SourcesScreen() }
            composable("audio") { AudioScreen() }
            composable("koneksi") { KoneksiScreen(onOpenDock = { nav.navigate("dock") { launchSingleTop = true } }) }
            composable("dock") { DockScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text("$name — belum diimplementasikan (tahap berikutnya)", color = BarsilColors.Muted)
}
