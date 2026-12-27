package moe.ouom.neriplayer.ui.screen.nowplaying

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.common.R as CoreCommonR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
/** CRAP gate coverage for buffering timeout banner; state flow covered by BufferingTimeoutFlowTest. */
class BufferingTimeoutComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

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
