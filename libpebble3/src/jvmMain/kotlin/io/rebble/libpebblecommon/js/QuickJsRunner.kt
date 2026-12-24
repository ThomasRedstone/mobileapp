package io.rebble.libpebblecommon.js

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.rebble.libpebblecommon.NotificationConfigFlow
import io.rebble.libpebblecommon.connection.AppContext
import io.rebble.libpebblecommon.connection.LibPebble
import io.rebble.libpebblecommon.database.entity.LockerEntry
import io.rebble.libpebblecommon.metadata.pbw.appinfo.PbwAppInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

private val READ_TIMEOUT = 60.seconds

internal class QuickJsRunner(
    private val appContext: AppContext,
    private val libPebble: LibPebble,
    private val jsTokenUtil: JsTokenUtil,
    device: CompanionAppDevice,
    private val scope: CoroutineScope,
    appInfo: PbwAppInfo,
    lockerEntry: LockerEntry,
    jsPath: Path,
    urlOpenRequests: Channel<String>,
    private val logMessages: Channel<String>,
    private val remoteTimelineEmulator: RemoteTimelineEmulator,
    private val httpInterceptorManager: HttpInterceptorManager,
    private val notificationConfigFlow: NotificationConfigFlow,
) : JsRunner(appInfo, lockerEntry, jsPath, device, urlOpenRequests) {
    private val logger = Logger.withTag("QuickJsRunner-${appInfo.longName}")
    private val engine = QuickJsEngine(appInfo.uuid)
    private val client = HttpClient(OkHttp) {
        install(WebSockets)
        engine {
            config { readTimeout(READ_TIMEOUT.toJavaDuration()) }
        }
    }

    override suspend fun start() {
        engine.initialize()
        val interfacesScope = scope + engine.dispatcher
        listOf(
            QuickJsPrivatePKJSInterface(
                this, device, interfacesScope, _outgoingAppMessages, logMessages, jsTokenUtil,
                remoteTimelineEmulator, httpInterceptorManager, notificationConfigFlow,
            ),
            QuickJsPKJSInterface(this, device, libPebble, jsTokenUtil),
            QuickJsXMLHTTPRequestManager(interfacesScope, engine, client, httpInterceptorManager, appInfo),
            QuickJsTimeout(interfacesScope, engine),
            QuickJsWebSocketManager(interfacesScope, engine, client),
            QuickJsLocalStorageInterface(appInfo.uuid, appContext),
            QuickJsGeolocationInterface(interfacesScope, this),
        ).forEach { engine.register(it) }
        engine.eval("__shimLocalStorage()")
        val language = Json.encodeToString(Locale.getDefault().toLanguageTag())
        engine.eval("globalThis.navigator = { userAgent: 'PKJS', geolocation: {}, language: $language }")
        listOf("XMLHTTPRequest.js", "JSTimeout.js", "WebSocket.js", "startup.js").forEach {
            engine.evalResource(it)
        }
        logger.d { "JS context set up" }
        loadAppJs(jsPath.toString())
    }

    override suspend fun stop() {
        _readyState.value = false
        withContext(NonCancellable) {
            scope.cancel()
            engine.close()
            scope.coroutineContext.job.join()
            client.close()
        }
        logger.d { "JS context torn down" }
    }

    override suspend fun loadAppJs(jsUrl: String) {
        val script = withContext(Dispatchers.IO) {
            SystemFileSystem.source(Path(jsUrl)).buffered().use { it.readString() }
        }
        engine.eval(script, jsUrl)
        signalReady()
    }

    override suspend fun signalInterceptResponse(callbackId: String, result: InterceptResponse) {
        error("Intercepted requests are answered by QuickJsXMLHTTPRequestManager")
    }

    override suspend fun signalNewAppMessageData(data: String?): Boolean {
        engine.eval("globalThis.signalNewAppMessageData(${Json.encodeToString(data)})")
        return true
    }

    override suspend fun signalTimelineToken(callId: String, token: String) {
        val result = Json.encodeToString(mapOf("userToken" to token, "callId" to callId))
        engine.eval("globalThis.signalTimelineTokenSuccess($result)")
    }

    override suspend fun signalTimelineTokenFail(callId: String) {
        val result = Json.encodeToString(mapOf("userToken" to null, "callId" to callId))
        engine.eval("globalThis.signalTimelineTokenFailure($result)")
    }

    override suspend fun signalReady() {
        engine.eval("globalThis.signalReady()")
    }

    override suspend fun signalShowConfiguration() {
        engine.eval("globalThis.signalShowConfiguration()")
    }

    override suspend fun signalWebviewClosed(data: String?) {
        engine.eval("globalThis.signalWebviewClosedEvent(${Json.encodeToString(data)})")
    }

    override suspend fun eval(js: String) {
        engine.eval(js)
    }

    override suspend fun evalWithResult(js: String): Any = engine.evalToJson(js)

    override fun debugForceGC() {
        runBlocking { engine.collectGarbage() }
    }
}
