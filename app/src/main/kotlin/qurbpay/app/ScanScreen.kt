package qurbpay.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Nothing but the camera. The frame says what to do, and a screen reader hears it in words. */
@Composable
fun ScanScreen(onQrText: (String) -> Unit, onBack: () -> Unit, camera: @Composable () -> Unit = { CameraArea(onQrText) }) {
    val prompt = stringResource(R.string.scan_prompt)
    Box(Modifier.fillMaxSize().semantics { contentDescription = prompt }) {
        camera()
        Box(Modifier.safeDrawingPadding().padding(8.dp)) {
            IconButton(onBack, Modifier.size(48.dp).background(Color(0x66000000), CircleShape)) {
                Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back), tint = Color.White)
            }
        }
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

    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
    when {
        !granted -> StatePage(Look.NEUTRAL, R.drawable.mark_camera, stringResource(R.string.allow_camera), stringResource(R.string.camera_needed)) {
            if (mustUseSettings) {
                PrimaryButton(R.string.open_settings, openSettings)
            } else {
                PrimaryButton(R.string.allow_camera, { request.launch(Manifest.permission.CAMERA) })
            }
        }
        unavailable -> StatePage(Look.ERROR, R.drawable.mark_camera, stringResource(R.string.try_again), stringResource(R.string.camera_unavailable)) {
            PrimaryButton(R.string.try_again, { unavailable = false })
        }
        else -> {
            CameraScanner(onQrText, onUnavailable = { unavailable = true }, Modifier.fillMaxSize())
            ScanFrame()
        }
    }
}
