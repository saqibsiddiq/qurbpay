package qurbpay.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
fun ScanScreen(
    onQrText: (String) -> Unit,
    onEnterVpa: () -> Unit,
    onHistory: () -> Unit,
    camera: @Composable () -> Unit = { CameraArea(onQrText) },
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { camera() }
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.scan_prompt),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.scan_offline),
                Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(R.string.enter_vpa, onEnterVpa, Modifier.weight(1f))
                SecondaryButton(R.string.history, onHistory, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SecondaryButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(onClick, modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

/** Shows where to hold the code. The whole picture is searched, so the code need not fit exactly. */
@Composable
fun ScanFrame() {
    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val side = minOf(size.width, size.height) * 0.68f
        val topLeft = Offset((size.width - side) / 2, (size.height - side) / 2)
        val corner = CornerRadius(28.dp.toPx())
        drawRect(Color.Black.copy(alpha = 0.45f))
        drawRoundRect(Color.Transparent, topLeft, Size(side, side), corner, blendMode = BlendMode.Clear)
        // Corner marks only, like the finder patterns of a QR code.
        val arm = side * 0.2f
        for ((x, y) in listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)) {
            val left = if (x == 0f) topLeft.x - 4.dp.toPx() else topLeft.x + side - arm + 4.dp.toPx()
            val top = if (y == 0f) topLeft.y - 4.dp.toPx() else topLeft.y + side - arm + 4.dp.toPx()
            clipRect(left, top, left + arm, top + arm) {
                drawRoundRect(Color.White, topLeft, Size(side, side), corner, style = Stroke(5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun CameraArea(onQrText: (String) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun isGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(isGranted()) }
    var mustUseSettings by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        // Android stops showing the prompt after repeated refusals.
        mustUseSettings = !allowed && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }
    LifecycleResumeEffect(Unit) {
        granted = isGranted()
        onPauseOrDispose { }
    }

    when {
        !granted && mustUseSettings -> MessageScreen(
            message = stringResource(R.string.camera_needed),
            action = stringResource(R.string.open_settings),
            onAction = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
        )
        !granted -> MessageScreen(
            message = stringResource(R.string.camera_needed),
            action = stringResource(R.string.allow_camera),
            onAction = { request.launch(Manifest.permission.CAMERA) },
        )
        unavailable -> MessageScreen(
            message = stringResource(R.string.camera_unavailable),
            action = stringResource(R.string.try_again),
            onAction = { unavailable = false },
        )
        else -> {
            CameraScanner(onQrText, onUnavailable = { unavailable = true }, Modifier.fillMaxSize())
            ScanFrame()
        }
    }
}
