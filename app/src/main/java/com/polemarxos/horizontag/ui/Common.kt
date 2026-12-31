package com.polemarxos.horizontag.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.polemarxos.horizontag.R
import com.polemarxos.horizontag.core.Kind
import com.polemarxos.horizontag.core.Place
import com.polemarxos.horizontag.core.Seen
import java.text.NumberFormat
import java.util.Locale

/** Texts for distances, heights and directions in the language of the app. */
class Say(private val ctx: Context) {
    private val locale: Locale = ctx.resources.configuration.locales[0]
    val greek = locale.language == "el"
    private val whole = NumberFormat.getIntegerInstance(locale)
    private val one = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1; minimumFractionDigits = 1 }
    private val dirs = ctx.getString(R.string.dirs).split(",")
    fun meters(m: Number): String = ctx.getString(R.string.meters, whole.format(Math.round(m.toDouble())))
    fun far(m: Double): String = if (m < 950) meters(Math.round(m / 10) * 10) else ctx.getString(R.string.km, if (m < 9950) one.format(m / 1000) else whole.format(Math.round(m / 1000)))
    fun size(b: Long) = (if (b < 9_950_000) one.format(b / 1e6) else whole.format(Math.round(b / 1e6))) + " MB"
    fun height(p: Place) = meters(p.height).let { if (p.approx) "~$it" else it }
    fun heightLong(p: Place) = meters(p.height).let { if (p.approx) ctx.getString(R.string.about, it) else it }
    fun dir(az: Double) = dirs[((az + 22.5) / 45).toInt() % 8]
    fun tag(s: Seen) = "${height(s.place)} · ${far(s.meters)}"
    /** The country, when it is not the one you are in. */
    fun country(p: Place, home: String) = when (p.country.trim()) { "", home -> ""; "MK" -> ctx.getString(R.string.mk); else -> Locale.Builder().setRegion(p.country).build().getDisplayCountry(locale) }
    fun name(l: Lookout) = (if (greek) l.el else l.en) ?: ctx.getString(R.string.picked_spot)
}

@Composable
fun rememberSay(): Say { val c = LocalContext.current; val conf = LocalConfiguration.current; return remember(conf.locales) { Say(c) } }

fun Kind.color() = Color(Painter.tint(this))
val Kind.plural get() = when (this) { Kind.Peak -> R.string.peaks; Kind.Island -> R.string.islands; Kind.Village -> R.string.villages }
val Kind.single get() = when (this) { Kind.Peak -> R.string.peak; Kind.Island -> R.string.island; Kind.Village -> R.string.village }

@Composable
fun Mark(k: Kind, size: Dp = 14.dp) = Canvas(Modifier.size(size)) {
    val w = this.size.width; val c = k.color()
    when (k) {
        Kind.Peak -> drawPath(Path().apply { moveTo(0f, w * 0.9f); lineTo(w / 2, w * 0.1f); lineTo(w, w * 0.9f); close() }, c)
        Kind.Island -> { drawArc(c, 180f, 180f, true, androidx.compose.ui.geometry.Offset(w * 0.1f, w * 0.15f), androidx.compose.ui.geometry.Size(w * 0.8f, w)); drawRoundRect(c, androidx.compose.ui.geometry.Offset(0f, w * 0.76f), androidx.compose.ui.geometry.Size(w, w * 0.15f)) }
        Kind.Village -> drawRect(c, androidx.compose.ui.geometry.Offset(w * 0.14f, w * 0.14f), androidx.compose.ui.geometry.Size(w * 0.72f, w * 0.72f))
    }
}

@Composable
fun KindChips(m: Model, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for ((k, small) in listOf(Kind.Peak to false, Kind.Peak to true, Kind.Island to false, Kind.Village to false)) {
        val on = if (small) m.summits else m.shows(k)
        FilterChip(on, { if (small) m.summits = !m.summits else m.toggle(k) }, { Text(stringResource(if (small) R.string.summits else k.plural), maxLines = 1) }, leadingIcon = { Mark(k, if (small) 9.dp else 14.dp) },
            colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xB3101E29), labelColor = Muted, selectedContainerColor = Color(0xF02A4A5E), selectedLabelColor = Color.White),
            border = FilterChipDefaults.filterChipBorder(true, on, borderColor = Color(0x55FFFFFF), selectedBorderColor = Color.Transparent))
    }
}

@Composable
fun Welcome(m: Model) {
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { m.welcomed = true; m.locate() }
    Surface(color = Night, contentColor = Color(0xFFEFF4F7), modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.height(24.dp))
            Box(Modifier.size(132.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(34.dp)), contentAlignment = Alignment.Center) {
                for (d in listOf(R.drawable.ic_bg, R.drawable.ic_fg)) Icon(painterResource(d), null, Modifier.requiredSize(198.dp), tint = Color.Unspecified)
            }
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.welcome_text), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.welcome_perm), style = MaterialTheme.typography.bodyMedium, color = Muted)
            Button({ ask.launch(arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) },
                Modifier.fillMaxWidth().height(54.dp)) { Text(stringResource(R.string.start), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Everything about one place, with what you can do next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceCard(m: Model, s: Seen, say: Say, showMe: Boolean, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val ctx = LocalContext.current; val p = s.place
    Surface(color = Color(0xFF142633), contentColor = Color(0xFFEFF4F7), shape = RoundedCornerShape(18.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 8.dp, end = 6.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(p.kind, 18.dp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name(say.greek), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    val more = listOf(p.sub(say.greek), if (p.name(true) != p.name(false) && !say.greek) p.name(true) else "", say.country(p, m.scene?.country.orEmpty())).filter { it.isNotEmpty() }
                    Text((listOf(stringResource(p.kind.single)) + more).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                IconButton(onClose) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
            }
            Text("${say.heightLong(p)}  ·  ${say.far(s.meters)}  ·  ${say.dir(s.az)} ${Math.round(s.az) % 360}°", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp, end = 10.dp))
            Text(stringResource(if (!s.visible) R.string.hidden else if (!s.summit) R.string.slope else R.string.in_sight), style = MaterialTheme.typography.bodyMedium,
                color = if (s.visible) Color(0xFFB6DB8A) else Color(0xFFF2B27A), modifier = Modifier.padding(top = 2.dp, end = 10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.offset(x = (-10).dp)) {
                if (showMe) TextButton({ m.picked = s; m.tab = Tab.View }) { Text(stringResource(R.string.show_me)) }
                TextButton({ m.lookFrom(Lookout(p.spot, p.el, p.en)); m.tab = Tab.View }) { Text(stringResource(R.string.view_from)) }
                TextButton({
                    val at = "${p.spot.lat},${p.spot.lon}"
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:$at?q=$at(${android.net.Uri.encode(p.name(say.greek))})"))) }
                }) { Text(stringResource(R.string.directions)) }
            }
        }
    }
}
