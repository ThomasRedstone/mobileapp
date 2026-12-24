package io.rebble.libpebblecommon.js

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class QuickJsTimeout(
    private val scope: CoroutineScope,
    private val engine: QuickJsEngine,
) : QuickJsInterface {
    private val timers = mutableMapOf<Int, Job>()
    private var lastId = 0

    override val name = "_Timeout"
    override val methods = mapOf<String, NativeMethod>(
        "setTimeout" to { args ->
            start { id ->
                delay(args.delay())
                timers.remove(id)
                engine.eval("globalThis._LibPebbleTriggerTimeout($id)")
            }
        },
        "setInterval" to { args ->
            start { id ->
                while (true) {
                    delay(args.delay())
                    engine.eval("globalThis._LibPebbleTriggerInterval($id)")
                }
            }
        },
        "clearTimeout" to { args -> clear(args.int(0)) },
        "clearInterval" to { args -> clear(args.int(0)) },
    )

    private fun List<Any?>.delay(): Duration =
        (numberOrNull(0)?.toDouble() ?: 0.0).milliseconds.coerceAtLeast(1.milliseconds)

    private fun start(block: suspend (Int) -> Unit): Int {
        val id = ++lastId
        timers[id] = scope.launch { block(id) }
        return id
    }

    private fun clear(id: Int): Any? {
        timers.remove(id)?.cancel()
        return null
    }
}
