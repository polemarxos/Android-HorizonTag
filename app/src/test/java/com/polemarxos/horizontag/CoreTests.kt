package com.polemarxos.horizontag

import com.polemarxos.horizontag.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

class CoreTests {
    companion object {
        val assets = File(System.getProperty("assets")!!)
        val base = Volume("base", Atlas.BASE) { n -> File(assets, "base/$n").takeIf { it.exists() }?.inputStream() }
        val atlas = Atlas(base, emptyList()); val land = atlas.land
        val places by lazy { atlas.known() }
        val viewer = Viewer(land)
    }
    private fun scene(la: Double, lo: Double, km: Int = 200) = viewer.scene(atlas.near(Spot(la, lo), km), Spot(la, lo), 2.0, km)
    private fun Scene.find(n: String, k: Kind) = items.firstOrNull { it.place.kind == k && it.place.el.startsWith(n) }
    private fun Scene.sees(n: String, k: Kind, az: ClosedFloatingPointRange<Double>) {
        val s = find(n, k); assertNotNull("$n not found", s)
        println("$n az %.1f alt %.2f km %.1f visible ${s!!.visible} step ${s.place.height}".format(s.az, s.alt, s.meters / 1000))
        assertTrue("$n hidden", s.visible); assertTrue("$n at ${s.az}", s.az in az)
    }

    @Test fun geometry() {
        val a = Spot(37.9838, 23.7275); val t = Spot(40.6401, 22.9444)
        assertEquals(303.0, Geo.distance(a, t) / 1000, 3.0)
        assertEquals(347.4, Geo.bearing(a, t), 0.6)
        val b = Geo.ahead(a, 60.0, 50_000.0); assertEquals(50_000.0, Geo.distance(a, b), 1.0); assertEquals(60.0, Geo.bearing(a, b), 0.01)
        assertEquals(-20.0, Geo.turn(10.0, 350.0), 1e-9); assertEquals(20.0, Geo.turn(350.0, 10.0), 1e-9)
        assertEquals(68.3, Geo.drop(31_620.0), 0.6)
    }

    @Test fun terrainHeights() {
        assertTrue(abs(land.height(37.9819, 23.7431) - 250) < 40) // Lycabettus
        assertTrue(land.height(40.0856, 22.3586) > 2600)
        assertEquals(0f, land.height(36.9, 24.0), 0.6f)
        // No step where two tiles meet
        for (i in 0..50) { val la = 38.0 + i / 50.0; assertTrue(abs(land.height(la, 21.99999) - land.height(la, 22.00001)) < 1.5) }
        for (i in 0..50) { val lo = 22.0 + i / 50.0; assertTrue(abs(land.height(38.00001, lo) - land.height(37.99999, lo)) < 1.5) }
    }

    /** A named peak must sit on high ground in the terrain data. */
    @Test fun heightsAgree() {
        val p = places.filter { it.kind == Kind.Peak && !it.approx && it.country == "GR" }
        val off = p.map { it.height - land.height(it.spot.lat, it.spot.lon) }
        println("peaks ${p.size} median ${off.sorted()[off.size / 2]} off by >100: ${off.count { abs(it) > 100 }}")
        assertTrue(off.count { abs(it) > 100 } < p.size / 100)
    }

    @Test fun lycabettus() {
        val s = scene(37.9819, 23.7431)
        println("ground ${s.ground} items ${s.items.size} visible ${s.visible.size}")
        s.visible.take(45).forEach { println("  %-28s %5.1f° %6.2f° %6.1f km  %5d m  %.0f".format(it.place.el, it.az, it.alt, it.meters / 1000, it.place.height, it.score)) }
        s.sees("Πάρνηθα", Kind.Peak, 350.0..360.0); s.sees("Πεντέλη", Kind.Peak, 35.0..60.0); s.sees("Υμηττός", Kind.Peak, 110.0..135.0)
        s.sees("Αίγινα", Kind.Island, 200.0..235.0); s.sees("Σαλαμίνα", Kind.Island, 230.0..275.0)
        assertFalse(s.find("Όλυμπος", Kind.Peak)?.visible ?: false)
    }

    @Test fun famousViews() {
        scene(40.6264, 22.9484).sees("Όλυμπος", Kind.Peak, 215.0..230.0) // White Tower, Thessaloniki
        scene(40.0856, 22.3586).sees("Άθως", Kind.Peak, 80.0..92.0)
        scene(40.0856, 22.3586).sees("Κίσσαβος", Kind.Peak, 130.0..145.0)
        scene(35.3445, 25.1360).apply { sees("Δία", Kind.Island, 0.0..60.0); sees("Ψηλορείτης", Kind.Peak, 240.0..260.0) } // Heraklion harbour
        scene(38.2466, 21.7346).apply { sees("Παναχαϊκό", Kind.Peak, 95.0..125.0); sees("Βαράσοβα", Kind.Peak, 300.0..330.0) } // Patras
        scene(37.6499, 24.0269).apply { sees("Μακρόνησος", Kind.Island, 60.0..110.0); sees("Κέα", Kind.Island, 90.0..115.0) } // Sounio
        val sant = scene(36.4166, 25.4324); sant.visible.filter { it.place.kind == Kind.Island }.take(12).forEach { println("  ${it.place.el} ${it.az.toInt()} ${(it.meters / 1000).toInt()} km") }
        assertNull(sant.find("Σαντορίνη", Kind.Island))
    }

    @Test fun panoramaMatchesTheRays() {
        val at = Spot(37.9819, 23.7431); val eye = viewer.ground(at) + 2
        val t0 = System.nanoTime(); val p = viewer.panorama(at, eye); println("panorama ${(System.nanoTime() - t0) / 1_000_000} ms")
        val t1 = System.nanoTime(); viewer.scene(places, at, 2.0, 150); println("scene ${(System.nanoTime() - t1) / 1_000_000} ms")
        val d = (0 until 360 step 5).map { abs(p.skyAt(it + 0.01) - viewer.horizon(at, eye, it.toDouble(), 200_000.0)) }
        println("skyline difference max ${d.max()} mean ${d.average()}"); assertTrue(d.average() < 0.06)
        java.io.DataOutputStream(File("build/pano.raw").outputStream().buffered()).use { o -> p.pixels.forEach(o::writeInt) }
    }

    @Test fun tagsDoNotCover() {
        val s = scene(37.9819, 23.7431); val px = 20f
        val t = Labels.arrange(s.visible, px, 100f, 8f, 6) { 160f + it.place.el.length * 8 }
        println("tags ${t.size} of ${s.visible.size}"); assertTrue(t.size > 20)
        for (i in t.indices) for (j in 0 until i) {
            val a = t[i]; val b = t[j]; val dx = abs(Geo.turn(a.seen.az, b.seen.az)) * px
            val ya = -a.seen.alt * px - a.step * 108; val yb = -b.seen.alt * px - b.step * 108
            assertTrue("${a.seen.place.el} over ${b.seen.place.el}", dx >= (a.width + b.width) / 2 || abs(ya - yb) >= 100)
        }
    }

    @Test fun cyprus() {
        scene(34.6741, 33.0434).apply { println("Limassol: country $country, ${visible.size} visible"); assertEquals("CY", country); sees("Όλυμπος (Τρόοδος)", Kind.Peak, 325.0..340.0) }
        val k = scene(35.3417, 33.3194); k.visible.take(8).forEach { println("  Kyrenia: ${it.place.el} ${it.az.toInt()} ${(it.meters / 1000).toInt()} km ${it.place.country}") }
        assertTrue(k.visible.any { it.place.country == "TR" && it.place.kind == Kind.Peak }) // the Taurus mountains across the sea
        assertTrue(places.any { it.el == "Λευκωσία" }); assertTrue(places.any { it.el == "Πάφος" })
    }

    @Test fun ids() { assertEquals(places.size, places.map { it.id }.toSet().size); assertTrue(places.count { Atlas.keyAt(it.spot) != (it.id / 1_000_000).toInt() } < 5) }

    /** Real country packs, when a folder with them is given: unpacked, joined with the app's data and looked at from well known spots. */
    @Test fun packs() {
        val dir = File(System.getProperty("packs") ?: return)
        fun volume(id: String): Volume {
            val z = java.util.zip.ZipFile(File(dir, "$id.zip")); val tiles = z.entries().toList().mapNotNull { Regex("(?:dem|places)/(-?\\d+)_(-?\\d+).bin").matchEntire(it.name) }.map { Atlas.key(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.toSet()
            return Volume(id, tiles) { n -> z.getEntry(n)?.let(z::getInputStream) }
        }
        class V(val pack: String, val from: String, val la: Double, val lo: Double, val name: String, val top: Spot)
        for (v in listOf(V("IT", "Naples", 40.8333, 14.2500, "Vesuvi", Spot(40.8214, 14.4261)), V("FR", "Chamonix", 45.9237, 6.8694, "Mont Blanc", Spot(45.8326, 6.8652)), V("CH", "Zermatt", 46.0207, 7.7491, "Matterhorn", Spot(45.9764, 7.6586)),
            V("ES", "Granada", 37.1773, -3.5986, "Mulhac", Spot(37.0535, -3.3113)), V("GB", "Fort William", 56.8198, -5.1052, "Ben Nevis", Spot(56.7969, -5.0036)), V("XI", "La Laguna", 28.4874, -16.3159, "Teide", Spot(28.2723, -16.6425)),
            V("IS", "Reykjavik", 64.1466, -21.9426, "Esja", Spot(64.243, -21.715)), V("NO", "Tromso", 69.6492, 18.9553, "Tromsdalstinden", Spot(69.607, 19.146)), V("AL", "Tirana", 41.3275, 19.8187, "Dajt", Spot(41.3653, 19.9281)), V("TR", "Kayseri", 38.7312, 35.4787, "Erciyes", Spot(38.5318, 35.4469)), V("SI", "Bled", 46.3683, 14.1146, "Triglav", Spot(46.3783, 13.8367)))) {
            if (!File(dir, "${v.pack}.zip").exists()) { println("no pack ${v.pack}"); continue }
            val a = Atlas(base, listOf(volume(v.pack))); val at = Spot(v.la, v.lo); assertTrue(a.covers(at))
            val t0 = System.nanoTime(); val near = a.near(at, 150); val s = Viewer(a.land).scene(near, at, 2.0, 150)
            val hit = s.items.filter { it.place.en.contains(v.name, true) && it.place.kind != Kind.Village }.maxByOrNull { it.score }
            println("%s %s: near %d, in sight %d, %d ms; %s az %.0f h %d %s".format(v.pack, v.from, near.size, s.visible.size, (System.nanoTime() - t0) / 1_000_000, hit?.place?.en, hit?.az ?: -1.0, hit?.place?.height ?: 0, "${hit?.visible} summit ${hit?.summit}"))
            println("     " + s.visible.take(9).joinToString { it.place.en }); assertEquals(near.size, near.map { it.id }.toSet().size)
            assertNotNull(v.name, hit); assertTrue(kotlin.math.abs(Geo.turn(hit!!.az, Geo.bearing(at, v.top))) < if (v.name == "Esja" || !hit.summit) 25 else 4)
        }
    }

    @Test fun packList() {
        val l = com.polemarxos.horizontag.net.Pack.list(File(assets, "packs.json").readText())
        println(l.joinToString { "${it.id} ${it.name(true)}/${it.name(false)} ${it.size / 1_000_000}" }); assertTrue(l.all { it.sha256.length == 64 && it.core.isNotEmpty() && it.name(true).length > 2 })
    }

    @Test fun updates() {
        val u = com.polemarxos.horizontag.net.Updater
        assertTrue(u.newer("1.10.0", "1.9.9")); assertFalse(u.newer("1.0.0", "1.0.0")); assertFalse(u.newer("0.9", "1.0.0"))
        val p = u.parse("""{"tag_name":"v1.2.0","body":"## What's new\n- One\n- Two\n\n### Install\nx","assets":[{"name":"other.apk","browser_download_url":"a"},{"name":"HorizonTag.apk","browser_download_url":"https://x/y","size":5,"digest":"sha256:ab"}]}""")!!
        assertEquals("1.2.0", p.version); assertEquals("- One\n- Two", p.notes); assertEquals("https://x/y", p.url); assertEquals("ab", p.sha256)
        assertNull(u.parse("""{"tag_name":"v1","assets":[]}"""))
    }

    @Test fun shapes() {
        val at = Spot(37.9819, 23.7431); val s = scene(37.9819, 23.7431, 150); val near = atlas.near(at, 150)
        val t0 = System.nanoTime(); val f = Shapes.find(land, near, at, s.eye, 150); println("shapes ${(System.nanoTime() - t0) / 1_000_000} ms, ${f.lines.size} in sight")
        fun id(n: String, k: Kind) = near.filter { it.kind == k && it.el == n }.maxBy { it.weight }
        fun top(n: String, k: Kind): Float { val l = f.lines[id(n, k).id]; assertNotNull("no outline for $n", l); val x = l!!.indices.filter { !l[it].isNaN() }.maxBy { l[it] }; println("$n: top ${l[x]}° at ${x * Panorama.STEP}°, ${l.count { !it.isNaN() }} columns"); return (x * Panorama.STEP).toFloat() }
        for ((n, k) in listOf("Πάρνηθα" to Kind.Peak, "Πεντέλη" to Kind.Peak, "Υμηττός" to Kind.Peak, "Αιγάλεω" to Kind.Peak, "Κιθαιρώνας" to Kind.Peak, "Σαλαμίνα" to Kind.Island, "Αίγινα" to Kind.Island))
            assertTrue(n, abs(Geo.turn(top(n, k).toDouble(), s.find(n, k)!!.az)) < 9)
        // A lower summit belongs to its mountain, a mountain on a small island to the island
        assertEquals(id("Πάρνηθα", Kind.Peak).id, f.of(near.first { it.el == "Κυρά" && it.height == 1160 }))
        assertEquals(id("Αίγινα", Kind.Island).id, f.of(id("Όρος (Ελλάνιο)", Kind.Peak)))
        // An outline is never above the skyline
        val p = viewer.panorama(at, s.eye); for (l in f.lines.values) for (x in l.indices step 7) if (!l[x].isNaN()) assertTrue(l[x] < p.skyline[x] + 0.6f)
        val o = places.filter { it.main && Geo.distance(it.spot, Spot(40.0856, 22.3586)) < 9000 }.map { it.el }; println("main around Olympus: $o")
        println("mountains ${places.count { it.main && it.country == "GR" }} of ${places.count { it.kind == Kind.Peak && it.country == "GR" }}")
        assertTrue(places.first { it.el == "Όλυμπος" && it.height == 2918 }.main); assertFalse(places.first { it.el == "Σκολιό" }.main)
        val c = Hues.assign((1L..40L).associateWith { it * 9.0 }).values.toList(); for (i in 1 until c.size) assertNotEquals(c[i], c[i - 1])
    }

    @Test fun data() {
        for (n in listOf("Όλυμπος", "Ταΰγετος", "Ψηλορείτης", "Παρνασσός", "Γράμμος", "Τύμφη", "Λυκαβηττός")) assertTrue(n, places.any { it.kind == Kind.Peak && it.el == n })
        for (n in listOf("Κρήτη", "Εύβοια", "Ύδρα", "Σπέτσες", "Παξοί|Παξός", "Μύκονος", "Καστελλόριζο|Μεγίστη", "Γαύδος", "Ψαρά", "Θηρασία", "Δήλος", "Σκιάθος", "Πάτμος", "Χάλκη", "Νίσυρος", "Ανάφη", "Σίκινος", "Φολέγανδρος", "Κίμωλος"))
            if (places.none { p -> p.kind == Kind.Island && n.split("|").any { p.el.contains(it) } }) println("MISSING ISLAND $n")
        for (n in listOf("Αράχωβα|Αράχοβα", "Μέτσοβο", "Δημητσάνα", "Ζαγορά", "Μονεμβασιά|Μονεμβασία", "Οία", "Πλάκα", "Ανώγεια", "Καρυές", "Θεσσαλονίκη", "Αθήνα", "Καλαμάτα"))
            if (places.none { p -> p.kind == Kind.Village && n.split("|").any { p.el.contains(it) } }) println("MISSING VILLAGE $n")
        places.forEach { assertTrue(it.el, it.el.isNotBlank() && it.en.isNotBlank() && it.height in -5..4000) }
        assertEquals("ψηλορειτησ", plain("Ψηλορείτης").replace('ς', 'σ'))
    }

    /** Directions land where the camera would show them: right is right, up is up, the edge matches the camera's width. */
    @Test fun lens() {
        val r = FloatArray(9); val o = FloatArray(2); val w = 1080f; val h = 2000f
        com.polemarxos.horizontag.ui.Compass.pose(r, 96.0, 5.0)
        val f = com.polemarxos.horizontag.ui.Lens.focal(w, h, 66f, 1f)
        val g = com.polemarxos.horizontag.ui.Lens(r, 4.0, 0.0, w, h, f) // magnetic 96 + 4 = true 100
        assertTrue(g.at(100.0, 5.0, o)); assertEquals(w / 2, o[0], 0.5f); assertEquals(h / 2, o[1], 0.5f)
        g.at(105.0, 5.0, o); assertTrue(o[0] > w / 2 + 50); g.at(100.0, 10.0, o); assertTrue(o[1] < h / 2 - 50)
        g.at(100.0, 38.0, o); assertEquals(0f, o[1], 1f) // 33 degrees up = top edge
        assertFalse(g.at(280.0, 0.0, o)); assertEquals(0f, g.roll, 0.01f)
        // Phone turned 20 degrees clockwise: the world tilts the other way
        val a = Math.toRadians(20.0); val c = kotlin.math.cos(a).toFloat(); val n = kotlin.math.sin(a).toFloat(); val q = FloatArray(9)
        for (i in 0..2) { q[i * 3] = c * r[i * 3] - n * r[i * 3 + 1]; q[i * 3 + 1] = n * r[i * 3] + c * r[i * 3 + 1]; q[i * 3 + 2] = r[i * 3 + 2] }
        assertEquals(-20f, com.polemarxos.horizontag.ui.Lens(q, 4.0, 0.0, w, h, f).roll, 0.1f)
    }
}
