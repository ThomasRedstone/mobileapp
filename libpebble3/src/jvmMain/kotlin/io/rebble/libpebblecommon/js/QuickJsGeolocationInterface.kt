package io.rebble.libpebblecommon.js

import kotlinx.coroutines.CoroutineScope

internal class QuickJsGeolocationInterface(
    scope: CoroutineScope,
    jsRunner: JsRunner,
) : GeolocationInterface(scope, jsRunner), QuickJsInterface {
    override val name = "_PebbleGeo"
    override val methods = mapOf<String, NativeMethod>(
        "getCurrentPosition" to { args ->
            getCurrentPosition(
                id = args.int(0).toDouble(),
                maximumAgeMs = args.numberOrNull(1)?.toDouble() ?: -1.0,
                timeoutMs = args.numberOrNull(2)?.toDouble() ?: -1.0,
                highAccuracy = args.numberOrNull(3)?.toDouble() ?: 0.0,
            )
        },
        "watchPosition" to { args ->
            watchPosition(
                id = args.int(0).toDouble(),
                interval = args.numberOrNull(1)?.toDouble() ?: 500.0,
                highAccuracy = args.numberOrNull(2)?.toDouble() ?: 0.0,
            )
        },
        "clearWatch" to { args ->
            args.numberOrNull(0)?.let { clearWatch(it.toInt()) }
            null
        },
        "getRequestCallbackID" to { getRequestCallbackID() },
        "getWatchCallbackID" to { getWatchCallbackID() },
    )
}
