package io.github.ilukezippo.dragwheel.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/** What a code said, and what you can do with it. */
data class Scanned(val text: String, val kind: Int)

/** Read the codes in a picture (the same reader as the camera). */
suspend fun readCodes(ctx: Context, s: Src): List<Scanned> = withContext(Dispatchers.IO) {
    val uri = when (s) { is Src.OnDisk -> Uri.fromFile(s.file); is Src.Shared -> s.uri }
    val img = InputImage.fromFilePath(ctx, uri)
    BarcodeScanning.getClient().process(img).await().mapNotNull { b -> b.rawValue?.let { Scanned(it, b.valueType) } }
}

/** A QR code as a picture. */
fun makeQr(text: String, size: Int = 1024): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2, EncodeHintType.CHARACTER_SET to "UTF-8"))
    val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

/** Point the camera at a QR code or barcode. Also reads a code from a picture. */
@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
fun QrScanScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var found by remember { mutableStateOf<Scanned?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val codes = runCatching { readCodes(ctx, Src.from(ctx, uri)) }.getOrDefault(emptyList())
            if (codes.isEmpty()) Toast.makeText(ctx, "No code found in that picture", Toast.LENGTH_SHORT).show()
            found = codes.firstOrNull()
        }
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Scan QR code") },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { IconButton(onClick = { pickPicture.launch("image/*") }) { Icon(Icons.Default.Image, "From a picture") } },
        )
    }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).background(Color.Black), contentAlignment = Alignment.Center) {
            if (!allowed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("DragWheel needs the camera to scan codes.", color = Color.White)
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                OutlinedButton(onClick = { pickPicture.launch("image/*") }) { Text("Read a code from a picture", color = Color.White) }
            } else {
                val scanner = remember { BarcodeScanning.getClient() }
                val exec = remember { Executors.newSingleThreadExecutor() }
                DisposableEffect(Unit) { onDispose { exec.shutdown(); scanner.close() } }
                AndroidView(factory = { c ->
                    val view = PreviewView(c)
                    val future = ProcessCameraProvider.getInstance(c)
                    future.addListener({
                        val provider = future.get()
                        val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                        analysis.setAnalyzer(exec) { frame ->
                            val media = frame.image
                            if (media == null || found != null) { frame.close(); return@setAnalyzer }
                            scanner.process(InputImage.fromMediaImage(media, frame.imageInfo.rotationDegrees))
                                .addOnSuccessListener { codes -> codes.firstOrNull { it.rawValue != null }?.let { b -> if (found == null) found = Scanned(b.rawValue!!, b.valueType) } }
                                .addOnCompleteListener { frame.close() }
                        }
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    }, ContextCompat.getMainExecutor(c))
                    view
                }, modifier = Modifier.fillMaxSize())
                Box(Modifier.size(240.dp).border(3.dp, Orange, RoundedCornerShape(24.dp)))
            }
        }
    }
    found?.let { s -> ScannedDialog(s) { found = null } }
}

/** The text of a code, with Open (links), Copy and Share. */
@Composable
fun ScannedDialog(s: Scanned, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isLink = s.kind == Barcode.TYPE_URL || s.text.startsWith("http://") || s.text.startsWith("https://")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isLink) "Link" else "Code") },
        text = { SelectionContainer { Text(s.text, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = {
            if (isLink) TextButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.text))) }; onDismiss()
            }) { Text("Open") }
            TextButton(onClick = {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("QR", s.text))
                Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show(); onDismiss()
            }) { Text("Copy") }
        },
        dismissButton = {
            TextButton(onClick = {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.text), null))
            }) { Text("Share") }
        },
    )
}

/** Type a link or text, get its QR code; save it or share it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QrMakeScreen(back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    val qr = remember(text) { if (text.isBlank()) null else runCatching { makeQr(text) }.getOrNull() }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Make QR code") }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            OutlinedTextField(text, { text = it }, label = { Text("Link or text") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keyboard?.hide() }))
            qr?.let { b ->
                Image(b.asImageBitmap(), "QR code", Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        keyboard?.hide()
                        val t = text
                        run("Saving…") { Done(listOf(Storage.writeToDownloads(ctx, "QR ${t.take(30).replace(Regex("[^A-Za-z0-9 ._-]"), "_")}.png", "image/png") {
                            makeQr(t).compress(Bitmap.CompressFormat.PNG, 100, it) })) }
                    }) { Text("Save picture") }
                    OutlinedButton(onClick = {
                        val f = java.io.File(ctx.cacheDir, "qr.png")
                        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        Storage.share(ctx, listOf(Storage.uriFor(ctx, f)), "image/png")
                    }) { Text("Share") }
                }
            }
        }
    }
}
