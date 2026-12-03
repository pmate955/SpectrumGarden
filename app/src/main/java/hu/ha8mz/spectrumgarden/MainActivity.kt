package hu.ha8mz.spectrumgarden

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import hu.ha8mz.spectrumgarden.ui.SpectrometerScreen
import hu.ha8mz.spectrumgarden.ui.theme.SpectrometerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Measurements run for a long time without touching the screen; keep it on while the app is in front.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            SpectrometerTheme {
                SpectrometerScreen()
            }
        }
    }
}
