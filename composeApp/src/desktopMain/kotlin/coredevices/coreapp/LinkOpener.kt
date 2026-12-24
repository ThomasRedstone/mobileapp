package coredevices.coreapp

import co.touchlab.kermit.Logger
import com.eygraber.uri.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PEBBLE_JS_SCHEME = "pebblejs"
private val SESSION_TIMEOUT = 60.seconds
private val SESSION_POLL_INTERVAL = 250.milliseconds

/**
 * Opens links passed to the app by the system. A link for a watchapp's phone script can start the
 * app or wake it up, so it's held until the watch has reconnected and the script is running.
 */
class LinkOpener(
    private val scope: CoroutineScope,
    private val isPhoneScriptReady: () -> Boolean,
    private val handle: (Uri) -> Boolean,
) {
    private val logger = Logger.withTag("LinkOpener")
    private var waitingForScript: Job? = null

    @Synchronized
    fun open(link: String) {
        val uri = Uri.parse(link)
        if (uri.scheme != PEBBLE_JS_SCHEME) {
            scope.launch { deliver(uri) }
            return
        }
        waitingForScript?.cancel()
        waitingForScript = scope.launch {
            withTimeoutOrNull(SESSION_TIMEOUT) {
                while (!isPhoneScriptReady()) delay(SESSION_POLL_INTERVAL)
            } ?: logger.w { "No watchapp with a phone script is running" }
            deliver(uri)
        }
    }

    private fun deliver(uri: Uri) {
        if (!handle(uri)) logger.w { "Couldn't open a ${uri.scheme} link" }
    }
}
