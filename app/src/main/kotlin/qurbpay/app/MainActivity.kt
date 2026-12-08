package qurbpay.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class MainActivity : ComponentActivity() {
    private val viewModel: PaymentViewModel by viewModels {
        viewModelFactory {
            initializer {
                PaymentViewModel((application as QurbPayApplication).paymentStore, SystemHandoff(applicationContext))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Keeps payees and amounts out of the recent apps list. The user can still take screenshots.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        // Ignores taps while another app covers this one, so that a fake overlay cannot confirm anything.
        window.decorView.filterTouchesWhenObscured = true
        setContent {
            QurbPayTheme {
                QurbPayApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResumed()
    }
}
