package io.rebble.libpebblecommon.js

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.util.decodeBase64Bytes
import io.ktor.util.encodeBase64
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal class QuickJsWebSocketManager(
    private val scope: CoroutineScope,
    private val engine: QuickJsEngine,
    private val client: HttpClient,
) : QuickJsInterface {
    private val logger = Logger.withTag("QuickJsWebSocketManager")
    private val instances = mutableMapOf<Int, WebSocketInstance>()
    private var lastId = 0

    override val name = "_WebSocketManager"
    override val methods = mapOf<String, NativeMethod>(
        "createInstance" to { args ->
            val id = ++lastId
            instances[id] = WebSocketInstance(id, args.string(0), args.stringOrNull(1).orEmpty())
            id
        },
        "send" to { args ->
            val data = args.string(1)
            val frame = if (args.boolean(2, default = false)) {
                Frame.Binary(true, data.decodeBase64Bytes())
            } else {
                Frame.Text(data)
            }
            instances[args.int(0)]?.withSession { send(frame) }
        },
        "close" to { args ->
            val code = args.numberOrNull(1)?.toShort() ?: CloseReason.Codes.NORMAL.code
            instances[args.int(0)]?.close(CloseReason(code, args.stringOrNull(2).orEmpty()))
        },
    )

    private inner class WebSocketInstance(
        private val id: Int,
        private val url: String,
        private val protocols: String,
    ) {
        private val jsInstance = "WebSocket._instances.get($id)"
        private var session: DefaultClientWebSocketSession? = null
        private var lastSend: Job? = null
        private val connection: Job = scope.launch {
            try {
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "WebSocket $id failed" }
                engine.eval("$jsInstance._onError()")
                closed(code = 1006, reason = "", wasClean = false)
            }
        }

        private suspend fun run() {
            val session = withContext(Dispatchers.IO) {
                client.webSocketSession(url) {
                    if (protocols.isNotEmpty()) {
                        header(HttpHeaders.SecWebSocketProtocol, protocols)
                    }
                }
            }
            this.session = session
            val protocol = session.call.response.headers[HttpHeaders.SecWebSocketProtocol].orEmpty()
            engine.eval("$jsInstance._onOpen(${Json.encodeToString(protocol)})")
            for (frame in session.incoming) {
                when (frame) {
                    is Frame.Text -> engine.eval("$jsInstance._onMessage(${Json.encodeToString(frame.readText())}, false)")
                    is Frame.Binary -> engine.eval("$jsInstance._onMessage('${frame.readBytes().encodeBase64()}', true)")
                    else -> {}
                }
            }
            val reason = session.closeReason.await()
            closed(
                code = reason?.code ?: CloseReason.Codes.NORMAL.code,
                reason = reason?.message.orEmpty(),
                wasClean = true,
            )
        }

        private suspend fun closed(code: Short, reason: String, wasClean: Boolean) {
            instances.remove(id)
            engine.eval("$jsInstance._onClose($code, ${Json.encodeToString(reason)}, $wasClean)")
        }

        fun withSession(block: suspend DefaultClientWebSocketSession.() -> Unit) {
            val previous = lastSend
            lastSend = scope.launch {
                previous?.join()
                try {
                    session?.block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "WebSocket $id send failed" }
                    engine.eval("$jsInstance._onError()")
                }
            }
        }

        fun close(reason: CloseReason) {
            if (session == null) {
                connection.cancel()
                scope.launch {
                    engine.eval("$jsInstance._onError()")
                    closed(code = 1006, reason = "", wasClean = false)
                }
            } else {
                withSession { close(reason) }
            }
        }
    }
}
