package com.polemarxos.horizontag.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.polemarxos.horizontag.BuildConfig
import com.polemarxos.horizontag.R
import com.polemarxos.horizontag.core.Seen
import com.polemarxos.horizontag.core.Spot
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Overlay

@Composable
fun ListScreen(m: Model) {
    val say = rememberSay()
    var q by rememberSaveable { mutableStateOf("") }
    var near by rememberSaveable { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }
    var open by remember { mutableStateOf<Seen?>(null) }
    LaunchedEffect(q, m.scene) { m.search(q) }
    val found = m.results
    val list = remember(found, m.scene, near, all, m.peaks, m.summits, m.islands, m.villages) {
        found ?: m.scene?.items.orEmpty().filter { (all || it.visible) && m.shows(it.place) }.let { l -> if (near) l.sortedBy { it.meters } else l }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding()) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(12.dp, 10.dp, 12.dp, 4.dp), placeholder = { Text(stringResource(R.string.search), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, stringResource(R.string.clear)) } }, shape = RoundedCornerShape(16.dp))
            if (found == null) {
                KindChips(m, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!near, { near = false }, { Text(stringResource(R.string.sort_known)) }); FilterChip(near, { near = true }, { Text(stringResource(R.string.sort_near)) })
                    FilterChip(!all, { all = !all }, { Text(stringResource(R.string.only_visible)) })
                }
            }
            if (list.isEmpty()) Text(stringResource(if (m.spot == null) R.string.no_location else if (m.busy) R.string.working else R.string.nothing), Modifier.fillMaxWidth().padding(40.dp), color = Muted, textAlign = TextAlign.Center)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(list, key = { it.place.id }) { s ->
                    Row(Modifier.fillMaxWidth().clickable { open = s }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Mark(s.place.kind, 18.dp); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.place.name(say.greek), style = MaterialTheme.typography.titleMedium, color = if (s.visible) Color(0xFFEFF4F7) else Muted)
                            val note = listOf(say.height(s.place), s.place.sub(say.greek), say.country(s.place, m.scene?.country.orEmpty())).filter { it.isNotEmpty() }.joinToString(" · ")
                            Text(note, style = MaterialTheme.typography.bodySmall, color = Muted)
                            if (!s.visible) Text(stringResource(R.string.hidden), style = MaterialTheme.typography.bodySmall, color = Color(0xFFF2B27A))
                        }
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 10.dp)) {
                            Text(say.far(s.meters), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                            Text("${say.dir(s.az)} ${Math.round(s.az) % 360}°", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                    HorizontalDivider(color = Color(0xFF1D3242))
                }
            }
        }
        open?.let { PlaceCard(m, it, say, true, Modifier.align(Alignment.BottomCenter).padding(12.dp)) { open = null } }
    }
}

/** Dots and names on the map. */
private class Dots(private val m: Model, private val say: Say, private val dp: Float, private val onTap: (Seen?) -> Unit) : Overlay() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * dp; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val pt = Point(); private val hits = ArrayList<Pair<Seen, android.graphics.PointF>>()
    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val pr = map.projection; hits.clear(); val used = ArrayList<android.graphics.RectF>()
        m.spot?.let { s ->
            pr.toPixels(GeoPoint(s.lat, s.lon), pt); val x = pt.x.toFloat(); val y = pt.y.toFloat()
            val r = 90 * dp; fill.shader = android.graphics.RadialGradient(x, y, r, 0x99E0691A.toInt(), 0x00E0691A, android.graphics.Shader.TileMode.CLAMP)
            c.drawArc(x - r, y - r, x + r, y + r, (m.heading() - 90 - 28).toFloat(), 56f, true, fill); fill.shader = null
            fill.color = -1; c.drawCircle(x, y, 9 * dp, fill); fill.color = 0xFFE0691A.toInt(); c.drawCircle(x, y, 6.5f * dp, fill)
            used += android.graphics.RectF(x - 10 * dp, y - 10 * dp, x + 10 * dp, y + 10 * dp)
        }
        for (s in m.scene?.visible.orEmpty()) {
            if (!m.shows(s.place)) continue
            pr.toPixels(GeoPoint(s.place.spot.lat, s.place.spot.lon), pt); val x = pt.x.toFloat(); val y = pt.y.toFloat()
            if (x < 0 || y < 0 || x > map.width || y > map.height) continue
            val n = s.place.name(say.greek); val w = text.measureText(n) / 2 + 3 * dp
            val b = android.graphics.RectF(x - w, y - 6 * dp, x + w, y + 20 * dp)
            if (used.any { android.graphics.RectF.intersects(it, b) }) continue
            used += b; hits += s to android.graphics.PointF(x, y)
            fill.color = 0xFF10202C.toInt(); c.drawCircle(x, y, 5.6f * dp, fill); fill.color = Painter.tint(s.place.kind); c.drawCircle(x, y, 4 * dp, fill)
            text.style = Paint.Style.STROKE; text.strokeWidth = 3 * dp; text.color = 0xF0FFFFFF.toInt(); c.drawText(n, x, y + 17 * dp, text)
            text.style = Paint.Style.FILL; text.color = 0xFF10202C.toInt(); c.drawText(n, x, y + 17 * dp, text)
        }
    }
    override fun onSingleTapConfirmed(e: android.view.MotionEvent, map: MapView): Boolean {
        val h = hits.minByOrNull { (_, p) -> kotlin.math.hypot(p.x - e.x, p.y - e.y) }?.takeIf { (_, p) -> kotlin.math.hypot(p.x - e.x, p.y - e.y) < 30 * dp }
        onTap(h?.first); return h != null
    }
}

@Composable
fun MapScreen(m: Model) {
    val say = rememberSay(); val dp = LocalDensity.current.density
    var open by remember { mutableStateOf<Seen?>(null) }
    val map = remember { mutableStateOf<MapView?>(null) }
    Box(Modifier.fillMaxSize()) {
        if (LocalInspectionMode.current) Box(Modifier.fillMaxSize().background(Color(0xFFD6E3E8)))
        else AndroidView({ c ->
            MapView(c).apply {
                setTileSource(TileSourceFactory.MAPNIK); setMultiTouchControls(true); isTilesScaledToDpi = true; minZoomLevel = 5.0; maxZoomLevel = 18.0
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                val s = m.spot; controller.setZoom(if (s == null) 6.8 else 10.0); controller.setCenter(s?.let { GeoPoint(it.lat, it.lon) } ?: GeoPoint(38.4, 24.0))
                overlays += MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?) = false
                    override fun longPressHelper(p: GeoPoint): Boolean { m.lookFrom(Lookout(Spot(p.latitude, p.longitude), null, null)); m.tab = Tab.View; return true }
                })
                overlays += Dots(m, say, dp) { open = it }
                onResume(); map.value = this
            }
        }, Modifier.fillMaxSize(), onRelease = { it.onPause(); it.onDetach() }, update = { m.scene; m.peaks; m.summits; m.islands; m.villages; it.invalidate() })
        Column(Modifier.statusBarsPadding().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            KindChips(m, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp))
            Text(stringResource(R.string.map_hint), color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xD9101E29)).padding(10.dp, 6.dp))
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (m.here != null || m.from != null) SmallFloatingActionButton({
                if (m.from != null && m.here != null) m.lookFrom(null)
                m.spot?.let { map.value?.controller?.animateTo(GeoPoint(it.lat, it.lon)) }
            }, containerColor = Amber, contentColor = Color(0xFF2A1E00)) { Icon(Icons.Default.MyLocation, stringResource(R.string.back_here)) }
            open?.let { PlaceCard(m, it, say, true) { open = null } }
            Text("© OpenStreetMap contributors", color = Color(0xFF10202C), style = MaterialTheme.typography.labelSmall, modifier = Modifier.background(Color(0xCCFFFFFF)).padding(4.dp, 1.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(m: Model) {
    if (m.packsOpen) { PacksScreen(m); return }
    val say = rememberSay()
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Choice(stringResource(R.string.set_range), null, listOf(30, 75, 150, 220).map { it to say.far(it * 1000.0) }, m.maxKm) { m.maxKm = it }
        Choice(stringResource(R.string.set_density), null, listOf(0 to stringResource(R.string.few), 1 to stringResource(R.string.normal), 2 to stringResource(R.string.many)), m.density) { m.density = it }
        Choice(stringResource(R.string.set_above), stringResource(R.string.set_above_note), listOf(2, 10, 20, 50).map { it to say.meters(it) }, m.above) { m.above = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.set_colours), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                Text(stringResource(R.string.set_colours_note), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Switch(m.colours, { m.colours = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.set_fit), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                Text(stringResource(R.string.set_fit_note), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Switch(m.autoFit, { m.autoFit = it })
        }
        Column {
            Row { Text(stringResource(R.string.set_scale), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7)); Text(if (m.scale > 0) "+${m.scale}%" else "${m.scale}%", color = Amber, fontWeight = FontWeight.SemiBold) }
            Text(stringResource(R.string.set_scale_note), style = MaterialTheme.typography.bodySmall, color = Muted)
            Slider(m.scale.toFloat(), { m.scale = Math.round(it) }, valueRange = -20f..20f)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable { m.packsOpen = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.packs_title), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                Text(stringResource(R.string.packs_note), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Amber)
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.auto_update), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                Switch(m.autoUpdate, { m.autoUpdate = it })
            }
            TextButton({ m.checkUpdate(true) }, enabled = !m.checking, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.offset(x = (-6).dp)) { Text(stringResource(if (m.checking) R.string.checking else R.string.check_now)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
            Text("${stringResource(R.string.app_name)} ${BuildConfig.VERSION_NAME}", color = Muted, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.accuracy_text), color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.about_text), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(title: String, note: String?, options: List<Pair<Int, String>>, value: Int, set: (Int) -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((v, t) in options) FilterChip(v == value, { set(v) }, { Text(t) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Amber, selectedLabelColor = Color(0xFF2A1E00))) }
}

/** Countries to download, the one you are in first. */
@Composable
fun PacksScreen(m: Model) {
    val say = rememberSay()
    LaunchedEffect(Unit) { m.listPacks() }
    val have = m.installed.associateBy { it.id }
    val near = m.suggested().map { it.id }.toSet()
    val order = remember(m.offered, m.installed, near, say) {
        val c = java.text.Collator.getInstance(java.util.Locale.forLanguageTag(if (say.greek) "el" else "en"))
        (m.offered + m.installed.filter { p -> m.offered.none { it.id == p.id } }).sortedWith(compareBy<com.polemarxos.horizontag.net.Pack> { it.id !in have }.thenBy { it.id !in near }.thenComparing({ it.name(say.greek) }, c))
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton({ m.packsOpen = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White) }
            Text(stringResource(R.string.packs_title), style = MaterialTheme.typography.titleLarge, color = Color(0xFFEFF4F7))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
            item { Text(stringResource(R.string.packs_help), style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(bottom = 10.dp)) }
            items(order, key = { it.id }) { p ->
                val old = have[p.id]; val step = m.loading[p.id]
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(p.name(say.greek), style = MaterialTheme.typography.titleMedium, color = Color(0xFFEFF4F7))
                        Text(if (step != null) "${(step * 100).toInt()}%" else if (old != null) stringResource(R.string.on_phone, say.size(p.size)) else say.size(p.size), style = MaterialTheme.typography.bodySmall, color = if (old != null) Color(0xFFB6DB8A) else Muted)
                        if (step != null) LinearProgressIndicator({ step }, Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    if (step == null) {
                        if (old == null || old.version != p.version) FilledTonalButton({ m.fetch(p) }) { Text(stringResource(if (old == null) R.string.download else R.string.renew)) }
                        if (old != null) IconButton({ m.remove(old) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Muted) }
                    }
                }
                HorizontalDivider(color = Color(0xFF1D3242))
            }
        }
    }
}
