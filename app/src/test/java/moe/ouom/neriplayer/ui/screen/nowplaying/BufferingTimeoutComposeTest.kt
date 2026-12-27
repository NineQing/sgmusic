package moe.ouom.neriplayer.ui.screen.nowplaying

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import moe.ouom.neriplayer.common.R as CoreCommonR
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
/** CRAP gate coverage for buffering timeout UI. */
class BufferingTimeoutComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `timeout state only turns true after sustained waiting and resets`() {
        var waiting by mutableStateOf(false)
        var timeout by mutableStateOf(50L)
        composeRule.setContent {
            val timedOut = rememberBufferingTimeoutState(waiting, timeoutMillis = timeout)
            val defaultTimedOut = rememberBufferingTimeoutState(false)
            Text(if (timedOut || defaultTimedOut) "timed-out" else "waiting")
        }
        composeRule.onNodeWithText("waiting").assertIsDisplayed()

        composeRule.runOnIdle { waiting = true }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("timed-out").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("timed-out").assertIsDisplayed()

        composeRule.runOnIdle { waiting = false }
        composeRule.onNodeWithText("waiting").assertIsDisplayed()

        composeRule.runOnIdle {
            timeout = 10L
            waiting = true
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("timed-out").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle { waiting = false }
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
        val resources = RuntimeEnvironment.getApplication().resources
        val title = resources.getString(CoreCommonR.string.nowplaying_buffering_timeout_title)
        val qualityLabel = resources.getString(CoreCommonR.string.nowplaying_buffering_timeout_quality)
        val platformLabel = resources.getString(CoreCommonR.string.nowplaying_buffering_timeout_platform)
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(qualityLabel).performClick()
        composeRule.onNodeWithText(platformLabel).performClick()
        assertEquals(1, quality)
        assertEquals(1, platform)

        composeRule.runOnIdle {
            showQuality = false
            showPlatform = false
        }
        composeRule.onNodeWithText(qualityLabel).assertDoesNotExist()
        composeRule.onNodeWithText(platformLabel).assertDoesNotExist()
        assertEquals(0, retries)
    }
}
