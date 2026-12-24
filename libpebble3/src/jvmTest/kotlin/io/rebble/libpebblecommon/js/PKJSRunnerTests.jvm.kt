package io.rebble.libpebblecommon.js

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.test.Test

class PKJSRunnerTestsJvm : PKJSRunnerTests({ libPebble, scope, appInfo, lockerEntry, jsPath, device, urlOpenRequests, logMessages ->
    val logChannel = Channel<String>(Channel.UNLIMITED)
    scope.launch { for (message in logChannel) logMessages.emit(message) }
    createQuickJsRunner(libPebble, scope, appInfo, lockerEntry, jsPath, device, urlOpenRequests, logChannel)
}) {
    @Test
    override fun testJSExecution() = super.testJSExecution()

    @Test
    override fun testJSReady() = super.testJSReady()

    @Test
    override fun testLocalStoragePersistence() = super.testLocalStoragePersistence()

    @Test
    override fun testLocalStorageSandbox() = super.testLocalStorageSandbox()

    @Test
    override fun testLocalStorageEarlyExecution() = super.testLocalStorageEarlyExecution()
}
