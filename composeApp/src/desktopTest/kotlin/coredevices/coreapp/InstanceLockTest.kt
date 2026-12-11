package coredevices.coreapp

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstanceLockTest {
    private val dir = Files.createTempDirectory("instance-lock").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun secondHolderIsRefusedUntilFirstReleases() {
        val first = InstanceLock(dir).tryAcquire()
        assertNotNull(first)
        assertNull(InstanceLock(dir).tryAcquire())
        first.close()
        assertNotNull(InstanceLock(dir).tryAcquire())
    }

    @Test
    fun awaitLockPollsUntilFree() {
        val held = InstanceLock(dir).tryAcquire()!!
        var polls = 0
        val waiter = InstanceLock(dir, sleep = {
            polls++
            if (polls == 3) held.close()
        })
        assertNotNull(waiter.awaitLock())
        assertTrue(polls >= 3)
    }

    @Test
    fun uiTakesFreeLockWithoutHandoffAndClearsStaleRequest() {
        val lock = InstanceLock(dir)
        lock.handoffRequest.writeText("stale")
        assertNotNull(lock.acquireWithHandoff())
        assertFalse(lock.handoffRequest.exists())
    }

    @Test
    fun backendHandsLockToUi() {
        val backend = InstanceLock(dir)
        val backendChannel = backend.tryAcquire()!!
        val backendWatching = CountDownLatch(1)
        val backendThread = thread {
            backendWatching.countDown()
            backend.awaitHandoffRequest(pollMillis = 10)
            backendChannel.close()
        }
        backendWatching.await(5, TimeUnit.SECONDS)

        val ui = InstanceLock(dir)
        val uiChannel = ui.acquireWithHandoff(timeoutMillis = 5_000, pollMillis = 10)

        assertNotNull(uiChannel)
        assertFalse(ui.handoffRequest.exists())
        backendThread.join(5_000)
        assertFalse(backendThread.isAlive)
    }

    @Test
    fun uiGivesUpWhenHolderNeverLetsGo() {
        InstanceLock(dir).tryAcquire()!!
        var clock = 0L
        val ui = InstanceLock(dir, sleep = { clock += it }, now = { clock })

        assertNull(ui.acquireWithHandoff(timeoutMillis = 1_000, pollMillis = 100))
        assertFalse(ui.handoffRequest.exists())
    }

    @Test
    fun handoffRequestIsConsumed() {
        val lock = InstanceLock(dir)
        lock.handoffRequest.writeText("1")
        lock.awaitHandoffRequest(pollMillis = 1)
        assertFalse(lock.handoffRequest.exists())
    }
}
