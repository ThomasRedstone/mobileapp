package io.rebble.libpebblecommon.connection

import io.rebble.libpebblecommon.BleConfig
import io.rebble.libpebblecommon.asFlow
import io.rebble.libpebblecommon.connection.bt.ble.BlePlatformConfig
import io.rebble.libpebblecommon.di.platformModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class CreatePlatformIdentifierTest {
    @Test
    fun `JVM BLE connection attempts do not create a Kable peripheral`() {
        val platformConfig = koinApplication { modules(platformModule) }.koin.get<BlePlatformConfig>()
        val create = RealCreatePlatformIdentifier(BleConfig().asFlow(), platformConfig)

        assertEquals<PlatformIdentifier?>(
            PlatformIdentifier.DbusBlePlatformIdentifier("AA:BB:CC:DD:EE:FF"),
            create.identifier("AA:BB:CC:DD:EE:FF".asPebbleBleIdentifier(), "Pebble", lastAttemptFailed = true),
        )
    }
}
