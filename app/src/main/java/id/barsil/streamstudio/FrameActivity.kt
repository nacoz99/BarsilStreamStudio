package id.barsil.streamstudio

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.OverlayLayers
import id.barsil.streamstudio.service.keepTikTokConnected
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Scene aktif ditampilkan layar penuh dan layar tetap menyala, untuk dibagikan lewat app TikTok. */
class FrameActivity : ComponentActivity() {
    private var layers: OverlayLayers? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = if (intent.getBooleanExtra("portrait", true))
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val cameraHolder = FrameLayout(this)
        val overlayBox = FrameLayout(this)
        root.addView(cameraHolder, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlayBox, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        val overlay = OverlayLayers(this, overlayBox)
        layers = overlay
        _running.value = true

        val scenes = SceneRepository(applicationContext).state.map { s -> s.scenes.first { it.id == s.activeId } }
        lifecycleScope.launch {
            scenes.map { sc -> sc.sources.filter { it.visible } }.distinctUntilChanged().collect { overlay.set(it) }
        }
        lifecycleScope.launch {
            scenes.map { it.mainSource() }.distinctUntilChanged().collect { showCamera(cameraHolder, it) }
        }
        lifecycleScope.launch { keepTikTokConnected(applicationContext) }
        Toast.makeText(this, tr("Tekan Kembali untuk keluar dari Frame", "Press Back to exit Frame"), Toast.LENGTH_LONG).show()
    }

    private var preview: Preview? = null

    /** Kamera depan/belakang sebagai latar, di posisi yang sama seperti di kanvas. */
    private fun showCamera(holder: FrameLayout, main: Source?) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                val provider = future.get()
                preview?.let { provider.unbind(it) }
                preview = null
                holder.removeAllViews()
                if (main == null || main.type == SourceType.SCREEN) return@runCatching
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                    return@runCatching
                val view = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
                val sw = resources.displayMetrics.widthPixels; val sh = resources.displayMetrics.heightPixels
                val full = main.w >= 1f && main.h >= 1f
                holder.addView(view, FrameLayout.LayoutParams(
                    if (full) -1 else (main.w * sw).toInt(), if (full) -1 else (main.h * sh).toInt(),
                    Gravity.TOP or Gravity.LEFT).apply {
                        if (!full) { leftMargin = (main.x * sw).toInt(); topMargin = (main.y * sh).toInt() } })
                val p = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider.bindToLifecycle(this, if (main.type == SourceType.CAMERA_FRONT)
                    CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, p)
                preview = p
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        layers?.clear(); layers = null
        _running.value = false
        TikTokChatHub.sessionOn = false
        TikTokChatHub.release()
        super.onDestroy()
    }

    companion object {
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
    }
}
