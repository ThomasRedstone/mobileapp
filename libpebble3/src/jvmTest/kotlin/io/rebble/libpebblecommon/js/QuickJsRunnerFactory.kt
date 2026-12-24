package io.rebble.libpebblecommon.js

import io.rebble.libpebblecommon.LibPebbleConfig
import io.rebble.libpebblecommon.NotificationConfigFlow
import io.rebble.libpebblecommon.WatchConfigFlow
import io.rebble.libpebblecommon.connection.AppContext
import io.rebble.libpebblecommon.connection.LibPebble
import io.rebble.libpebblecommon.connection.TokenProvider
import io.rebble.libpebblecommon.database.dao.FakeLockerEntryDao
import io.rebble.libpebblecommon.database.dao.TimelinePinRealDao
import io.rebble.libpebblecommon.database.dao.TimelineReminderRealDao
import io.rebble.libpebblecommon.database.entity.LockerEntry
import io.rebble.libpebblecommon.di.pkjsPlatformModule
import io.rebble.libpebblecommon.metadata.pbw.appinfo.PbwAppInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import org.koin.core.parameter.parameterArrayOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy

private inline fun <reified T> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("Unexpected call to ${method.name}")
    } as T

internal fun createQuickJsRunner(
    libPebble: LibPebble,
    scope: CoroutineScope,
    appInfo: PbwAppInfo,
    lockerEntry: LockerEntry,
    jsPath: Path,
    device: CompanionAppDevice,
    urlOpenRequests: Channel<String>,
    logMessages: Channel<String>,
    interceptors: List<HttpInterceptor> = emptyList(),
): JsRunner {
    val config = MutableStateFlow(LibPebbleConfig())
    val watchConfig = WatchConfigFlow(config)
    val timeline = RemoteTimelineEmulator(watchConfig, Json, unusedDao<TimelinePinRealDao>(), unusedDao<TimelineReminderRealDao>())
    val tokenProvider = object : TokenProvider {
        override suspend fun getDevToken(): String? = null
    }
    val dependencies = module {
        single { AppContext() }
        single<LibPebble> { libPebble }
        single { JsTokenUtil(tokenProvider, FakeLockerEntryDao(), watchConfig) }
        single { timeline }
        single { HttpInterceptorManager(timeline, InjectedPKJSHttpInterceptors(interceptors)) }
        single { NotificationConfigFlow(config) }
    }
    return koinApplication { modules(pkjsPlatformModule, dependencies) }.koin.get {
        parameterArrayOf(device, scope, appInfo, lockerEntry, jsPath, urlOpenRequests, logMessages)
    }
}
