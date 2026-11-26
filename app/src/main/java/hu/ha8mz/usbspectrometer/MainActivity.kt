package hu.ha8mz.usbspectrometer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import hu.ha8mz.usbspectrometer.ui.SpectrometerScreen
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpectrometerTheme {
                SpectrometerScreen()
            }
        }
    }
}
