package com.polemarxos.horizontag.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.polemarxos.horizontag.R
import com.polemarxos.horizontag.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What the camera shows: how wide it sees (long side, degrees) and how to zoom. */
class Cam {
    var view: PreviewView? = null
    var camera by mutableStateOf<Camera?>(null)
    var fov by mutableFloatStateOf(66f)
    var zoom by mutableFloatStateOf(1f)
    val maxZoom get() = (camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 8f).coerceAtMost(12f)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ViewScreen(m: Model, wide: Boolean) {
    val ctx = LocalContext.current; val say = rememberSay(); val dp = LocalDensity.current.density
    val rot = LocalView.current.display?.rotation ?: 0
    SideEffect { m.compass.rotation = rot }
    var camOk by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askCam = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camOk = it; if (it) m.drawn = false }
    val askLoc = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { m.locate() }
    val cam = remember { Cam() }
    // Looking from somewhere else makes no sense through your own camera
    val drawn = m.drawn || !camOk || m.from != null
    var align by remember { mutableStateOf(false) }
    if (drawn && align) align = false
    LaunchedEffect(drawn) { cam.zoom = 1f; if (!drawn) m.compass.follow() }
    LaunchedEffect(Unit) { if (!m.compass.available && !m.compass.free) m.compass.pan(0.0, 0.0) }

    val painter = remember(dp, say) { Painter(dp, say.greek, say::tag) }
    val scene = m.scene
    var size by remember { mutableStateOf(Offset.Zero) }
    val focal = if (size.x > 0) Lens.focal(size.x, size.y, if (drawn) 62f else cam.fov, cam.zoom * (1 - m.scale / 100f)) else 1f
    val least = floatArrayOf(13f, 6f, 2.5f)[m.density]
    // Tags are placed again only when the zoom changes clearly
    val step = Math.round(kotlin.math.ln(focal.toDouble()) / 0.04).toInt()
    val tags = remember(scene, m.peaks, m.summits, m.islands, m.villages, m.density, step, painter, wide) {
        val list = scene?.visible.orEmpty().filter { m.shows(it.place) && it.score * minOf(cam.zoom, 4f) >= least }
        Labels.arrange(list, (Math.exp(step * 0.04) * Math.PI / 180).toFloat(), painter.tagHeight, painter.gap, if (wide) 3 else 6, painter::width)
    }
    // One colour for each mountain or island, the same on its outline and its tag
    val shapes = m.shapes.takeIf { m.colours }
    val hues = remember(tags, shapes) { if (shapes == null) emptyMap() else Hues.assign(tags.filter { it.seen.place.kind != Kind.Village }.groupBy { shapes.of(it.seen.place) }.mapValues { (id, l) -> (l.firstOrNull { it.seen.place.id == id } ?: l.first()).seen.az }) }
    val dress = remember(shapes, hues) { if (shapes == null) null else Dress(shapes, hues) }
    fun lens(w: Float, h: Float) = Lens(m.compass.r, m.declination() + m.fixAz, if (drawn) 0.0 else m.fixAlt.toDouble(), w, h, focal)
    var bar by remember { mutableFloatStateOf(0f) }
    val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope()
    val matcher = remember { Matcher() }
    var looking by remember { mutableStateOf(false) }
    val lively = rememberUpdatedState(focal)
    if (!drawn && m.autoFit && !m.byHand && !looking) LaunchedEffect(m.pano) { matcher.watch(m, cam) { lively.value } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!drawn) CameraView(cam)
        Canvas(Modifier.fillMaxSize().onSizeChanged { size = Offset(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(drawn, align) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f) { cam.zoom = (cam.zoom * zoom).coerceIn(1f, cam.maxZoom); if (!drawn) cam.camera?.cameraControl?.setZoomRatio(cam.zoom) }
                    val k = 180.0 / Math.PI / focalNow(size, drawn, cam, m)
                    if (align && !looking) { if (pan != Offset.Zero) { m.byHand = true; m.fitted = false }; m.fixAz = (m.fixAz - pan.x * k).toFloat().coerceIn(-180f, 180f); m.fixAlt = (m.fixAlt - pan.y * k).toFloat().coerceIn(-8f, 8f) }
                    else if (drawn) m.compass.pan(-pan.x * k, pan.y * k)
                }
            }
            .pointerInput(painter) { detectTapGestures { m.picked = painter.tapped(it.x, it.y) } }) {
            @Suppress("UNUSED_EXPRESSION") m.compass.tick
            val g = lens(this.size.width, this.size.height); val head = m.heading()
            drawIntoCanvas { c -> paint(c.nativeCanvas, painter, g, m, tags, dress, head, drawn, align, bar) }
        }

        // Top: compass and choices
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { bar = it.height - 12 * dp }.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xB30E1B26), Color(0x660E1B26), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Tape(m, say)
            if (align) Hint(stringResource(R.string.align_text))
            else {
                KindChips(m, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp))
                m.from?.let { l -> Pill("${stringResource(R.string.from, say.name(l))}   ✕") { m.lookFrom(null) } }
                if (!m.compass.available && !m.quiet) Hint(stringResource(R.string.no_compass)) else if (m.compass.weak && !m.compass.free) Hint(stringResource(R.string.compass_low))
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(if (wide) WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal)).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SnackbarHost(snack)
            val pick = m.picked
            if (align) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                FilledTonalButton({ m.unfix() }, enabled = !looking) { Text(stringResource(R.string.reset)) }
                FilledTonalButton({
                    looking = true
                    scope.launch {
                        val ok = try { matcher.once(m, cam, lively.value) } finally { looking = false }
                        snack.currentSnackbarData?.dismiss()
                        snack.showSnackbar(ctx.getString(if (ok) R.string.fit_ok else R.string.fit_failed))
                    }
                }, enabled = !looking) { Text(stringResource(R.string.fit)) }
                Button({ align = false }) { Text(stringResource(R.string.done)) }
            } else {
                if (pick != null) Turn(m, pick, size, focal)
                if (pick == null) Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 28.dp else 18.dp), verticalAlignment = Alignment.Top) {
                    if (m.from == null) Round(if (drawn) Icons.Default.Videocam else Icons.Default.Landscape, stringResource(if (drawn) R.string.camera else R.string.drawn)) {
                        if (drawn && !camOk) askCam.launch(Manifest.permission.CAMERA) else { m.compass.follow(); m.drawn = !m.drawn }
                    }
                    if (!drawn && scene != null) Round(Icons.Default.Tune, stringResource(R.string.align)) { m.picked = null; align = true }
                    if (drawn && m.compass.free && m.compass.available) Round(Icons.Default.Explore, stringResource(R.string.follow_phone)) { m.compass.follow() }
                    if (scene != null) Round(Icons.Default.PhotoCamera, stringResource(R.string.photo)) {
                        val under = if (drawn) null else cam.view?.bitmap
                        val b = under?.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(size.x.toInt().coerceAtLeast(1), size.y.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        paint(android.graphics.Canvas(b), painter, lens(b.width.toFloat(), b.height.toFloat()), m, tags, dress, m.heading(), drawn, false, 0f)
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) { save(ctx, b) }
                            if (uri == null) snack.showSnackbar(ctx.getString(R.string.save_failed))
                            else if (snack.showSnackbar(ctx.getString(R.string.saved), ctx.getString(R.string.share), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed)
                                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                        }
                    }
                }
                if (pick != null) PlaceCard(m, pick, say, false, Modifier.widthIn(max = 520.dp)) { m.picked = null }
                else if (scene != null && !wide) Text(stringResource(R.string.status, say.meters(scene.eye), scene.visible.count { m.shows(it.place) }) + if (!drawn && m.fitted) "\n✓ " + stringResource(R.string.fitted) else "", color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xB3101E29)).padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }

        // Nothing to show yet
        if (scene == null) Surface(color = Color(0xF0142633), contentColor = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.align(Alignment.Center).padding(28.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val text = when { !m.covered -> R.string.outside; m.spot != null -> R.string.working; else -> R.string.no_location }
                Text(stringResource(text), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (m.spot == null) Text(stringResource(R.string.no_location_hint), color = Muted, textAlign = TextAlign.Center)
                if (m.spot == null && !m.mayLocate()) Button({ askLoc.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text(stringResource(R.string.allow_location)) }
                if (m.spot != null && !m.covered) {
                    LaunchedEffect(Unit) { m.listPacks() }
                    val packs = m.suggested()
                    if (packs.isEmpty()) Text(stringResource(R.string.outside_none), color = Muted, textAlign = TextAlign.Center)
                    for (p in packs) { val f = m.loading[p.id]
                        Button({ m.fetch(p) }, enabled = f == null) { Text(if (f == null) stringResource(R.string.download_named, p.name(say.greek), say.size(p.size)) else "${p.name(say.greek)} ${(f * 100).toInt()}%") } }
                }
                if (m.spot == null || !m.covered) TextButton({ m.tab = Tab.Map }) { Text(stringResource(R.string.choose_map)) }
            }
        }
    }
}

private fun focalNow(size: Offset, drawn: Boolean, cam: Cam, m: Model) = if (size.x > 0) Lens.focal(size.x, size.y, if (drawn) 62f else cam.fov, cam.zoom * (1 - m.scale / 100f)) else 1000f

private fun paint(c: android.graphics.Canvas, p: Painter, g: Lens, m: Model, tags: List<Tag>, dress: Dress?, head: Double, drawn: Boolean, align: Boolean, top: Float) {
    val pano = m.pano; val pic = m.picture
    if (drawn) { if (pic != null) p.land(c, g, pic, head) else c.drawColor(0xFF17475E.toInt()) }
    else if (pano != null && align) p.skyline(c, g, pano, head, true)
    if (!align) { if (dress != null) p.outlines(c, g, dress, head, m.picked?.let { dress.shapes.of(it.place) }); p.tags(c, g, tags, m.picked, top, dress) }
}

private fun save(ctx: Context, b: Bitmap): Uri? = try {
    val r = ctx.contentResolver
    val name = "HorizonTag_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".jpg"
    val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/HorizonTag")
    })!!
    r.openOutputStream(uri)!!.use { check(b.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
    uri
} catch (_: Exception) { null }

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
@Composable
private fun CameraView(cam: Cam) {
    val owner = LocalLifecycleOwner.current; val ctx = LocalContext.current
    val view = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(owner) {
        cam.view = view
        val f = ProcessCameraProvider.getInstance(ctx); var gone = false
        f.addListener({
            if (gone) return@addListener
            runCatching {
                val ratio = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)).build()
                val pre = Preview.Builder().setResolutionSelector(ratio).build().apply { surfaceProvider = view.surfaceProvider }
                val p = f.get(); p.unbindAll()
                val c = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, pre)
                cam.camera = c
                val i = Camera2CameraInfo.from(c.cameraInfo)
                val focal = i.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
                val s = i.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!
                val all = i.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)!!; val act = i.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)!!
                // The 4:3 part of the sensor that the picture uses
                val sw = s.width * act.width() / all.width; val sh = s.height * act.height() / all.height
                val long = minOf(maxOf(sw, sh), minOf(sw, sh) * 4 / 3)
                val fov = Math.toDegrees(2 * kotlin.math.atan(long / 2.0 / focal)).toFloat()
                if (fov in 35f..110f) cam.fov = fov
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { gone = true; cam.view = null; cam.camera = null; runCatching { if (f.isDone) f.get().unbindAll() } }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** The compass strip: directions slide past the middle mark. */
@Composable
private fun Tape(m: Model, say: Say) {
    val tm = rememberTextMeasurer()
    Box(Modifier.fillMaxWidth().height(50.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") m.compass.tick
            val h = m.heading(); val k = size.width / 110f
            val from = ((h - 60) / 5).toInt() * 5
            for (d in from..(h + 60).toInt() step 5) {
                val x = size.width / 2 + ((d - h) * k).toFloat(); val a = Math.floorMod(d, 360); val big = a % 45 == 0
                val fade = (1.15f - abs(x - size.width / 2) / (size.width / 2)).coerceIn(0f, 1f)
                drawLine(Color.White.copy(alpha = fade * if (big) 1f else 0.5f), Offset(x, 27.dp.toPx()), Offset(x, (if (big) 36 else 32).dp.toPx()), 1.5.dp.toPx())
                if (big) { val t = tm.measure(say.dir(a.toDouble()), TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = fade))); if (abs(x - size.width / 2) > 48.dp.toPx()) drawText(t, topLeft = Offset(x - t.size.width / 2, 7.dp.toPx())) }
            }
            val t = tm.measure("${say.dir(h)} ${h.roundToInt() % 360}°", TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Amber))
            drawText(t, topLeft = Offset(size.width / 2 - t.size.width / 2, 3.dp.toPx()))
            drawLine(Amber, Offset(size.width / 2, 26.dp.toPx()), Offset(size.width / 2, 40.dp.toPx()), 2.5.dp.toPx())
        }
    }
}

/** Which way to turn when the chosen place is outside the picture. */
@Composable
private fun Turn(m: Model, s: Seen, size: Offset, focal: Float) {
    @Suppress("UNUSED_EXPRESSION") m.compass.tick
    val t = Geo.turn(m.heading(), s.az).roundToInt()
    if (size.x == 0f || abs(t) < Math.toDegrees(kotlin.math.atan((size.x / 2 / focal).toDouble())) * 0.85) return
    Row(Modifier.clip(CircleShape).background(Amber).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val ink = Color(0xFF2A1E00)
        if (t < 0) Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = ink)
        Text(stringResource(if (t < 0) R.string.turn_left else R.string.turn_right, abs(t)), color = ink, fontWeight = FontWeight.SemiBold)
        if (t >= 0) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = ink)
    }
}

@Composable
private fun Round(icon: ImageVector, text: String, onClick: () -> Unit) = Column(Modifier.widthIn(min = 64.dp, max = 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    FilledIconButton(onClick, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xD9101E29), contentColor = Color.White)) { Icon(icon, text) }
    Text(text, color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp, style = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)), modifier = Modifier.padding(top = 3.dp))
}

@Composable
private fun Hint(text: String) = Text(text, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xD9101E29)).padding(horizontal = 14.dp, vertical = 8.dp))

@Composable
private fun Pill(text: String, onClick: () -> Unit) = Text(text, color = Color(0xFF2A1E00), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.padding(horizontal = 12.dp).clip(CircleShape).background(Amber).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
