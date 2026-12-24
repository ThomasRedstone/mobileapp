package io.rebble.libpebblecommon.di

import kotlin.test.Test
import kotlin.test.assertEquals

class LomiriOpenDbusTest {
    @Test
    fun appIdIsEscapedAsAnObjectPath() {
        assertEquals(
            "/coreapp_2ethomasredstone_5fcoreapp_5f0_2e1_2e72",
            lomiriObjectPath("coreapp.thomasredstone_coreapp_0.1.72"),
        )
    }
}
