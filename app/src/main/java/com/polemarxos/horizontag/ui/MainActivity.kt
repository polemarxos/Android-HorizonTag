package com.polemarxos.horizontag.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.polemarxos.horizontag.R

val Night = Color(0xFF0E1B26)
val Panel = Color(0xFF182A38)
val Amber = Color(0xFFFFC94D)
val Muted = Color(0xFFA9BAC6)
val Colors = darkColorScheme(primary = Amber, onPrimary = Color(0xFF2A1E00), background = Night, surface = Night, onSurface = Color(0xFFEFF4F7), onBackground = Color(0xFFEFF4F7),
    surfaceVariant = Panel, onSurfaceVariant = Muted, surfaceContainer = Color(0xFF132331), secondaryContainer = Color(0xFF27475A), onSecondaryContainer = Color.White,
    surfaceContainerHigh = Panel, surfaceContainerHighest = Color(0xFF203646), outline = Color(0xFF50687A), outlineVariant = Color(0xFF2B4152))

class MainActivity : ComponentActivity() {
    private val m: Model by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        org.osmdroid.config.Configuration.getInstance().userAgentValue = packageName
        setContent { MaterialTheme(colorScheme = Colors) { App(m) } }
    }
    override fun onResume() { super.onResume(); m.checkUpdate(false); m.locate(); m.compass.start() }
    override fun onPause() { super.onPause(); m.stopLocating(); m.compass.stop() }
}

@Composable
fun App(m: Model) {
    val act = androidx.activity.compose.LocalActivity.current
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val ready = m.welcomed
    // Only the view turns sideways: wide mountains fit better there
    LaunchedEffect(m.tab, ready) {
        act?.requestedOrientation = if (m.tab == Tab.View && ready) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    BackHandler(m.tab != Tab.View) { if (m.tab == Tab.Settings && m.packsOpen) m.packsOpen = false else m.tab = Tab.View }
    BackHandler(m.tab == Tab.View && (m.picked != null || m.from != null)) { if (m.picked != null) m.picked = null else m.lookFrom(null) }
    if (!ready) { Welcome(m); return }
    Messages(m)
    Column(Modifier.fillMaxSize().background(Night)) {
        Box(Modifier.weight(1f)) {
            when (m.tab) {
                Tab.View -> ViewScreen(m, wide)
                Tab.List -> ListScreen(m)
                Tab.Map -> MapScreen(m)
                Tab.Settings -> SettingsScreen(m)
            }
        }
        if (!wide || m.tab != Tab.View) NavigationBar(containerColor = Color(0xFF132331)) {
            for ((t, icon, text) in listOf(Triple(Tab.View, Icons.Default.Landscape, R.string.tab_view), Triple(Tab.List, Icons.AutoMirrored.Filled.List, R.string.tab_list),
                Triple(Tab.Map, Icons.Default.Map, R.string.tab_map), Triple(Tab.Settings, Icons.Default.Settings, R.string.tab_settings)))
                NavigationBarItem(m.tab == t, { m.tab = t }, { Icon(icon, null) }, label = { Text(stringResource(text), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, fontSize = with(LocalDensity.current) { (12.dp * minOf(fontScale, 1.05f)).toSp() }) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFF2A1E00), indicatorColor = Amber, selectedTextColor = Amber, unselectedIconColor = Muted, unselectedTextColor = Muted))
        }
    }
}

/** The window for a new version, and short messages. */
@Composable
private fun Messages(m: Model) {
    val ctx = LocalContext.current; val msg = m.message
    LaunchedEffect(msg) { if (msg != null) { android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show(); m.message = null } }
    val u = m.update ?: return; val p = m.updating
    androidx.compose.material3.AlertDialog({ if (p == null) m.update = null }, containerColor = Panel,
        title = { Text(stringResource(R.string.update_title, u.version)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(u.notes)
                if (p != null) androidx.compose.material3.LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(top = 14.dp))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ m.installUpdate() }, enabled = p == null) { Text(stringResource(R.string.update_now)) } },
        dismissButton = { androidx.compose.material3.TextButton({ m.update = null }, enabled = p == null) { Text(stringResource(R.string.later)) } })
}
