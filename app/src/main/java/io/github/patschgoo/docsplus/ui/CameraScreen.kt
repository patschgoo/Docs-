package io.github.patschgoo.docsplus.ui

import io.github.patschgoo.docsplus.ocr.Ocr
import io.github.patschgoo.docsplus.export.Exporter
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Grid4x4
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.patschgoo.docsplus.data.Enhance
import io.github.patschgoo.docsplus.data.PageLayout
import io.github.patschgoo.docsplus.data.PaperSize
import io.github.patschgoo.docsplus.data.Preset
import io.github.patschgoo.docsplus.data.Pt
import io.github.patschgoo.docsplus.data.Repository
import io.github.patschgoo.docsplus.data.Settings
import io.github.patschgoo.docsplus.image.Detector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.util.concurrent.Executors
import kotlin.math.abs

enum class ScanMode(val label: String) { DOCUMENT("Document"), BOOK("Book"), ID("ID card"), BOARD("Whiteboard") }

val ScanPurple = Color(0xFFA98BFF)

@Composable
fun CameraScreen(nav: NavHostController, existingDocId: String?, start: String? = null) {
    /** Opened from "Scan to text": one photo, then its text is copied and shown. */
    val textMode = start == "text"
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by Settings.state.collectAsStateWithLifecycle()

    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }

    var auto by remember { mutableStateOf(settings.autoCapture) }
    var torch by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var quad by remember { mutableStateOf<List<Pt>?>(null) }
    var frameAspect by remember { mutableFloatStateOf(3f / 4f) } // width / height of the upright analysis frame
    var steady by remember { mutableFloatStateOf(0f) }           // 0..1 progress of the auto-capture hold
    var busy by remember { mutableStateOf(false) }
    var docId by remember { mutableStateOf(existingDocId) }
    var captured by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }

    val camera = remember { mutableStateOf<Camera?>(null) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()).build() }
    val analysisExec = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { analysisExec.shutdown() } }

    val docs by Repository.docs.collectAsStateWithLifecycle()
    // Leaving the camera without a single page: don't keep an empty scan.
    val latestDocId by rememberUpdatedState(docId)
    DisposableEffect(Unit) { onDispose { Repository.dropIfEmpty(latestDocId) } }
    val doc = docs.firstOrNull { it.id == docId }
    val startPages = remember { Repository.doc(existingDocId ?: "")?.pages?.size ?: 0 }

    fun ensureDoc(): String = docId ?: Repository.newDoc(
        layout = PageLayout(paper = if (mode == ScanMode.ID) PaperSize.A4 else settings.defaultPaper)
    ).id.also { docId = it }

    // Scans start as the original photo; a clean-up preset is only used when picked (here or in Settings).
    fun enhanceFor() = settings.defaultPreset.let { p -> Enhance(preset = p, magicClean = p != Preset.ORIGINAL, removeShadows = p != Preset.ORIGINAL) }

    /** Adds a photo as one page, or two for an open book. */
    suspend fun addPhoto(photo: Bitmap, hint: List<Pt>?) {
        val id = ensureDoc()
        val corners = withContext(Dispatchers.Default) { pickCorners(Detector.detect(photo), hint) }
        val e = enhanceFor()
        if (mode == ScanMode.BOOK && corners != null) {
            val (l, r) = splitBook(corners)
            Repository.addPage(id, photo, l, e)
            Repository.addPage(id, photo, r, e)
            captured += 2
        } else {
            Repository.addPage(id, photo, corners, e)
            captured++
        }
    }

    /** Recognizes the text of the new scan, copies it and opens the Text view. */
    suspend fun copyTextAndShow(id: String) {
        busy = true
        Ocr.ensureAll(id)
        val text = Repository.doc(id)?.pages?.mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }?.joinToString("\n\n").orEmpty()
        withContext(Dispatchers.Main) {
            if (text.isNotEmpty()) Exporter.copyText(ctx, text)
            Toast.makeText(ctx, if (text.isNotEmpty()) "Text copied" else "No text found", Toast.LENGTH_SHORT).show()
            busy = false
            nav.navigate(Routes.text(id)) { popUpTo(Routes.MAIN) }
        }
    }

    fun shoot() {
        if (busy) return
        busy = true
        flash = true
        val hint = quad
        capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rot = image.imageInfo.rotationDegrees
                val raw = image.toBitmap()
                image.close()
                AppScope.launch {
                    val bmp = withContext(Dispatchers.Default) {
                        if (rot == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
                    }
                    addPhoto(bmp, hint)
                    busy = false
                    steady = 0f
                    if (textMode) docId?.let { id -> copyTextAndShow(id) }
                }
            }

            override fun onError(exception: ImageCaptureException) { busy = false }
        })
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        AppScope.launch {
            uris.forEach { u -> loadBitmap(ctx, u)?.let { addPhoto(it, null) } }
            busy = false
            // Opened from the Import button of a widget: go straight to the result.
            if (start == "import") docId?.let { id -> withContext(Dispatchers.Main) { nav.navigate(Routes.review(id)) { popUpTo(Routes.MAIN) } } }
        }
    }
    LaunchedEffect(Unit) {
        if (start == "import") pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // Auto-capture: the same page held still for 1.2 seconds takes the photo.
    var steadySince by remember { mutableStateOf(0L) }
    var anchor by remember { mutableStateOf<List<Pt>?>(null) }
    var cooldownUntil by remember { mutableStateOf(0L) }
    LaunchedEffect(quad, auto) {
        val q = quad
        val now = System.currentTimeMillis()
        if (!auto || q == null || busy || now < cooldownUntil) { steady = 0f; anchor = null; return@LaunchedEffect }
        val a = anchor
        val moved = a == null || q.zip(a).any { (p, r) -> abs(p.x - r.x) > 0.03f || abs(p.y - r.y) > 0.03f }
        if (moved) { anchor = q; steadySince = now; steady = 0f; return@LaunchedEffect }
        steady = ((now - steadySince) / 1200f).coerceAtMost(1f)
        if (steady >= 1f) {
            cooldownUntil = now + 2500
            steady = 0f
            anchor = null
            shoot()
        }
    }
    LaunchedEffect(torch, camera.value) { camera.value?.cameraControl?.enableTorch(torch) }
    LaunchedEffect(flash) { if (flash) { kotlinx.coroutines.delay(120); flash = false } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(
                factory = { c ->
                    val view = PreviewView(c).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
                    val providerF = ProcessCameraProvider.getInstance(c)
                    providerF.addListener({
                        val provider = providerF.get()
                        val selector = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
                        val preview = Preview.Builder().setResolutionSelector(selector).build().also { it.setSurfaceProvider(view.surfaceProvider) }
                        val analysis = ImageAnalysis.Builder().setResolutionSelector(selector)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                        analysis.setAnalyzer(analysisExec) { img ->
                            val (q, aspect) = analyze(img)
                            img.close()
                            ContextCompat.getMainExecutor(c).execute { quad = smoothQuad(quad, q); frameAspect = aspect }
                        }
                        provider.unbindAll()
                        camera.value = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                    }, ContextCompat.getMainExecutor(c))
                    view
                },
                modifier = Modifier.fillMaxSize()
            )
            // Live outline of the page (FIT_CENTER: the frame is letterboxed inside the view).
            Canvas(Modifier.fillMaxSize()) {
                val vw = size.width; val vh = size.height
                val fw: Float; val fh: Float
                if (vw / vh > frameAspect) { fh = vh; fw = vh * frameAspect } else { fw = vw; fh = vw / frameAspect }
                val ox = (vw - fw) / 2; val oy = (vh - fh) / 2
                if (grid) {
                    for (i in 1..2) {
                        drawLine(Color.White.copy(alpha = .35f), Offset(ox + fw * i / 3, oy), Offset(ox + fw * i / 3, oy + fh), 1.5f)
                        drawLine(Color.White.copy(alpha = .35f), Offset(ox, oy + fh * i / 3), Offset(ox + fw, oy + fh * i / 3), 1.5f)
                    }
                }
                quad?.let { q ->
                    val pts = q.map { Offset(ox + it.x * fw, oy + it.y * fh) }
                    val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                    drawPath(path, ScanPurple.copy(alpha = .18f))
                    drawPath(path, ScanPurple, style = Stroke(4.dp.toPx()))
                    pts.forEach { drawCircle(Color.White, 8.dp.toPx(), it); drawCircle(ScanPurple, 8.dp.toPx(), it, style = Stroke(3.dp.toPx())) }
                }
                if (flash) drawRect(Color.White.copy(alpha = .6f))
            }
        } else {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Docs+ needs the camera to scan.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button({ askPermission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        }

        // Top controls: close, flash, grid, gallery and the Auto/Manual switch (round 2, item 2 A).
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.popBackStack() }) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton({ torch = !torch }) { Icon(if (torch) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff, "Flash", tint = Color.White) }
            IconButton({ grid = !grid }) { Icon(Icons.Outlined.Grid4x4, "Grid", tint = if (grid) ScanPurple else Color.White) }
            IconButton({ pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Outlined.PhotoLibrary, "Import photos", tint = Color.White)
            }
            Row(
                Modifier.clip(CircleShape).background(if (auto) ScanPurple else Color.Black.copy(alpha = .45f))
                    .clickable { auto = !auto }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (auto) Icons.Outlined.AutoAwesome else Icons.Outlined.TouchApp, null, Modifier.size(18.dp), tint = if (auto) Color(0xFF21005D) else Color.White)
                Spacer(Modifier.width(6.dp))
                Text(if (auto) "Auto" else "Manual", color = if (auto) Color(0xFF21005D) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Status pill.
        val status = when {
            busy && textMode -> "Reading the text…"
            busy -> "Capturing…"
            textMode && quad == null -> "Scan to text: point at a page"
            textMode -> "Scan to text: the text is copied after the photo"
            !granted -> null
            quad == null -> "Looking for a page…"
            auto && steady > 0f -> "Hold steady, capturing…"
            auto -> "Page found. Hold steady"
            else -> "Page found. Tap the button to scan"
        }
        if (status != null) Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).clip(CircleShape)
                .background(Color(0xD0141620)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (auto && (steady > 0f || busy)) CircularProgressIndicator(progress = { if (busy) 1f else steady }, Modifier.size(18.dp), color = ScanPurple, strokeWidth = 2.5.dp)
            if (auto && (steady > 0f || busy)) Spacer(Modifier.width(8.dp))
            Text(status, color = Color.White, fontSize = 14.sp)
        }

        // Bottom: batch strip (appears after page 1), modes, shutter, done.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .55f)).navigationBarsPadding().padding(bottom = 12.dp)) {
            val pages = doc?.pages?.drop(startPages) ?: emptyList()
            AnimatedVisibility(pages.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(12.dp, 10.dp, 16.dp, 0.dp), verticalAlignment = Alignment.Bottom) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
                            Box(Modifier.size(42.dp, 58.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)) {
                                if (doc != null) PageImage(doc, p, Modifier.fillMaxSize(), maxSide = 300)
                                Text("${startPages + i + 1}", Modifier.align(Alignment.BottomStart).padding(2.dp).background(Color(0x99000000), RoundedCornerShape(3.dp)).padding(horizontal = 3.dp), color = Color.White, fontSize = 10.sp)
                            }
                        }
                    }
                    Text("Page ${startPages + pages.size + 1}", color = Color.White, fontSize = 13.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                ScanMode.entries.forEach { m ->
                    Text(
                        m.label, color = if (m == mode) Color.White else Color.White.copy(alpha = .7f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(CircleShape).background(if (m == mode) Color.White.copy(alpha = .18f) else Color.Transparent)
                            .clickable { mode = m }.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(100.dp)) {
                Box(
                    Modifier.align(Alignment.Center).size(76.dp).border(4.dp, Color.White, CircleShape).padding(8.dp)
                        .clip(CircleShape).background(if (busy) Color.Gray else Color.White).clickable(enabled = granted && !busy) { shoot() }
                )
                if (captured > 0 || (doc != null && pages.isNotEmpty())) Button(
                    onClick = {
                        val id = docId ?: return@Button
                        if (existingDocId != null) nav.popBackStack()
                        else nav.navigate(Routes.review(id)) { popUpTo(Routes.MAIN) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)
                ) { Text("Done") }
            }
        }
    }
}

/** Finds the page in one camera frame. Returns the corners (upright frame) and the frame's width/height ratio. */
private fun analyze(img: ImageProxy): Pair<List<Pt>?, Float> {
    val rot = img.imageInfo.rotationDegrees
    val plane = img.planes[0]
    val w = img.width; val h = img.height
    val buf = plane.buffer
    val row = plane.rowStride
    val bytes = ByteArray(w * h)
    if (row == w) buf.get(bytes, 0, w * h) else for (y in 0 until h) { buf.position(y * row); buf.get(bytes, y * w, w) }
    val gray = Mat(h, w, CvType.CV_8UC1)
    gray.put(0, 0, bytes)
    val up = Mat()
    when (rot) {
        90 -> Core.rotate(gray, up, Core.ROTATE_90_CLOCKWISE)
        180 -> Core.rotate(gray, up, Core.ROTATE_180)
        270 -> Core.rotate(gray, up, Core.ROTATE_90_COUNTERCLOCKWISE)
        else -> gray.copyTo(up)
    }
    gray.release()
    val aspect = up.cols().toFloat() / up.rows()
    val q = runCatching { Detector.detectGray(up) }.getOrNull()
    up.release()
    return q to aspect
}

/**
 * Chooses the corners for a captured photo. The live outline the user saw (and held steady) wins;
 * the full-resolution detection only refines it when both agree. Without a live outline, the
 * full-resolution result is used on its own.
 */
fun pickCorners(full: List<Pt>?, hint: List<Pt>?): List<Pt>? {
    if (hint == null) return full
    if (full == null) return hint
    val agree = full.zip(hint).all { (a, b) -> abs(a.x - b.x) < 0.05f && abs(a.y - b.y) < 0.05f }
    return if (agree) full else hint
}

/** Calms the live outline: small jitter is averaged out, a real move or a lost page shows at once. */
private fun smoothQuad(prev: List<Pt>?, next: List<Pt>?): List<Pt>? {
    if (prev == null || next == null) return next
    val near = next.zip(prev).all { (a, b) -> abs(a.x - b.x) < 0.04f && abs(a.y - b.y) < 0.04f }
    return if (!near) next else next.zip(prev).map { (a, b) -> Pt(b.x + (a.x - b.x) * 0.5f, b.y + (a.y - b.y) * 0.5f) }
}

/** Splits an open book into its left and right page. */
fun splitBook(c: List<Pt>): Pair<List<Pt>, List<Pt>> {
    val topMid = Pt((c[0].x + c[1].x) / 2, (c[0].y + c[1].y) / 2)
    val botMid = Pt((c[3].x + c[2].x) / 2, (c[3].y + c[2].y) / 2)
    return listOf(c[0], topMid, botMid, c[3]) to listOf(topMid, c[1], c[2], botMid)
}

fun loadBitmap(ctx: android.content.Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = maxOf(info.size.width, info.size.height)
            if (m > 4000) d.setTargetSampleSize((m + 3999) / 4000)
        }
    } else {
        @Suppress("DEPRECATION")
        MediaStore.Images.Media.getBitmap(ctx.contentResolver, uri)
    }
}.getOrNull()
