package nl.streamcore.mesh

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun PairingQrDialog(invitation: String, onClose: () -> Unit) {
    val bitmap = remember(invitation) {
        runCatching {
            val matrix = PairingQr.encode(invitation, System.currentTimeMillis())
            val colors = IntArray(matrix.width * matrix.height) { i ->
                if (matrix[i % matrix.width, i / matrix.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
            Bitmap.createBitmap(colors, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("Pairing QR") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bitmap == null) Text("Invitation unavailable. Generate a new one.")
                else Image(bitmap, "Signed pairing invitation QR code", Modifier.fillMaxWidth().aspectRatio(1f))
                Text("Valid for ten minutes from creation. Compare the full fingerprint in person.")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}

/** Local camera only. Frames never leave memory, no recording, no gallery or external scanner. */
@Composable
internal fun PairingScanButton(activity: ComponentActivity, onInvitation: (String) -> Unit, onStatus: (String) -> Unit) {
    var scanning by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) scanning = true else onStatus("Camera permission denied. Paste an invitation instead.")
    }
    OutlinedButton(onClick = {
        val camera = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        if (!camera) onStatus("No camera available. Paste an invitation instead.")
        else if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            scanning = true
        else permission.launch(Manifest.permission.CAMERA)
    }) { Text("Scan pairing QR") }

    if (scanning) {
        AlertDialog(onDismissRequest = { scanning = false }, title = { Text("Scan pairing QR") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Scan the other device's invitation. No images are saved.")
                    LocalQrPreview(activity, onCode = { value ->
                        scanning = false
                        onInvitation(value)
                    }, onError = {
                        scanning = false
                        onStatus("Camera unavailable. Paste an invitation instead.")
                    })
                }
            },
            confirmButton = { TextButton(onClick = { scanning = false }) { Text("Cancel") } })
    }
}

@Suppress("DEPRECATION")
@Composable
private fun LocalQrPreview(activity: ComponentActivity, onCode: (String) -> Unit, onError: () -> Unit) {
    val view = remember { PreviewView(activity).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val codeCallback by rememberUpdatedState(onCode)
    val errorCallback by rememberUpdatedState(onError)
    AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().height(240.dp))
    DisposableEffect(activity, view) {
        val main = ContextCompat.getMainExecutor(activity)
        val worker = Executors.newSingleThreadExecutor()
        val closed = AtomicBoolean(false)
        val delivered = AtomicBoolean(false)
        val future = ProcessCameraProvider.getInstance(activity)
        var provider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder().setTargetResolution(Size(640, 480))
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()

        fun fail() { if (!closed.get() && delivered.compareAndSet(false, true)) main.execute {
            if (!closed.get()) errorCallback()
        } }

        analysis.setAnalyzer(worker) { image ->
            try {
                if (!closed.get() && !delivered.get()) {
                    val bytes = luma(image)
                    val value = bytes?.let { PairingQr.scan(it, image.width, image.height, System.currentTimeMillis()) }
                    if (value != null && delivered.compareAndSet(false, true)) main.execute {
                        if (!closed.get()) codeCallback(value)
                    }
                }
            } finally { image.close() }
        }
        future.addListener({
            if (!closed.get()) {
                runCatching {
                    val camera = future.get()
                    provider = camera
                    val selector = when {
                        camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                        camera.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> error("Camera not available")
                    }
                    preview.setSurfaceProvider(view.surfaceProvider)
                    camera.bindToLifecycle(activity, selector, preview, analysis)
                }.onFailure { fail() }
            }
        }, main)

        onDispose {
            closed.set(true)
            analysis.clearAnalyzer()
            try { provider?.unbind(preview, analysis) } finally { worker.shutdown() }
        }
    }
}

/** Respect plane offset, row stride and pixel stride; bounded single-frame allocation. */
internal fun luma(image: ImageProxy): ByteArray? {
    val w = image.width
    val h = image.height
    if (w <= 0 || h <= 0 || w.toLong() * h > PairingQr.MAX_PIXELS) return null
    val p = image.planes.firstOrNull() ?: return null
    val buffer = p.buffer.duplicate()
    val base = buffer.position()
    val row = p.rowStride
    val pixel = p.pixelStride
    if (row <= 0 || pixel <= 0) return null
    val last = base.toLong() + (h - 1L) * row + (w - 1L) * pixel
    if (last >= buffer.limit()) return null
    val result = ByteArray(w * h)
    for (y in 0 until h) {
        val offset = base + y * row
        if (pixel == 1) {
            buffer.position(offset)
            buffer.get(result, y * w, w)
        } else for (x in 0 until w) result[y * w + x] = buffer.get(offset + x * pixel)
    }
    return result
}
