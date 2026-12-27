package moe.ouom.neriplayer.ui.screen.nowplaying

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class BufferingTimeoutComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `timeout state only turns true after sustained waiting and resets`() {
        var waiting by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val timedOut = rememberBufferingTimeoutState(waiting, timeoutMillis = 1_000L)
            Text(if (timedOut) "timed-out" else "waiting")
        }
        composeRule.onNodeWithText("waiting").assertIsDisplayed()

        composeRule.runOnIdle { waiting = true }
        composeRule.mainClock.advanceTimeBy(999L)
        composeRule.onNodeWithText("waiting").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(2L)
        composeRule.onNodeWithText("timed-out").assertIsDisplayed()

        composeRule.runOnIdle { waiting = false }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("waiting").assertIsDisplayed()
    }

    @Test
    fun `banner shows optional actions and forwards clicks`() {
        var retries = 0
        var quality = 0
        var platform = 0
        var showQuality by mutableStateOf(true)
        var showPlatform by mutableStateOf(true)
        composeRule.setContent {
            MaterialTheme {
                NowPlayingBufferingTimeoutBanner(
                    onRetry = { retries++ },
                    onQualityClick = { quality++ },
                    onPlatformClick = { platform++ },
                    showQuality = showQuality,
                    showPlatform = showPlatform
                )
            }
        }
        composeRule.onNodeWithText("加载时间较长，可以尝试").assertIsDisplayed()
        composeRule.onNodeWithText("换音质").performClick()
        composeRule.onNodeWithText("换平台").performClick()
        assertEquals(1, quality)
        assertEquals(1, platform)

        composeRule.runOnIdle {
            showQuality = false
            showPlatform = false
        }
        composeRule.onNodeWithText("换音质").assertDoesNotExist()
        composeRule.onNodeWithText("换平台").assertDoesNotExist()
        assertEquals(0, retries)
    }
}
