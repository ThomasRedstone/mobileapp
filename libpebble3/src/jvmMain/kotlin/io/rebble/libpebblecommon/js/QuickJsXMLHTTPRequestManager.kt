package io.rebble.libpebblecommon.js

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.request.basicAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.util.encodeBase64
import io.ktor.util.flattenEntries
import io.rebble.libpebblecommon.metadata.pbw.appinfo.PbwAppInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.nio.charset.MalformedInputException
import kotlin.uuid.Uuid

private const val OPENED = 1
private const val DONE = 4

private val METHODS_WITHOUT_BODY = setOf(HttpMethod.Get, HttpMethod.Head)

internal class QuickJsXMLHTTPRequestManager(
    private val scope: CoroutineScope,
    private val engine: QuickJsEngine,
    private val client: HttpClient,
    private val httpInterceptorManager: HttpInterceptorManager,
    private val appInfo: PbwAppInfo,
) : QuickJsInterface {
    private val logger = Logger.withTag("QuickJsXMLHTTPRequestManager")
    private val instances = mutableMapOf<Int, XHRInstance>()
    private var lastId = 0

    override val name = "_XMLHTTPRequestManager"
    override val methods = mapOf<String, NativeMethod>(
        "getXHRInstanceID" to {
            val id = ++lastId
            instances[id] = XHRInstance(id)
            id
        },
        "open" to { args ->
            instance(args).open(
                method = args.string(1),
                url = args.string(2),
                async = args.boolean(3, default = true),
                user = args.stringOrNull(4)?.ifEmpty { null },
                password = args.stringOrNull(5)?.ifEmpty { null },
            )
        },
        "setRequestHeader" to { args ->
            instance(args).headers[args.string(1)] = args.stringOrNull(2).orEmpty()
            null
        },
        "send" to { args ->
            instance(args).send(responseType = args.stringOrNull(1).orEmpty(), data = args.getOrNull(2).toBody())
        },
        "abort" to { args -> instance(args).abort() },
    )

    private fun instance(args: List<Any?>): XHRInstance = instances.getValue(args.int(0))

    @OptIn(ExperimentalUnsignedTypes::class)
    private fun Any?.toBody(): Any? = when (this) {
        null, is ByteArray -> this
        is UByteArray -> asByteArray()
        else -> toString()
    }

    private inner class XHRInstance(id: Int) {
        private val jsInstance = "XMLHttpRequest._instances.get($id)"
        private var method = HttpMethod.Get
        private var url = ""
        private var async = true
        private var user: String? = null
        private var password: String? = null
        private var requestJob: Job? = null
        val headers = mutableMapOf<String, String>()

        private fun readyStateScript(state: Int) = "$jsInstance.readyState = $state; ${eventScript("readystatechange")}"

        private fun eventScript(type: String) = "$jsInstance._dispatchEvent('$type', { type: '$type', target: $jsInstance });"

        private fun responseScripts(headers: Map<String, String>, status: Int, statusText: String, body: String?) =
            listOf(
                "$jsInstance._onResponseComplete(${Json.encodeToString(headers)}, $status, " +
                    "${Json.encodeToString(statusText)}, ${Json.encodeToString(body)})",
                readyStateScript(DONE),
                eventScript("load"),
                eventScript("loadend"),
            )

        fun open(method: String, url: String, async: Boolean, user: String?, password: String?) {
            requestJob?.cancel()
            requestJob = null
            this.method = HttpMethod.parse(method.uppercase())
            this.url = url
            this.async = async
            this.user = user
            this.password = password
            headers.clear()
            engine.queueScript(readyStateScript(OPENED))
        }

        fun send(responseType: String, data: Any?) {
            val body = data.takeUnless { method in METHODS_WITHOUT_BODY }
            if (!async) {
                runBlocking { request(responseType, body) }.forEach(engine::queueScript)
                return
            }
            requestJob = scope.launch {
                engine.eval(eventScript("loadstart"))
                val scripts = request(responseType, body)
                requestJob = null
                scripts.forEach { engine.eval(it) }
            }
        }

        private suspend fun request(responseType: String, body: Any?): List<String> = try {
            withContext(Dispatchers.IO) {
                if (httpInterceptorManager.shouldIntercept(url)) {
                    val response = httpInterceptorManager.onIntercepted(
                        url, method.value, (body as? ByteArray)?.decodeToString() ?: body?.toString(), Uuid.parse(appInfo.uuid),
                    )
                    val statusText = if (response.status == 200) "OK" else "Error"
                    responseScripts(emptyMap(), response.status, statusText, response.result)
                } else {
                    val response = sendRequest(body)
                    responseScripts(
                        headers = response.headers.flattenEntries()
                            .groupBy({ it.first.lowercase() }, { it.second })
                            .mapValues { it.value.joinToString(", ") },
                        status = response.status.value,
                        statusText = response.status.description,
                        body = response.bodyFor(responseType),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Request failed" }
            listOf(readyStateScript(DONE), eventScript("error"), eventScript("loadend"))
        }

        private suspend fun sendRequest(body: Any?): HttpResponse = client.request {
            method = this@XHRInstance.method
            url(this@XHRInstance.url)
            val user = user
            val password = password
            if (user != null && password != null) {
                basicAuth(user, password)
            }
            if (body != null) {
                setBody(body)
            }
            this@XHRInstance.headers.forEach { (name, value) -> header(name, value) }
        }

        private suspend fun HttpResponse.bodyFor(responseType: String): String? = when (responseType) {
            "arraybuffer" -> bodyAsBytes().encodeBase64()
            "", "text", "json" -> try {
                bodyAsText()
            } catch (e: MalformedInputException) {
                logger.w(e) { "Response has charset errors, decoding as UTF-8 with replacements" }
                bodyAsBytes().decodeToString()
            }
            else -> {
                logger.e { "Invalid response type: $responseType" }
                null
            }
        }

        fun abort() {
            val job = requestJob ?: return
            requestJob = null
            job.cancel()
            engine.queueScript(readyStateScript(DONE))
            engine.queueScript(eventScript("abort"))
            engine.queueScript(eventScript("loadend"))
        }
    }
}
