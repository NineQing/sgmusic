package moe.ouom.neriplayer.ui.screen.nowplaying

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** CRAP gate coverage for the buffering timeout state flow branches. */
class BufferingTimeoutFlowTest {

    @Test
    fun `not waiting only emits false and completes`() = runTest {
        assertEquals(listOf(false), bufferingTimeoutFlow(false, 1_000L).toList())
    }

    @Test
    fun `waiting emits false then true after the timeout`() = runTest {
        val emissions = mutableListOf<Boolean>()
        val job = launch { bufferingTimeoutFlow(true, 1_000L).toList(emissions) }
        runCurrent()
        assertEquals(listOf(false), emissions)
        advanceTimeBy(999L)
        runCurrent()
        assertEquals(listOf(false), emissions)
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf(false, true), emissions)
        job.join()
    }
}
