package com.polemarxos.horizontag

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.polemarxos.horizontag.core.*
import com.polemarxos.horizontag.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "el-w400dp-h870dp-xxhdpi")
class Screens {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val lyc = Lookout(Spot(37.9819, 23.7431), "Λυκαβηττός", "Lycabettus")
    private val wt = Lookout(Spot(40.6264, 22.9484), "Λευκός Πύργος", "White Tower")
    private val san = Lookout(Spot(36.4322, 25.4227), "Ημεροβίγλι", "Imerovigli")

    private fun shoot(file: String, at: Lookout?, az: Double = 0.0, alt: Double = 2.0, font: Float = 1f, inspect: Boolean = false, set: (Model) -> Unit = {}) {
        val m = Model(ApplicationProvider.getApplicationContext<Application>())
        m.welcomed = true; m.quiet = true; if (at != null) m.computeNow(at)
        m.compass.point(az - m.declination(), alt); set(m)
        compose.mainClock.autoAdvance = false
        compose.setContent { val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font), LocalInspectionMode provides inspect) { MaterialTheme(colorScheme = Colors) { App(m) } } }
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage("build/shots/$file.png")
    }
    private fun Model.pick(n: String, k: Kind) { picked = scene!!.items.first { it.place.kind == k && it.place.el.startsWith(n) } }

    @Test fun a1() = shoot("a1_lycabettus_n", lyc, 0.0)
    @Test fun a2() = shoot("a2_lycabettus_sw", lyc, 225.0, 0.0) { it.pick("Αίγινα", Kind.Island) }
    @Test fun a3() = shoot("a3_thessaloniki", wt, 222.0)
    @Test fun a4() = shoot("a4_santorini", san, 20.0, 0.0)
    @Test fun a5() = shoot("a5_turn", lyc, 100.0) { it.pick("Πάρνηθα", Kind.Peak) }
    @Config(qualifiers = "el-w870dp-h400dp-land-xxhdpi") @Test fun a6() = shoot("a6_land", lyc, 285.0, 1.0)
    @Test fun b1() = shoot("b1_list", lyc) { it.tab = Tab.List }
    @Test fun b2() = shoot("b2_settings", lyc) { it.tab = Tab.Settings }
    @Test fun b3() = shoot("b3_map", lyc, inspect = true) { it.tab = Tab.Map }
    @Test fun b4() = shoot("b4_welcome", null) { it.welcomed = false }
    @Test fun b5() = shoot("b5_noloc", null)
    @Config(qualifiers = "el-w320dp-h640dp-xhdpi") @Test fun c1() = shoot("c1_small_view", lyc, 48.0, font = 1.3f) { it.pick("Πεντέλη", Kind.Peak) }
    @Config(qualifiers = "el-w320dp-h640dp-xhdpi") @Test fun c2() = shoot("c2_small_list", lyc, font = 1.3f) { it.tab = Tab.List }
    @Config(qualifiers = "el-w320dp-h640dp-xhdpi") @Test fun c3() = shoot("c3_small_settings", lyc, font = 1.3f) { it.tab = Tab.Settings }
    @Config(qualifiers = "en-w320dp-h640dp-xhdpi") @Test fun c4() = shoot("c4_small_welcome", null, font = 1.3f) { it.welcomed = false }
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun d1() = shoot("d1_en", lyc, 260.0)

    @Test fun e1() = shoot("e1_packs", lyc) { it.tab = Tab.Settings; it.packsOpen = true; it.listPacks(); org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(500); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    @Test fun e2() = shoot("e2_update", lyc) { it.update = com.polemarxos.horizontag.net.Updater.Update("1.1.0", "- Κάτι νέο\n- Κάτι που διορθώθηκε", "", 1, null) }
    @Test fun e3() = shoot("e3_away", null) { it.lookFrom(Lookout(Spot(46.8, 8.3), null, null)); it.listPacks(); Thread.sleep(600); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    @Config(qualifiers = "el-w320dp-h640dp-xhdpi") @Test fun e4() = shoot("e4_small_packs", lyc, font = 1.3f) { it.tab = Tab.Settings; it.packsOpen = true; it.listPacks(); Thread.sleep(600); org.robolectric.shadows.ShadowLooper.idleMainLooper() }

    /** Pictures for the release and the site: Greek and English. */
    private fun store(n: Int, en: Boolean, at: Lookout, az: Double, alt: Double, set: (Model) -> Unit = {}) {
        val m = Model(ApplicationProvider.getApplicationContext<Application>())
        m.welcomed = true; m.quiet = true; m.drawn = true; m.computeNow(at, true); m.compass.point(az - m.declination(), alt); set(m)
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme(colorScheme = Colors) { App(m) } }
        repeat(12) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage(java.io.File("../store/screenshots/${if (en) "" else "el/"}$n.png").absolutePath)
    }
    private fun one(n: Int, en: Boolean) = when (n) {
        1 -> store(1, en, wt, 222.0, 2.0)
        2 -> store(2, en, lyc, 262.0, 1.0)
        3 -> store(3, en, lyc, 225.0, 0.0) { it.pick("Αίγινα", Kind.Island) }
        4 -> store(4, en, lyc, 100.0, 2.0) { it.pick("Πάρνηθα", Kind.Peak) }
        5 -> store(5, en, lyc, 0.0, 0.0) { it.tab = Tab.List }
        else -> store(6, en, lyc, 0.0, 0.0) { it.tab = Tab.Settings; it.packsOpen = true; it.listPacks(); Thread.sleep(600); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    }
    @Test fun s1() = one(1, false)
    @Test fun s2() = one(2, false)
    @Test fun s3() = one(3, false)
    @Test fun s4() = one(4, false)
    @Test fun s5() = one(5, false)
    @Test fun s6() = one(6, false)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t1() = one(1, true)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t2() = one(2, true)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t3() = one(3, true)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t4() = one(4, true)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t5() = one(5, true)
    @Config(qualifiers = "en-w400dp-h870dp-xxhdpi") @Test fun t6() = one(6, true)

    @Test fun f1() = shoot("f1_summits", wt, 222.0) { it.summits = true }
    @Test fun f2() = shoot("f2_plain", wt, 222.0) { it.colours = false }
    @Test fun f3() = shoot("f3_naxos", Lookout(Spot(37.0310, 25.4310), "Νάξος", "Naxos"), 215.0, 0.0)
    @Test fun f4() = shoot("f4_chania", Lookout(Spot(35.5180, 24.0180), "Χανιά", "Chania"), 185.0, 3.0)

    private fun camera() = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(android.Manifest.permission.CAMERA)
    private fun aligning(file: String, font: Float, name: String) { camera(); shoot(file, null, font = font) { it.computeNow(lyc, true); it.compass.point(48.0, 2.0) }
        compose.onNode(androidx.compose.ui.test.hasContentDescription(name)).performClick(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); repeat(40) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage("build/shots/$file.png") }
    @Test fun g2() = aligning("g2_align", 1f, "Ευθυγράμμιση")
    @Config(qualifiers = "el-w320dp-h640dp-xhdpi") @Test fun g3() = aligning("g3_small_align", 1.3f, "Ευθυγράμμιση")
    @Test fun g1() { camera(); shoot("g1_fitted", null) { it.computeNow(lyc, true); it.fitted = true } }

    @Test fun search() {
        val m = Model(ApplicationProvider.getApplicationContext<Application>()); m.computeNow(lyc)
        fun first(q: String) = m.find(plain(q), lyc.spot).first().place.el
        org.junit.Assert.assertEquals("Όλυμπος", first("ολυμπος")); org.junit.Assert.assertEquals("Σαντορίνη", first("σαντορινη"))
        org.junit.Assert.assertEquals("Μύκονος", first("mykonos")); println(m.find("καραβολα", lyc.spot).take(3).map { it.place.el + "/" + it.place.subEl })
        for (q in listOf("μετσοβο", "υδρα", "αραχοβα", "taygetus")) println("$q -> ${first(q)}")
    }
}
