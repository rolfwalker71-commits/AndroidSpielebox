package ch.rolfwalker.spielebox

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.SpieleboxTheme

class MainActivity : ComponentActivity() {
    /** Zuletzt erhaltene Verknüpfung `spielebox://…` (Widget), wird von der Startseite abgearbeitet. */
    private val deepLink = mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        enableEdgeToEdge()
        val store = (application as SpieleboxApp).store
        if (savedInstanceState == null) take(intent)
        WidgetSync.schedule(this, store)
        setContent {
            SpieleboxTheme {
                CompositionLocalProvider(LocalStore provides store) {
                    HomeScreen(deepLink = deepLink.value, onDeepLinkHandled = { deepLink.value = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        val url = intent?.data?.toString() ?: return
        if (intent.action == Intent.ACTION_VIEW) deepLink.value = DeepLink(url)
    }
}

/** Eine Verknüpfung; jede Instanz ist eigen, damit dieselbe Adresse zweimal hintereinander wirkt. */
class DeepLink(val url: String)
