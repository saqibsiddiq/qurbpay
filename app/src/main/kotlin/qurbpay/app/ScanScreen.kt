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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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

/** Shows where to hold the code, with corners made of dots. The whole picture is searched, so it need not fit exactly. */
@Composable
fun ScanFrame() {
    Canvas(Modifier.fillMaxSize()) {
        val cells = 17
        val cell = minOf(size.width, size.height) * 0.76f / cells
        val origin = Offset((size.width - cell * cells) / 2, (size.height - cell * cells) / 2)
        drawRect(Color.Black.copy(alpha = 0.25f))
        for (a in 0 until cells) for (b in 0 until cells) {
            val edge = a == 0 || b == 0 || a == cells - 1 || b == cells - 1
            val corner = (a < 5 || a >= cells - 5) && (b < 5 || b >= cells - 5)
            if (edge && corner) drawCircle(Ui.paper, cell * 0.34f, origin + Offset((a + 0.5f) * cell, (b + 0.5f) * cell))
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
        !granted -> StatePage(Dots.CAMERA, Ui.paper, stringResource(R.string.allow_camera), stringResource(R.string.camera_needed)) {
            if (mustUseSettings) {
                MainButton(R.string.open_settings, openSettings)
            } else {
                MainButton(R.string.allow_camera, { request.launch(Manifest.permission.CAMERA) })
            }
        }
        unavailable -> StatePage(Dots.CAMERA, Ui.refused, stringResource(R.string.try_again), stringResource(R.string.camera_unavailable)) {
            MainButton(R.string.try_again, { unavailable = false })
        }
        else -> {
            CameraScanner(onQrText, onUnavailable = { unavailable = true }, Modifier.fillMaxSize())
            ScanFrame()
        }
    }
}
