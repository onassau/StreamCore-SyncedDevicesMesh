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

/** One scan pairs both devices: the scanner answers over the local network while this is open. */
@Composable
internal fun PairingQrDialog(activity: ComponentActivity, membership: DeviceMembership, t: MeshCopy, onPaired: (String) -> Unit, onClose: () -> Unit) {
    val paired by rememberUpdatedState(onPaired)
    val link = remember {
        runCatching {
            PairingLink(activity, membership.invitation(System.currentTimeMillis())) { value ->
                val id = membership.acceptInPerson(value, System.currentTimeMillis())
                activity.runOnUiThread { paired(id) }
            }
        }.getOrNull()
    }
    DisposableEffect(link) { onDispose { link?.close() } }
    val bitmap = remember(link) {
        runCatching {
            val matrix = PairingQr.encode(checkNotNull(link).offer, System.currentTimeMillis())
            val colors = IntArray(matrix.width * matrix.height) { i ->
                if (matrix[i % matrix.width, i / matrix.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
            Bitmap.createBitmap(colors, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(t("Koppelcode","Pairing code")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bitmap == null) Text(t("Code maken mislukt. Probeer het opnieuw.","Unable to create a code. Try again."))
                else Image(bitmap, t("Koppelcode voor het andere apparaat","Pairing code for the other device"), Modifier.fillMaxWidth().aspectRatio(1f))
                Text(if (link?.offer?.secret != null) t("Scan deze code één keer met het andere apparaat. Tien minuten geldig.","Scan this code once with the other device. Valid for ten minutes.")
                    else t("Geen wifi gevonden. Scan daarna ook de code van het andere apparaat.","No Wi-Fi found. Afterwards also scan the code of the other device."))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t("Sluiten","Close")) } })
}

/** Local camera only. Frames never leave memory, no recording, no gallery or external scanner. */
@Composable
internal fun PairingScanButton(activity: ComponentActivity, t: MeshCopy, onOffer: (PairingOffer) -> Unit, onStatus: (String) -> Unit) {
    var scanning by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) scanning = true else onStatus(t("Geen toestemming voor de camera. Laat het andere apparaat scannen.","No camera permission. Let the other device scan."))
    }
    OutlinedButton(onClick = {
        val camera = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        if (!camera) onStatus(t("Geen camera gevonden. Laat het andere apparaat scannen.","No camera found. Let the other device scan."))
        else if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            scanning = true
        else permission.launch(Manifest.permission.CAMERA)
    }, modifier = Modifier.fillMaxWidth()) { Text(t("Scan koppelcode","Scan pairing code")) }

    if (scanning) {
        AlertDialog(onDismissRequest = { scanning = false }, title = { Text(t("Scan koppelcode","Scan pairing code")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("Richt de camera op de code van het andere apparaat. Er worden geen beelden bewaard.","Point the camera at the code of the other device. No images are saved."))
                    LocalQrPreview(activity, onCode = { value ->
                        scanning = false
                        onOffer(value)
                    }, onError = {
                        scanning = false
                        onStatus(t("Camera niet beschikbaar. Laat het andere apparaat scannen.","Camera unavailable. Let the other device scan."))
                    })
                }
            },
            confirmButton = { TextButton(onClick = { scanning = false }) { Text(t("Annuleren","Cancel")) } })
    }
}

@Suppress("DEPRECATION")
@Composable
private fun LocalQrPreview(activity: ComponentActivity, onCode: (PairingOffer) -> Unit, onError: () -> Unit) {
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
                    val value = bytes?.let { PairingQr.scanOffer(it, image.width, image.height, System.currentTimeMillis()) }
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
