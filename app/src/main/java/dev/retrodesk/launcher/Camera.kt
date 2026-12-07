package dev.retrodesk.launcher

import android.annotation.SuppressLint
import android.content.ContentValues
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import android.util.Rational
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

/** A small thumbnail of a saved photo or video, or null. */
private fun thumbOf(ctx: android.content.Context, uri: android.net.Uri?, file: File?): ImageBitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 29 && uri != null) ctx.contentResolver.loadThumbnail(uri, Size(128, 128), null).asImageBitmap()
    else if (file != null && file.exists()) BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
    else null
}.getOrNull()

/** RetroDesk Camera: preview, photo and video, front/back, flash, timer, zoom. Saves to Pictures/RetroDesk and Movies/RetroDesk. */
@SuppressLint("MissingPermission")
@Composable
fun CameraApp(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val owner = remember { generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<LifecycleOwner>().firstOrNull() }
    if (!s.camOk) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(Glyphs.camera, null, Modifier.size(48.dp))
            T("Camera needs permission.", align = TextAlign.Center)
            SkinButton(k, "Allow") { s.requestCameraAccess() }
        }
        return
    }
    val main = remember { ContextCompat.getMainExecutor(ctx) }
    var back by remember { mutableStateOf(true) }
    var video by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(0) }      // 0 off, 1 auto, 2 on (torch while filming)
    var grid by remember { mutableStateOf(false) }
    var timer by remember { mutableIntStateOf(0) }      // seconds: 0, 3, 10
    var zoom by remember { mutableFloatStateOf(0f) }
    var count by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recSecs by remember { mutableIntStateOf(0) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var last by remember { mutableStateOf<File?>(null) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }

    val previewView = remember {
        PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val videoCapture = remember {
        VideoCapture.withOutput(
            Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build(),
        )
    }

    // What you see is what you get: preview and capture share one viewport the size of the preview area.
    // It updates a moment after the window stops resizing, and never while filming.
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var bindSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(boxSize, recording) { delay(350); if (recording == null) bindSize = boxSize }

    DisposableEffect(back, video, bindSize) {
        if (bindSize.width <= 0 || bindSize.height <= 0) return@DisposableEffect onDispose { }
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            runCatching {
                val p = future.get(); provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val sel = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                p.unbindAll()
                val lo = owner ?: error("No lifecycle owner")
                val group = UseCaseGroup.Builder()
                    .addUseCase(preview).addUseCase(if (video) videoCapture else imageCapture)
                    .setViewPort(
                        ViewPort.Builder(Rational(bindSize.width, bindSize.height), previewView.display?.rotation ?: Surface.ROTATION_0)
                            .setScaleType(ViewPort.FILL_CENTER).build(),
                    ).build()
                camera = p.bindToLifecycle(lo, sel, group)
            }.onFailure { s.error("Camera", it.message ?: "Couldn't start the camera.") }
        }, main)
        onDispose { runCatching { provider?.unbindAll() }; camera = null }
    }
    // Stop filming if the window goes away.
    DisposableEffect(Unit) { onDispose { runCatching { recording?.stop() } } }

    LaunchedEffect(flash, video, camera) {
        imageCapture.flashMode = when (flash) { 1 -> ImageCapture.FLASH_MODE_AUTO; 2 -> ImageCapture.FLASH_MODE_ON; else -> ImageCapture.FLASH_MODE_OFF }
        runCatching { camera?.cameraControl?.enableTorch(video && flash == 2) }
    }
    LaunchedEffect(zoom, camera) { runCatching { camera?.cameraControl?.setLinearZoom(zoom) } }
    LaunchedEffect(recording) { recSecs = 0; while (recording != null) { delay(1000); recSecs++ } }

    fun shoot() {
        val name = "IMG_" + stamp()
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RetroDesk")
        }
        val out = if (SecureMode.on) ImageCapture.OutputFileOptions.Builder(File(File(phoneDir(Environment.DIRECTORY_PICTURES), "RetroDesk").also { it.mkdirs() }, "$name.jpg")).build()
        else ImageCapture.OutputFileOptions.Builder(ctx.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv).build()
        imageCapture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
        imageCapture.takePicture(out, main, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                val f = File(File(phoneDir(Environment.DIRECTORY_PICTURES), "RetroDesk"), "$name.jpg")
                last = f; thumb = thumbOf(ctx, if (SecureMode.on) null else r.savedUri, f); s.filesChanged()
            }
            override fun onError(e: ImageCaptureException) { s.error("Camera", e.message ?: "The photo wasn't saved.") }
        })
    }

    fun record() {
        val name = "VID_" + stamp()
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/RetroDesk")
        }
        var pr = if (SecureMode.on) {
            val vf = File(File(phoneDir(Environment.DIRECTORY_MOVIES), "RetroDesk").also { it.mkdirs() }, "$name.mp4")
            videoCapture.output.prepareRecording(ctx, FileOutputOptions.Builder(vf).build())
        } else {
            val mo = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(cv).build()
            videoCapture.output.prepareRecording(ctx, mo)
        }
        if (s.micOk) pr = pr.withAudioEnabled()
        recording = pr.start(main) { ev ->
            if (ev is VideoRecordEvent.Finalize) {
                recording = null
                if (ev.hasError()) s.error("Camera", "The video wasn't saved.")
                else {
                    val f = File(File(phoneDir(Environment.DIRECTORY_MOVIES), "RetroDesk"), "$name.mp4")
                    last = f; thumb = thumbOf(ctx, if (SecureMode.on) null else ev.outputResults.outputUri, f); s.filesChanged()
                }
            }
        }
    }

    /** Opens File Explorer on the folder the camera saves into. */
    fun gallery() {
        val dir = File(phoneDir(android.os.Environment.DIRECTORY_PICTURES), "RetroDesk")
        dir.mkdirs()
        s.openExplorer(dir.path)
    }
    fun trigger() { if (video) record() else shoot() }

    LaunchedEffect(count) {
        if (count > 0) { delay(1000); count-- }
        else if (pending) { pending = false; trigger() }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).background(Pal.mediaScreen)) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize().onSizeChanged { boxSize = it }.pointerInput(camera) {
                    detectTapGestures { o ->
                        runCatching {
                            camera?.cameraControl?.startFocusAndMetering(
                                FocusMeteringAction.Builder(previewView.meteringPointFactory.createPoint(o.x, o.y)).build(),
                            )
                        }
                    }
                },
            )
            if (grid) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val line = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f)
                for (i in 1..2) {
                    drawLine(line, androidx.compose.ui.geometry.Offset(size.width * i / 3f, 0f), androidx.compose.ui.geometry.Offset(size.width * i / 3f, size.height), 1f)
                    drawLine(line, androidx.compose.ui.geometry.Offset(0f, size.height * i / 3f), androidx.compose.ui.geometry.Offset(size.width, size.height * i / 3f), 1f)
                }
            }
            if (count > 0) T("$count", Modifier.align(Alignment.Center), size = 72.sp, bold = true, color = Pal.selectionText)
            if (recording != null) T(
                "● %d:%02d".format(recSecs / 60, recSecs % 60),
                Modifier.align(Alignment.TopStart).padding(8.dp).background(Pal.alert).padding(horizontal = 6.dp, vertical = 2.dp),
                size = 13.sp, bold = true, color = Pal.selectionText,
            )
        }
        Column(Modifier.fillMaxWidth().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinSlider(k, zoom, Modifier.fillMaxWidth()) { zoom = it }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).background(Pal.mediaScreen).border(1.dp, Pal.outline),
                    contentAlignment = Alignment.Center,
                ) {
                    val t = thumb
                    if (t != null) Pressable(Modifier.fillMaxSize(), onLongClick = { gallery() }, onClick = { last?.let { s.openPath(it) } ?: gallery() }) { _ ->
                        Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else Pressable(Modifier.fillMaxSize(), onClick = { gallery() }) { _ -> Image(Glyphs.camera, null, Modifier.fillMaxSize().padding(10.dp)) }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val ring = Pal.text
                    val fill = if (video) Pal.alert else Pal.window
                    Pressable(Modifier.size(60.dp), onClick = {
                        when {
                            count > 0 -> { count = 0; pending = false }
                            recording != null -> recording?.stop()
                            timer > 0 -> { pending = true; count = timer }
                            else -> trigger()
                        }
                    }) { p ->
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
                            drawCircle(ring, size.width / 2 - 2.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                            if (recording != null || count > 0) {
                                val q = size.width * 0.26f
                                drawRect(Pal.alert, androidx.compose.ui.geometry.Offset(c.x - q, c.y - q), androidx.compose.ui.geometry.Size(q * 2, q * 2))
                            } else drawCircle(fill, size.width / 2 - 8.dp.toPx() + (if (p) -3.dp.toPx() else 0f), c)
                        }
                    }
                }
                Box(Modifier.width(76.dp), contentAlignment = Alignment.CenterEnd) {
                    SmallButton(k, if (back) "Rear" else "Front") { if (recording == null) back = !back }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SmallButton(k, if (video) "Video" else "Photo") { if (recording == null) video = !video }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SmallButton(k, if (video) (if (flash == 2) "Light on" else "Light off") else listOf("⚡ off", "⚡ auto", "⚡ on")[flash]) {
                        flash = if (video) (if (flash == 2) 0 else 2) else (flash + 1) % 3
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SmallButton(k, if (timer == 0) "Timer off" else "Timer ${timer}s") { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SmallButton(k, if (grid) "Grid on" else "Grid off") { grid = !grid }
                }
            }
        }
    }
}
