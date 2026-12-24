package io.rebble.libpebblecommon.connection.bt.ble.transport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdvertisementGateTest {
    private val calls = mutableListOf<String>()
    private var failRegister = false
    private val gate = AdvertisementGate(
        register = { calls += "register"; if (failRegister) error("bluez said no") },
        unregister = { calls += "unregister" },
    )

    @Test
    fun noAdvertisementUntilAWatchIsRegistered() {
        gate.sync()
        assertEquals(emptyList(), calls)
        assertFalse(gate.isAdvertising)
    }

    @Test
    fun advertisesWhileRegisteredAndStopsWhenTheLastWatchGoes() {
        gate.deviceRegistered("a")
        gate.sync()
        gate.deviceRegistered("b")
        gate.sync()
        gate.deviceUnregistered("a")
        gate.sync()
        assertEquals(listOf("register"), calls)
        assertTrue(gate.isAdvertising)

        gate.deviceUnregistered("b")
        gate.sync()
        assertEquals(listOf("register", "unregister"), calls)
        assertFalse(gate.isAdvertising)
    }

    @Test
    fun outOfOrderSyncsConverge() {
        // A watch connects and drops before either queued sync has run.
        gate.deviceRegistered("a")
        gate.deviceUnregistered("a")
        gate.sync()
        gate.sync()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun failedRegisterIsRetriedOnTheNextSync() {
        failRegister = true
        gate.deviceRegistered("a")
        gate.sync()
        assertFalse(gate.isAdvertising)
        failRegister = false
        gate.sync()
        assertTrue(gate.isAdvertising)
        assertEquals(listOf("register", "register"), calls)
    }
}
