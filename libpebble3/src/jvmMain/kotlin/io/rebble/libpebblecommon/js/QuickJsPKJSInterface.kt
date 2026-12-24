package io.rebble.libpebblecommon.js

import co.touchlab.kermit.Logger
import io.rebble.libpebblecommon.connection.LibPebble

internal class QuickJsPKJSInterface(
    jsRunner: JsRunner,
    device: CompanionAppDevice,
    libPebble: LibPebble,
    jsTokenUtil: JsTokenUtil,
) : PKJSInterface(jsRunner, device, libPebble, jsTokenUtil), QuickJsInterface {
    override val name = "Pebble"
    override val methods = mapOf<String, NativeMethod>(
        "showSimpleNotificationOnPebble" to { args ->
            showSimpleNotificationOnPebble(args.string(0), args.string(1))
            null
        },
        "getAccountToken" to { getAccountToken() },
        "getWatchToken" to { getWatchToken() },
        "showToast" to { args ->
            showToast(args.string(0))
            null
        },
        "openURL" to { args -> openURL(args.string(0)) },
    )

    override fun showToast(toast: String) {
        Logger.withTag("QuickJsPKJSInterface").w { "showToast() not implemented" }
    }
}
