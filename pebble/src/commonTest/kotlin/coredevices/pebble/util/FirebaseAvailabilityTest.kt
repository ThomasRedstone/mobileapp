package coredevices.pebble.util

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FirebaseAvailabilityTest {
    @Test
    fun firebaseOrNullReturnsValue() {
        assertEquals("a@b", firebaseOrNull { "a@b" })
    }

    @Test
    fun firebaseOrNullSwallowsUninitializedFirebase() {
        assertNull(firebaseOrNull<String> { throw IllegalStateException("Default FirebaseApp is not initialized") })
    }

    @Test
    fun firebaseOrNullDoesNotHideOtherErrors() {
        assertFailsWith<UnsupportedOperationException> {
            firebaseOrNull<String> { throw UnsupportedOperationException() }
        }
    }

    @Test
    fun flowEmitsNullWhenFirebaseUnavailable() = runTest {
        val f = flow<String?> { throw IllegalStateException("not initialized") }
        assertEquals(listOf<String?>(null), f.nullIfFirebaseUnavailable().toList())
    }

    @Test
    fun flowPassesThroughNormalValues() = runTest {
        assertEquals(listOf<String?>("x", null), flowOf<String?>("x", null).nullIfFirebaseUnavailable().toList())
    }
}
