package io.rebble.libpebblecommon.js

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.rebble.libpebblecommon.connection.ConnectedPebbleDevice
import io.rebble.libpebblecommon.connection.FakeAppMessages
import io.rebble.libpebblecommon.connection.FakeLibPebble
import io.rebble.libpebblecommon.connection.fakeWatch
import io.rebble.libpebblecommon.database.entity.LockerEntry
import io.rebble.libpebblecommon.metadata.pbw.appinfo.PbwAppInfo
import io.rebble.libpebblecommon.metadata.pbw.appinfo.Resources
import io.rebble.libpebblecommon.services.appmessage.AppMessageResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class QuickJsRunnerTest {
    private val uuid = Uuid.random()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val urlOpenRequests = Channel<String>(Channel.UNLIMITED)
    private val logMessages = Channel<String>(Channel.UNLIMITED)
    private val script = File(createTempDirectory("pkjs-").toFile(), "$uuid.js")
    private var server: EmbeddedServer<*, *>? = null

    @AfterTest
    fun tearDown() {
        scope.cancel()
        server?.stop(0, 0)
        script.parentFile.deleteRecursively()
    }

    private suspend fun startRunner(js: String, interceptors: List<HttpInterceptor> = emptyList()): JsRunner {
        script.writeText(js)
        val watch = fakeWatch(connected = true) as ConnectedPebbleDevice
        val runner = createQuickJsRunner(
            libPebble = FakeLibPebble(),
            scope = scope,
            appInfo = PbwAppInfo(
                uuid = uuid.toString(),
                shortName = "Test App",
                longName = "Test App",
                versionLabel = "1.0",
                resources = Resources(emptyList()),
            ),
            lockerEntry = LockerEntry(
                id = uuid,
                version = "1.0",
                title = "Test App",
                type = "watchapp",
                developerName = "Test Developer",
                configurable = false,
                pbwVersionCode = "1",
                platforms = emptyList(),
            ),
            jsPath = Path(script.path),
            device = CompanionAppDevice(watch.identifier, watch.watchInfo, FakeAppMessages()),
            urlOpenRequests = urlOpenRequests,
            logMessages = logMessages,
            interceptors = interceptors,
        )
        runner.start()
        withTimeout(5.seconds) { runner.readyState.first { it } }
        return runner
    }

    private suspend fun JsRunner.awaitResult(js: String, expected: String) {
        var result: Any? = null
        try {
            withTimeout(5.seconds) {
                while (result != expected) {
                    result = evalWithResult(js)
                    delay(5)
                }
            }
        } catch (_: TimeoutCancellationException) {
            assertEquals(expected, result)
        }
    }

    private suspend fun startServer(): Int {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            install(WebSockets)
            routing {
                get("/text") {
                    call.response.header("X-Reply", call.request.headers["X-Request"].orEmpty())
                    call.respondText("grüße")
                }
                get("/bytes") { call.respondBytes(byteArrayOf(0, 1, -1)) }
                get("/missing") { call.respondText("no", status = HttpStatusCode.NotFound) }
                get("/latin1") { call.respondBytes(byteArrayOf(0x61, 0xE9.toByte()), ContentType.Text.Plain) }
                get("/authorization") { call.respondText(call.request.headers["Authorization"].orEmpty()) }
                get("/slow") { awaitCancellation() }
                post("/echo") {
                    val type = call.request.headers["Content-Type"]
                    call.respondText("""{"type":"$type","method":"${call.request.httpMethod.value}","body":${call.receiveText()}}""")
                }
                webSocket("/socket") {
                    for (frame in incoming) {
                        when (frame) {
                            is Frame.Text -> when (val text = frame.readText()) {
                                "bye" -> close(CloseReason(4001, "done"))
                                else -> send(Frame.Text("echo $text"))
                            }
                            is Frame.Binary -> send(Frame.Binary(true, frame.data.reversedArray()))
                            else -> {}
                        }
                    }
                }
            }
        }.start()
        this.server = server
        return server.engine.resolvedConnectors().first().port
    }

    @Test
    fun requestReturnsBodyStatusAndHeaders() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var states = [], events = [];
            var request = new XMLHttpRequest();
            request.onreadystatechange = function () { states.push(request.readyState); };
            ['loadstart', 'load', 'loadend', 'error'].forEach(function (type) {
                request['on' + type] = function (event) { events.push(event.type); };
            });
            request.open('GET', 'http://127.0.0.1:$port/text');
            request.setRequestHeader('X-Request', 'hello');
            request.send();
        """)
        runner.awaitResult("events", """["loadstart","load","loadend"]""")
        assertEquals("[1,4]", runner.evalWithResult("states"))
        assertEquals("\"grüße\"", runner.evalWithResult("request.responseText"))
        assertEquals("200", runner.evalWithResult("request.status"))
        assertEquals("\"hello\"", runner.evalWithResult("request.getResponseHeader('X-Reply')"))
    }

    @Test
    fun requestPostsJson() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var reply;
            var request = new XMLHttpRequest();
            request.open('POST', 'http://127.0.0.1:$port/echo');
            request.setRequestHeader('Content-Type', 'application/json');
            request.onload = function () { reply = JSON.parse(this.responseText); };
            request.send(JSON.stringify({ text: "it's \"ü\"\n" }));
        """)
        runner.awaitResult("reply && [reply.type, reply.method, reply.body.text]", """["application/json","POST","it's \"ü\"\n"]""")
    }

    @Test
    fun requestReadsBinaryAndInvalidText() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var bytes, text;
            var binary = new XMLHttpRequest();
            binary.open('GET', 'http://127.0.0.1:$port/bytes');
            binary.responseType = 'arraybuffer';
            binary.onload = function () { bytes = Array.from(new Uint8Array(binary.response)); };
            binary.send();
            var latin = new XMLHttpRequest();
            latin.open('GET', 'http://127.0.0.1:$port/latin1');
            latin.onload = function () { text = latin.responseText; };
            latin.send();
        """)
        runner.awaitResult("bytes", "[0,1,255]")
        runner.awaitResult("text", "\"a\uFFFD\"")
    }

    @Test
    fun requestWorksSynchronously() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var request = new XMLHttpRequest();
            request.open('GET', 'http://127.0.0.1:$port/missing', false);
            request.send();
            var result = [request.readyState, request.status, request.responseText];
        """)
        assertEquals("""[4,404,"no"]""", runner.evalWithResult("result"))
    }

    @Test
    fun requestSendsCredentials() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var request = new XMLHttpRequest();
            request.open('GET', 'http://127.0.0.1:$port/authorization', false, 'user', 'pass');
            request.send();
        """)
        assertEquals("\"Basic dXNlcjpwYXNz\"", runner.evalWithResult("request.responseText"))
    }

    @Test
    fun failedAndAbortedRequestsReportOnce() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var events = [];
            function track(request, name) {
                ['load', 'error', 'abort'].forEach(function (type) {
                    request['on' + type] = function () { events.push(name + ' ' + type + ' ' + request.status); };
                });
                return request;
            }
            var refused = track(new XMLHttpRequest(), 'refused');
            refused.open('GET', 'http://127.0.0.1:1/');
            refused.send();
            var slow = track(new XMLHttpRequest(), 'slow');
            slow.open('GET', 'http://127.0.0.1:$port/slow');
            slow.send();
        """)
        runner.awaitResult("events", """["refused error 0"]""")
        runner.eval("slow.abort(); slow.abort();")
        delay(100)
        assertEquals("""["refused error 0","slow abort 0"]""", runner.evalWithResult("events"))
    }

    @Test
    fun requestCanBeIntercepted() = runBlocking {
        val interceptor = object : HttpInterceptor {
            override fun shouldIntercept(url: String) = url.startsWith("https://intercepted.example/")
            override suspend fun onIntercepted(url: String, method: String, body: String?, appUuid: Uuid) =
                InterceptResponse("$method $body ${appUuid == uuid}", 200)
        }
        val runner = startRunner("""
            var text;
            var request = new XMLHttpRequest();
            request.open('PUT', 'https://intercepted.example/pin');
            request.onload = function () { text = request.responseText; };
            request.send('pin');
        """, listOf(interceptor))
        runner.awaitResult("text", "\"PUT pin true\"")
    }

    @Test
    fun timersRunAndCanBeCleared() = runBlocking {
        val runner = startRunner("""
            var calls = [], ticks = 0;
            setTimeout(function () { calls.push('late'); }, 60);
            setTimeout(function (word) { calls.push(word); }, 10, 'early');
            clearTimeout(setTimeout(function () { calls.push('cleared'); }, 20));
            var interval = setInterval(function () { if (++ticks === 3) clearInterval(interval); }, 5);
        """)
        runner.awaitResult("calls", """["early","late"]""")
        delay(50)
        assertEquals("3", runner.evalWithResult("ticks"))
    }

    @Test
    fun appMessagesAreSentAndAcknowledged() = runBlocking {
        val runner = startRunner("""
            var results = [], received;
            Pebble.addEventListener('appmessage', function (event) { received = event.payload; });
        """)
        val sent = Channel<String>(Channel.UNLIMITED)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runner.outgoingAppMessages.collect { request ->
                sent.send(request.data)
                val id: UByte = 7u
                request.state.subscriptionCount.first { it == 2 }
                request.state.value = AppMessageRequest.State.TransactionId(id)
                request.state.subscriptionCount.first { it == 1 }
                val refused = "refuse" in request.data
                request.state.value = AppMessageRequest.State.Sent(
                    if (refused) AppMessageResult.NACK(id) else AppMessageResult.ACK(id)
                )
            }
        }
        runner.eval("""
            Pebble.sendAppMessage({ KEY: 'value' }, function () { results.push('ack'); }, function () { results.push('nack'); });
        """)
        runner.awaitResult("results", """["ack"]""")
        assertEquals("""{"KEY":"value"}""", sent.receive())
        runner.eval("""
            Pebble.sendAppMessage({ KEY: 'refuse' }, function () { results.push('ack'); }, function () { results.push('nack'); });
        """)
        runner.awaitResult("results", """["ack","nack"]""")

        runner.signalNewAppMessageData("""{"KEY":"it's \"quoted\""}""")
        assertEquals("""{"KEY":"it's \"quoted\""}""", runner.evalWithResult("received"))
    }

    @Test
    fun configurationOpensUrlAndReturnsResponse() = runBlocking {
        val runner = startRunner("""
            var response;
            Pebble.addEventListener('showConfiguration', function () { Pebble.openURL('https://example.com/settings'); });
            Pebble.addEventListener('webviewclosed', function (event) { response = event.response; });
        """)
        runner.signalShowConfiguration()
        assertEquals("https://example.com/settings", withTimeout(5.seconds) { urlOpenRequests.receive() })
        runner.signalWebviewClosed("%7B%22a%22%3A%22'%22%7D")
        assertEquals("\"%7B%22a%22%3A%22'%22%7D\"", runner.evalWithResult("response"))
    }

    @Test
    fun webSocketExchangesMessagesAndCloses() = runBlocking {
        val port = startServer()
        val runner = startRunner("""
            var events = [];
            var socket = new WebSocket('ws://127.0.0.1:$port/socket');
            socket.binaryType = 'arraybuffer';
            socket.onopen = function () {
                socket.send('one');
                socket.send('two');
                socket.send(new Uint8Array([1, 2, 3]).buffer);
                socket.send('bye');
            };
            socket.onmessage = function (event) {
                events.push(typeof event.data === 'string' ? event.data : Array.from(new Uint8Array(event.data)).join());
            };
            socket.onclose = function (event) { events.push('closed ' + event.code + ' ' + event.reason); };
        """)
        runner.awaitResult("events", """["echo one","echo two","3,2,1","closed 4001 done"]""")
    }

    @Test
    fun webSocketReportsFailure() = runBlocking {
        val runner = startRunner("""
            var events = [];
            var socket = new WebSocket('ws://127.0.0.1:1/');
            socket.onerror = function () { events.push('error'); };
            socket.onclose = function (event) { events.push('close ' + event.code); };
        """)
        runner.awaitResult("events", """["error","close 1006"]""")
    }

    @Test
    fun localStorageBehavesLikeAnObject() = runBlocking {
        val runner = startRunner("""
            localStorage.clear();
            localStorage.one = 1;
            localStorage.setItem('two', { toString: function () { return 'second'; } });
            var result = [localStorage.one, localStorage.two, localStorage.getItem('three'), localStorage.three === undefined,
                localStorage.length, 'one' in localStorage, Object.keys(localStorage).sort()];
            delete localStorage.one;
            result.push(localStorage.length);
        """)
        assertEquals("""["1","second",null,true,2,true,["one","two"],1]""", runner.evalWithResult("result"))
    }

    @Test
    fun scriptErrorsDoNotStopTheApp() = runBlocking {
        val runner = startRunner("""
            var after = 0;
            setTimeout(function () { throw new Error('timer'); }, 1);
            setTimeout(function () { after++; }, 20);
            Promise.reject(new Error('rejected'));
            throw new Error('top level');
        """)
        runner.awaitResult("after", "1")
    }

    @Test
    fun consoleLogReportsMessage() = runBlocking {
        startRunner("\nconsole.log('hello', 'there');")
        val messages = withTimeout(5.seconds) { listOf(logMessages.receive(), logMessages.receive()) }
        assertContains(messages.last(), Regex("^Test App:2(:\\d+)? hello there$"))
    }

    @Test
    fun stopInterruptsBusyScript() = runBlocking {
        val runner = startRunner("setTimeout(function () { for (;;) {} }, 1);")
        delay(100)
        withTimeout(5.seconds) { runner.stop() }
        assertFalse(runner.readyState.value)
    }
}
