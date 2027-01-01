package com.polemarxos.horizontag.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.GeomagneticField
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.polemarxos.horizontag.core.*
import com.polemarxos.horizontag.net.Pack
import com.polemarxos.horizontag.net.Shelf
import com.polemarxos.horizontag.net.Updater
import com.polemarxos.horizontag.net.Web
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { View, List, Map, Settings }

/** A place you look from that is not where you are. */
class Lookout(val spot: Spot, val el: String?, val en: String?)

class Model(app: Application) : AndroidViewModel(app), LocationListener {
    private val prefs = app.getSharedPreferences("horizontag", Context.MODE_PRIVATE)
    private val shelf = Shelf(java.io.File(app.filesDir, "packs"))
    private val base = Volume("base", Atlas.BASE) { n -> try { app.assets.open("base/$n") } catch (_: java.io.IOException) { null } }
    @Volatile private var atlas: Atlas? = null
    private fun atlas(): Atlas = atlas ?: synchronized(this) { atlas ?: Atlas(base, shelf.installed().map(shelf::volume)).also { atlas = it } }
    private val viewer get() = Viewer(atlas().land)
    val compass = Compass(app)

    var tab by mutableStateOf(Tab.View)
    var here by mutableStateOf<Spot?>(null); private set
    var from by mutableStateOf<Lookout?>(null); private set
    var scene by mutableStateOf<Scene?>(null); private set
    var pano by mutableStateOf<Panorama?>(null); private set
    var picture by mutableStateOf<Bitmap?>(null); private set
    var shapes by mutableStateOf<Shapes?>(null); private set
    var busy by mutableStateOf(false); private set
    var picked by mutableStateOf<Seen?>(null)
    var results by mutableStateOf<List<Seen>?>(null); private set

    var welcomed by saved("welcomed", false)
    var peaks by saved("peaks", true)
    var islands by saved("islands", true)
    var villages by saved("villages", true)
    var drawn by saved("drawn", false)
    /** Also the lower summits of the mountains. */
    var summits by saved("summits", false)
    var colours by saved("colours", true)
    var maxKm by savedInt("km", 150) { compute() }
    var density by savedInt("density", 1)
    var above by savedInt("above", 2) { compute() }
    var scale by savedInt("scale", 0)

    /** Your own correction of the compass, degrees. Kept until you close the app or travel. */
    var fixAz by mutableFloatStateOf(0f)
    var fixAlt by mutableFloatStateOf(0f)
    /** Corrects the compass by itself from the mountains in the camera picture. */
    var autoFit by saved("autoFit", true)
    /** You moved the line with your finger: that stays until you ask for something else. */
    var byHand by mutableStateOf(false)
    /** The line was found in the picture. */
    var fitted by mutableStateOf(false)
    fun unfix() { fixAz = 0f; fixAlt = 0f; byHand = false; fitted = false }

    val spot: Spot? get() = from?.spot ?: here
    val covered: Boolean get() = spot?.let { s -> Atlas.keyAt(s) in Atlas.BASE || installed.any { Atlas.keyAt(s) in it.tiles } } ?: true

    fun shows(p: Place) = when (p.kind) { Kind.Peak -> if (p.main) peaks else summits; Kind.Island -> islands; Kind.Village -> villages }
    fun shows(k: Kind) = when (k) { Kind.Peak -> peaks; Kind.Island -> islands; Kind.Village -> villages }
    fun toggle(k: Kind) { when (k) { Kind.Peak -> peaks = !peaks; Kind.Island -> islands = !islands; Kind.Village -> villages = !villages } }

    /** Degrees to add to a magnetic direction to get true north. */
    fun declination(): Double = spot?.let { GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble() } ?: 0.0
    fun heading(): Double = (compass.azimuth() + declination() + fixAz + 360) % 360

    private var job: Job? = null
    fun compute() {
        val at = spot ?: return
        if (!covered) { scene = null; pano = null; picture = null; shapes = null; return }
        job?.cancel(); busy = true
        job = viewModelScope.launch {
            val s = withContext(Dispatchers.Default) { build(at) }
            scene = s; picked = picked?.let { p -> withContext(Dispatchers.Default) { viewer.look(p.place, at, s.eye) } }
            val p = withContext(Dispatchers.Default) { viewer.panorama(at, s.eye) }
            val b = withContext(Dispatchers.Default) { p.bitmap() }
            pano = p; picture = b; shapes = null; busy = false
            shapes = withContext(Dispatchers.Default) { find(at, s.eye) }
        }
    }
    private fun build(at: Spot): Scene {
        val a = atlas(); a.land.trim(at, maxOf(maxKm, 200))
        return Viewer(a.land).scene(a.near(at, maxKm), at, above.toDouble(), maxKm)
    }
    private fun find(at: Spot, eye: Double): Shapes { val a = atlas(); return Shapes.find(a.land, a.near(at, maxKm), at, eye, maxKm) }
    private fun Panorama.bitmap() = Bitmap.createBitmap(pixels, Panorama.W, Panorama.H, Bitmap.Config.ARGB_8888)

    /** For screenshots and tests: everything at once, on this thread. */
    fun computeNow(l: Lookout, stand: Boolean = false) {
        if (stand) here = l.spot else from = l; val s = build(l.spot); scene = s; val p = viewer.panorama(l.spot, s.eye); pano = p; picture = p.bitmap(); shapes = find(l.spot, s.eye)
    }

    /** For screenshots: no message about the missing compass. */
    var quiet = false

    fun lookFrom(l: Lookout?) { from = l; picked = null; unfix(); if (l == null) compass.follow(); compute() }

    /** Finds a place anywhere in the data, also hidden or far ones. */
    private var search: Job? = null
    fun search(text: String) {
        search?.cancel()
        val q = plain(text.trim()); val at = spot
        if (q.length < 2 || at == null) { results = null; return }
        search = viewModelScope.launch {
            results = withContext(Dispatchers.Default) { find(q, at) }
        }
    }
    fun find(q: String, at: Spot): List<Seen> {
        val eye = scene?.eye ?: (viewer.ground(at) + 2)
        fun rank(p: Place) = (if (p.key.startsWith(q)) 3000f else if (p.key.contains(" $q") || p.key.contains("($q")) 800f else 0f) + p.weight - (Geo.distance(at, p.spot) / 1000).toFloat()
        return atlas().known().filter { it.key.contains(q) }.sortedByDescending { rank(it) }.take(60)
            .mapNotNull { viewer.look(it, at, eye) }
    }

    // --- countries
    var installed by mutableStateOf(shelf.installed()); private set
    var offered by mutableStateOf<List<Pack>>(emptyList()); private set
    /** Downloads under way: country and how far, 0..1. */
    val loading = androidx.compose.runtime.mutableStateMapOf<String, Float>()
    var message by mutableStateOf<Int?>(null)
    var packsOpen by mutableStateOf(false)

    /** The list inside the app at once, then the newest one if there is internet. */
    fun listPacks() {
        viewModelScope.launch {
            if (offered.isEmpty()) offered = withContext(Dispatchers.IO) { Pack.list(getApplication<Application>().assets.open("packs.json").use { it.readBytes().decodeToString() }) }
            if (!quiet) withContext(Dispatchers.IO) { runCatching { Pack.list(Web.text(Shelf.HOME + "packs.json")) }.getOrNull() }?.let { offered = it }
        }
    }
    /** The countries that have towns where you are looking from. */
    fun suggested(): List<Pack> = spot?.let { s -> val k = Atlas.keyAt(s); offered.filter { k in it.core }.ifEmpty { offered.filter { k in it.tiles } } }.orEmpty().take(4)

    fun fetch(p: Pack) {
        if (p.id in loading) return
        loading[p.id] = 0f
        viewModelScope.launch {
            var last = 0f
            val r = withContext(Dispatchers.IO) { runCatching { shelf.install(p) { f -> if (f - last > 0.01f || f == 1f) { last = f; viewModelScope.launch { if (p.id in loading) loading[p.id] = f } } } } }
            loading.remove(p.id)
            r.exceptionOrNull()?.let { message = if (it is Shelf.NoRoom) com.polemarxos.horizontag.R.string.no_room else com.polemarxos.horizontag.R.string.pack_failed }
            if (r.isSuccess) reload()
        }
    }
    fun remove(p: Pack) { viewModelScope.launch { withContext(Dispatchers.IO) { shelf.remove(p.id) }; reload() } }
    private fun reload() { atlas = null; installed = shelf.installed(); compute() }

    // --- new versions
    var autoUpdate by saved("autoUpdate", true)
    var update by mutableStateOf<Updater.Update?>(null)
    var updating by mutableStateOf<Float?>(null); private set
    var checking by mutableStateOf(false); private set
    fun checkUpdate(asked: Boolean) {
        val now = System.currentTimeMillis()
        if (quiet || checking || !asked && (!autoUpdate || now - prefs.getLong("checked", 0) < 12 * 3_600_000)) return
        checking = true
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Updater.check() } }
            checking = false
            if (r.isSuccess) prefs.edit { putLong("checked", now) }
            val u = r.getOrNull()
            if (u != null) update = u else if (asked) message = if (r.isSuccess) com.polemarxos.horizontag.R.string.newest else com.polemarxos.horizontag.R.string.check_failed
        }
    }
    fun installUpdate() {
        val u = update ?: return; val ctx = getApplication<Application>()
        if (!Updater.mayInstall(ctx)) { Updater.askPermission(ctx); return }
        if (updating != null) return
        updating = 0f
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Updater.download(ctx, u) { f -> updating = f } } }
            updating = null
            r.onSuccess { update = null; Updater.install(ctx, it) }.onFailure { message = com.polemarxos.horizontag.R.string.update_failed }
        }
    }

    // --- location
    private val lm = app.getSystemService(LocationManager::class.java)
    fun mayLocate() = ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission")
    fun locate() {
        if (!mayLocate() || lm == null) return
        val all = lm.allProviders.filter { it != LocationManager.PASSIVE_PROVIDER }
        if (here == null) all.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { System.currentTimeMillis() - it.time < 30 * 60_000 }.maxByOrNull { it.time }?.let(::onLocationChanged)
        for (p in all) runCatching { lm.requestLocationUpdates(p, 5000, 25f, this, android.os.Looper.getMainLooper()) }
    }
    fun stopLocating() { lm?.removeUpdates(this) }

    private var best: Location? = null
    override fun onLocationChanged(l: Location) {
        val b = best
        // A rough fix does not replace a recent good one
        if (b != null && l.elapsedRealtimeNanos - b.elapsedRealtimeNanos < 60_000_000_000 && l.accuracy > b.accuracy * 2 + 20) return
        best = l
        val s = Spot(l.latitude, l.longitude); val old = here
        val moved = old?.let { Geo.distance(it, s) } ?: Double.MAX_VALUE
        if (moved < 60) return
        if (moved > 5000) unfix()
        here = s
        if (from == null) compute()
    }
    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    override fun onCleared() { stopLocating(); compass.stop() }

    private inner class Saved(val key: String, val first: Boolean) : kotlin.properties.ReadWriteProperty<Any?, Boolean> {
        private var v by mutableStateOf(prefs.getBoolean(key, first))
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = v
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) { v = value; prefs.edit { putBoolean(key, value) } }
    }
    private fun saved(key: String, first: Boolean) = Saved(key, first)
    private inner class SavedInt(val key: String, first: Int, val then: () -> Unit) : kotlin.properties.ReadWriteProperty<Any?, Int> {
        private var v by mutableIntStateOf(prefs.getInt(key, first))
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = v
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Int) { if (v == value) return; v = value; prefs.edit { putInt(key, value) }; then() }
    }
    private fun savedInt(key: String, first: Int, then: () -> Unit = {}) = SavedInt(key, first, then)
}
