package id.barsil.streamstudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.*
import id.barsil.streamstudio.ui.scenes.ScenesScreen
import id.barsil.streamstudio.ui.settings.SettingsScreen
import id.barsil.streamstudio.ui.sources.SourcesScreen
import id.barsil.streamstudio.ui.studio.StudioScreen
import id.barsil.streamstudio.ui.theme.BarsilColors

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Studio("studio", "Studio", Icons.Default.Videocam),
    Scenes("scenes", "Scenes", Icons.Default.Layers),
    Sources("sources", "Sources", Icons.Default.AddPhotoAlternate),
    Audio("audio", "Audio", Icons.Default.GraphicEq),
    Settings("settings", "Settings", Icons.Default.Settings)
}

@Composable
fun BarsilApp() {
    val nav = rememberNavController()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    Scaffold(
        containerColor = BarsilColors.Background,
        bottomBar = {
            NavigationBar(containerColor = BarsilColors.Panel) {
                Tab.values().forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route,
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
            composable("settings") { SettingsScreen() }
            composable("scenes") { ScenesScreen() }
            composable("sources") { SourcesScreen() }
            Tab.values().filter { it != Tab.Studio && it != Tab.Settings && it != Tab.Scenes && it != Tab.Sources }
                .forEach { t -> composable(t.route) { Pending(t.label) } }
        }
    }
}

@Composable
private fun Pending(name: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text("$name — belum diimplementasikan (tahap berikutnya)", color = BarsilColors.Muted)
}
