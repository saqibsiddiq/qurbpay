package qurbpay.app.simulation

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import qurbpay.app.QurbPayTheme

/** A separate app icon for fake payments. It exists in debug builds only. */
class SimulationActivity : ComponentActivity() {
    private val viewModel: SimulationViewModel by viewModels {
        viewModelFactory {
            initializer {
                val client = SimulationClient(applicationContext)
                SimulationViewModel(client, onClosed = client::close)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Dark symbols on the amber band, light ones at the foot.
        enableEdgeToEdge(SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    viewModel.gateway.receive()
                    viewModel.tick()
                    delay(700.milliseconds)
                }
            }
        }
        setContent { QurbPayTheme { SimulationApp(viewModel) } }
    }
}
