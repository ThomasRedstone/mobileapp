package io.rebble.libpebblecommon.js

import io.rebble.libpebblecommon.NotificationConfigFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow

internal class QuickJsPrivatePKJSInterface(
    jsRunner: JsRunner,
    device: CompanionAppDevice,
    scope: CoroutineScope,
    outgoingAppMessages: MutableSharedFlow<AppMessageRequest>,
    logMessages: Channel<String>,
    jsTokenUtil: JsTokenUtil,
    remoteTimelineEmulator: RemoteTimelineEmulator,
    httpInterceptorManager: HttpInterceptorManager,
    notificationConfigFlow: NotificationConfigFlow,
) : PrivatePKJSInterface(
    jsRunner, device, scope, outgoingAppMessages, logMessages, jsTokenUtil, remoteTimelineEmulator,
    httpInterceptorManager, notificationConfigFlow,
), QuickJsInterface {
    override val name = "_Pebble"
    override val methods = mapOf<String, NativeMethod>(
        "sendAppMessageString" to { args -> sendAppMessageString(args.string(0)) },
        "privateLog" to { args ->
            privateLog(args.string(0))
            null
        },
        "onConsoleLog" to { args ->
            onConsoleLog(args.string(0), args.string(1), args.stringOrNull(2)?.let(::callerLocation))
            null
        },
        "onError" to { args ->
            onError(
                args.stringOrNull(0),
                args.stringOrNull(1),
                args.numberOrNull(2)?.toDouble(),
                args.numberOrNull(3)?.toDouble(),
            )
            null
        },
        "onUnhandledRejection" to { args ->
            onUnhandledRejection(args.string(0))
            null
        },
        "logInterceptedSend" to {
            logInterceptedSend()
            null
        },
        "getVersionCode" to { getVersionCode() },
        "getTimelineTokenAsync" to { getTimelineTokenAsync() },
        "privateFnConfirmReadySignal" to { args ->
            privateFnConfirmReadySignal(args.boolean(0, default = false))
            null
        },
        "getActivePebbleWatchInfo" to { getActivePebbleWatchInfo() },
        "insertTimelinePin" to { args ->
            insertTimelinePin(args.string(0))
            null
        },
        "deleteTimelinePin" to { args ->
            deleteTimelinePin(args.string(0))
            null
        },
    )

    private fun callerLocation(stack: String): String? = stack.lineSequence()
        .firstOrNull { it.isNotBlank() && "(startup.js:" !in it }
        ?.substringAfterLast('(')
        ?.substringBeforeLast(')')
}
