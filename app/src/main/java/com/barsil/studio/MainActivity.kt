package com.barsil.studio

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.barsil.studio.media.importMedia
import com.barsil.studio.project.ProjectStore
import com.barsil.studio.ui.*

private val Colors = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black,
    background = Color.Black, surface = Color(0xFF1C1C1E), onSurface = Color.White
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent {
            MaterialTheme(colorScheme = Colors) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    Box(Modifier.safeDrawingPadding()) { App() }
                }
            }
        }
    }
}

@Composable
private fun App() {
    val context = LocalContext.current
    val store = remember { ProjectStore(context) }
    var projects by remember { mutableStateOf(store.load()) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    fun update(list: List<com.barsil.studio.project.Project>) { projects = list; store.save(list) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { importMedia(context, uri) }
            .onSuccess { update(listOf(it) + projects); openId = it.id }
            .onFailure { Toast.makeText(context, "Gagal mengimpor media", Toast.LENGTH_LONG).show() }
    }
    val current = projects.find { it.id == openId }
    if (current == null) {
        HomeScreen(projects,
            onNew = { picker.launch(arrayOf("video/*", "image/*")) },
            onOpen = { openId = it.id },
            onDelete = { p -> update(projects.filter { it.id != p.id }) })
    } else {
        BackHandler { openId = null }
        if (current.isVideo) key(current.id) {
            EditorScreen(current, onChange = { p -> update(projects.map { if (it.id == p.id) p else it }) }) { openId = null }
        } else PreviewScreen(current) { openId = null }
    }
}
