package io.rebble.libpebblecommon.js

import co.touchlab.kermit.Logger
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.evaluate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors

private const val THREAD_STACK_BYTES = 8L * 1024 * 1024

internal class QuickJsEngine(name: String) {
    private val logger = Logger.withTag("QuickJsEngine-$name")
    private val executor = Executors.newSingleThreadExecutor { task ->
        // QuickJS allows scripts 1 MiB of native stack, as much as a default JVM thread has in total
        Thread(null, task, "JSRunner-$name", THREAD_STACK_BYTES).apply { isDaemon = true }
    }
    val dispatcher = executor.asCoroutineDispatcher()
    private val quickJs = QuickJs.create(dispatcher)
    private val interfaces = mutableMapOf<String, QuickJsInterface>()
    private val queuedScripts = ArrayDeque<String>()

    suspend fun initialize() {
        withContext(dispatcher) {
            quickJs.function("__nativeDispatch") { args ->
                val nativeInterface = interfaces.getValue(args[0].toString())
                val method = nativeInterface.methods.getValue(args[1].toString())
                method(args[2] as List<*>)
            }
            quickJs.function("__nativeTakeQueuedScript") { queuedScripts.removeFirstOrNull() }
        }
        evalResource("bootstrap.js")
    }

    suspend fun register(nativeInterface: QuickJsInterface) {
        withContext(dispatcher) { interfaces[nativeInterface.name] = nativeInterface }
        val methods = Json.encodeToString(nativeInterface.methods.keys)
        eval("__registerNativeInterface('${nativeInterface.name}', $methods)")
    }

    /**
     * Runs [script] as soon as the native method being called by JS returns, before control goes
     * back to the calling script. QuickJS can't evaluate from inside a native method.
     */
    fun queueScript(script: String) {
        queuedScripts.addLast(script)
    }

    suspend fun evalResource(name: String) {
        val script = requireNotNull(QuickJsEngine::class.java.getResource("/pkjs/$name")) {
            "Missing script $name"
        }.readText()
        eval(script, name)
    }

    suspend fun eval(script: String, filename: String = "native") {
        try {
            // evaluate() awaits a promise left as the script's value, which might never settle
            evaluate("$script\n;undefined;", filename)
        } catch (e: QuickJsException) {
            logger.e { "JS Error: ${e.message} ${e.stack.orEmpty()}" }
        }
    }

    suspend fun evalToJson(script: String): String = try {
        evaluate("JSON.stringify((0, eval)(${Json.encodeToString(script)}))", "native")?.toString() ?: "null"
    } catch (e: QuickJsException) {
        logger.e { "JS Error: ${e.message} ${e.stack.orEmpty()}" }
        "null"
    }

    private suspend fun evaluate(script: String, filename: String): Any? = withContext(dispatcher) {
        // Cancelling evaluate() interrupts the script, as when a timer callback clears its own timer
        withContext(NonCancellable) {
            quickJs.evaluate<Any?>(script, filename)
        }
    }

    suspend fun collectGarbage() = withContext(dispatcher) { quickJs.gc() }

    suspend fun close() {
        withContext(Dispatchers.IO) { quickJs.close() }
        interfaces.values.forEach { it.close() }
        dispatcher.close()
    }
}
