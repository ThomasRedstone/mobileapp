package io.rebble.libpebblecommon.connection.bt.ble.transport.impl

import com.juul.kable.Peripheral
import io.rebble.libpebblecommon.connection.PebbleBleIdentifier

actual fun peripheralFromIdentifier(
    identifier: PebbleBleIdentifier,
    name: String,
    autoConnect: Boolean,
): Peripheral? = error("Kable is unused on JVM: connections go through DbusGattConnector")

actual suspend fun Peripheral.requestMtuNative(mtu: Int): Int = mtu

actual suspend fun Peripheral.refreshServicesNative(): Boolean = false
