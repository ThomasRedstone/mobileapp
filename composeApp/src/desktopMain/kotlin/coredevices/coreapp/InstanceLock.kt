package coredevices.coreapp

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException

/**
 * One process at a time owns the watch connection. On Ubuntu Touch that is either the headless
 * backend service or the UI; the UI asks the backend to step aside by writing [handoffRequest].
 */
internal class InstanceLock(
    private val dir: File,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val lockFile = File(dir, "single-instance.lock")
    val handoffRequest = File(dir, "ui-handoff-request")

    /** The returned channel holds the lock until it is closed or the process exits. */
    fun tryAcquire(): FileChannel? {
        dir.mkdirs()
        val channel = RandomAccessFile(lockFile, "rw").channel
        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (lock == null) {
            channel.close()
            return null
        }
        return channel
    }

    fun awaitLock(pollMillis: Long = 2_000): FileChannel {
        while (true) {
            tryAcquire()?.let { return it }
            sleep(pollMillis)
        }
    }

    /** Returns null if the current holder didn't let go within [timeoutMillis]. */
    fun acquireWithHandoff(timeoutMillis: Long = 15_000, pollMillis: Long = 250): FileChannel? {
        tryAcquire()?.let {
            handoffRequest.delete()
            return it
        }
        handoffRequest.writeText(ProcessHandle.current().pid().toString())
        val deadline = now() + timeoutMillis
        while (now() < deadline) {
            sleep(pollMillis)
            tryAcquire()?.let {
                handoffRequest.delete()
                return it
            }
        }
        handoffRequest.delete()
        return null
    }

    /** Blocks until the UI asks for the lock, and consumes the request so a stale one can't loop. */
    fun awaitHandoffRequest(pollMillis: Long = 1_000) {
        while (!handoffRequest.exists()) sleep(pollMillis)
        handoffRequest.delete()
    }
}
