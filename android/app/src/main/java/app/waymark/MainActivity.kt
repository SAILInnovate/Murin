package app.waymark

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.waymark.ui.SplashOverlay
import androidx.lifecycle.lifecycleScope
import app.waymark.ui.LibraryScreen
import app.waymark.ui.LibraryViewModel
import app.waymark.ui.MainViewModel
import app.waymark.ui.MapScreen
import app.waymark.ui.PlanViewModel
import app.waymark.ui.SettingsScreen
import app.waymark.ui.MurinTheme
import kotlinx.coroutines.launch

enum class Screen { MAP, SETTINGS, LIBRARY }

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val plan: PlanViewModel by viewModels()
    private val lib: LibraryViewModel by viewModels()
    private var screen by mutableStateOf(Screen.MAP)

    override fun onCreate(savedInstanceState: Bundle?) {
        // the system splash (brand green + logo) shows while the process starts; the animated intro takes over from it
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) { lib.recoverAbandoned(); handle(intent) }
        // play the intro on a cold start only (not after a rotation), and not if the user has animations turned off
        val animationsOn = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        val playIntro = savedInstanceState == null && animationsOn
        setContent {
            MurinTheme {
                var introDone by rememberSaveable { mutableStateOf(!playIntro) }
                Box {
                    BackHandler(enabled = screen != Screen.MAP) { screen = Screen.MAP }
                    when (screen) {
                        Screen.MAP -> MapScreen(vm, plan, lib, onOpenSettings = { screen = Screen.SETTINGS }, onOpenLibrary = { screen = Screen.LIBRARY })
                        Screen.SETTINGS -> SettingsScreen(vm, onBack = { vm.refreshPacks(); screen = Screen.MAP })
                        Screen.LIBRARY -> LibraryScreen(
                            lib, imperial = vm.prefs.imperial, onBack = { screen = Screen.MAP },
                            onShowOnMap = { screen = Screen.MAP },
                            gridRef = { vm.gridRef(it) },
                            onShowPin = { pin -> lib.selectPin(pin.id); lib.requestFly(app.waymark.geo.LatLon(pin.lat, pin.lon)); screen = Screen.MAP },
                            onEditRoute = { r -> plan.load(r.id, r.name); lib.clearViewing(); screen = Screen.MAP },
                            onFollowRoute = { r ->
                                lifecycleScope.launch {
                                    val line = lib.routeLineFor(r)
                                    if (line.size >= 2) { plan.pendingFollow.value = Triple(r.name, line, r.ascentM); screen = Screen.MAP }
                                }
                            },
                        )
                    }
                    if (!introDone) SplashOverlay { introDone = true }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A GPX file opened from another app (Files, email, a messaging app) is imported as a route. */
    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_VIEW && i.data != null) {
            lib.importGpx(i.data!!) { screen = Screen.LIBRARY }
        }
    }
}
