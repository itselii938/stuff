package com.eli.camera

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eli.camera.ui.theme.CameraTheme
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "camera"))
    }

    private lateinit var cameraExecutor: ExecutorService
    private var showScanner by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        cameraExecutor = Executors.newSingleThreadExecutor()
        val startMode = intent?.getStringExtra("stuff_start_mode")
        showScanner = startMode == "pdf" || startMode == "qr"

        setContent {
            CameraTheme {
                when {
                    showScanner -> ScannerScreen(
                        cameraExecutor = cameraExecutor,
                        onClose = { showScanner = false }
                    )
                    else -> CameraScreen(
                        cameraExecutor = cameraExecutor,
                        onOpenScanner = { showScanner = true }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        when (intent.getStringExtra("stuff_start_mode")) {
            "pdf", "qr" -> showScanner = true
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}
