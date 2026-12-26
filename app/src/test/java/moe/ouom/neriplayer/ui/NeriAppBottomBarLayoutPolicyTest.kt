package moe.ouom.neriplayer.ui

import androidx.compose.ui.unit.dp
import moe.ouom.neriplayer.ui.component.playback.NeriMiniPlayerDefaults
import moe.ouom.neriplayer.ui.navigation.resolveMiniPlayerDockBottomPadding
import moe.ouom.neriplayer.ui.navigation.resolveMiniPlayerScreenBottomPadding
import org.junit.Assert.assertEquals
import org.junit.Test

class NeriAppBottomBarLayoutPolicyTest {
    @Test
    fun disabledBlurKeepsNavigationContentAboveBottomBar() {
        val insets = resolveBottomBarLayoutInsets(
            baseBlurRequested = false,
            bottomBarInset = 80.dp,
            reservedMiniPlayerHeight = 64.dp
        )

        assertEquals(80.dp, insets.navContentBottomPadding)
        assertEquals(64.dp, insets.screenBottomInset)
        assertEquals(0.dp, insets.miniPlayerBottomPadding)
    }

    @Test
    fun requestedBlurLetsNavigationContentExtendBehindBottomBar() {
        val insets = resolveBottomBarLayoutInsets(
            baseBlurRequested = true,
            bottomBarInset = 80.dp,
            reservedMiniPlayerHeight = 64.dp
        )

        assertEquals(0.dp, insets.navContentBottomPadding)
        assertEquals(144.dp, insets.screenBottomInset)
        assertEquals(80.dp, insets.miniPlayerBottomPadding)
    }

    @Test
    fun miniPlayerScreenBottomPaddingIsSameWithAndWithoutBlur() {
        // 恢复默认背景会关掉高级模糊，布局分支随之切换；播放条的屏幕坐标
        // 位置不能跟着变，否则收紧态会和底栏圆钮上下错开。
        val blurred = resolveBottomBarLayoutInsets(
            baseBlurRequested = true,
            bottomBarInset = 96.dp,
            reservedMiniPlayerHeight = 64.dp
        )
        val unblurred = resolveBottomBarLayoutInsets(
            baseBlurRequested = false,
            bottomBarInset = 96.dp,
            reservedMiniPlayerHeight = 64.dp
        )

        assertEquals(
            96.dp,
            resolveMiniPlayerScreenBottomPadding(
                blurred.navContentBottomPadding,
                blurred.miniPlayerBottomPadding
            )
        )
        assertEquals(
            96.dp,
            resolveMiniPlayerScreenBottomPadding(
                unblurred.navContentBottomPadding,
                unblurred.miniPlayerBottomPadding
            )
        )
    }

    @Test
    fun compactMiniPlayerMovesDownBesideDockButtonWithoutBlur() {
        // clean 风格、无高级模糊（恢复默认背景后）：展开态槽位底边在底栏
        // 上方，收紧后下移到与右侧圆钮同一行（系统导航内边距 + 底栏下边距）。
        val insets = resolveBottomBarLayoutInsets(
            baseBlurRequested = false,
            bottomBarInset = 96.dp,
            reservedMiniPlayerHeight = 64.dp
        )
        val expanded = resolveMiniPlayerScreenBottomPadding(
            insets.navContentBottomPadding,
            insets.miniPlayerBottomPadding
        ) + NeriMiniPlayerDefaults.SurfaceBottomGap

        assertEquals(
            expanded,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = expanded,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = 0f
            )
        )
        assertEquals(
            32.dp,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = expanded,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = 1f
            )
        )
        assertEquals(
            67.dp,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = expanded,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = 0.5f
            )
        )
    }

    @Test
    fun compactMiniPlayerMovesDownBesideDockButtonInMaterialStyle() {
        assertEquals(
            12.dp,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = 96.dp,
                navigationBarInset = 16.dp,
                cleanStyle = false,
                navProgress = 1f
            )
        )
    }

    @Test
    fun compactMiniPlayerNeverMovesAboveExpandedPosition() {
        // 侧栏等没有底栏的布局里展开位置已经很低，收紧不能把播放条抬上去；
        // 进度越界也要钳制，避免动画过冲把位置推出范围。
        val expanded = NeriMiniPlayerDefaults.SurfaceBottomGap

        assertEquals(
            expanded,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = expanded,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = 1f
            )
        )
        assertEquals(
            expanded,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = expanded,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = 2f
            )
        )
        assertEquals(
            102.dp,
            resolveMiniPlayerDockBottomPadding(
                expandedBottomPadding = 102.dp,
                navigationBarInset = 16.dp,
                cleanStyle = true,
                navProgress = -1f
            )
        )
    }
}
