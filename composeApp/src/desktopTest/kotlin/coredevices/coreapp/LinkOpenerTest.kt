package coredevices.coreapp

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LinkOpenerTest {
    private var scriptReady = false
    private val handled = mutableListOf<String>()

    private fun TestScope.linkOpener() = LinkOpener(
        scope = this,
        isPhoneScriptReady = { scriptReady },
        handle = { handled.add(it.toString()) },
    )

    @Test
    fun phoneScriptLinkWaitsForTheScript() = runTest {
        linkOpener().open("pebblejs://close#settings")
        advanceTimeBy(20.seconds)
        assertEquals(emptyList(), handled)

        scriptReady = true
        advanceTimeBy(1.seconds)
        assertEquals(listOf("pebblejs://close#settings"), handled)
    }

    @Test
    fun onlyTheLatestPhoneScriptLinkIsKept() = runTest {
        val opener = linkOpener()
        opener.open("pebblejs://close#old")
        advanceTimeBy(5.seconds)
        opener.open("pebblejs://close#new")
        scriptReady = true
        advanceUntilIdle()
        assertEquals(listOf("pebblejs://close#new"), handled)
    }

    @Test
    fun phoneScriptLinkIsNotKeptForever() = runTest {
        linkOpener().open("pebblejs://close#settings")
        advanceTimeBy(2.minutes)
        val handledWithoutScript = handled.toList()
        scriptReady = true
        advanceUntilIdle()
        assertEquals(handledWithoutScript, handled)
    }

    @Test
    fun otherLinksOpenAtOnce() = runTest {
        linkOpener().open("pebble://navbar/index")
        runCurrent()
        assertEquals(listOf("pebble://navbar/index"), handled)
    }
}
