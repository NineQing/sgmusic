package moe.ouom.neriplayer.ui.screen.nowplaying

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.data.model.settings.appearance.NowPlayingBackdropStyle
import moe.ouom.neriplayer.data.model.settings.appearance.NowPlayingStyle
import moe.ouom.neriplayer.ui.theme.LocalNeriTargetColorScheme
import moe.ouom.neriplayer.ui.theme.NeriDesign

/**
 * 播放页视觉外壳，按 [NowPlayingStyle] 渲染不同的背景与配色。
 *
 * Classic 跟随应用主题；Expressive 用强调色铺一层渐变；AppleMusic 使用深色渐变 + 动态取色背景。
 * 开启「沉浸取色」后额外叠加低分辨率预模糊封面与上下边缘色彩延伸。
 * 内容槽由播放页现有的封面、歌词与控制条填充。
 */
@Composable
internal fun NowPlayingStyleShell(
    style: NowPlayingStyle,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    val colorScheme = LocalNeriTargetColorScheme.current
    val backdropStyle by AppContainer.settingsRepo.nowPlayingBackdropStyleFlow
        .collectAsStateWithLifecycle(initialValue = NowPlayingBackdropStyle.SOFT_GRADIENT)
    val coverBitmap = LocalNowPlayingCoverBitmap.current
    val immersive = backdropStyle == NowPlayingBackdropStyle.IMMERSIVE_BLEED
    val backdrop = remember(coverBitmap, immersive) {
        if (immersive) coverBitmap?.toImmersiveBackdrop() else null
    }
    val coverAverageColor = remember(coverBitmap, immersive, backdrop) {
        if (immersive) {
            backdrop?.palette?.averageColor
        } else {
            coverBitmap?.toArgbPaletteColor()
        }
    }
    when (style) {
        NowPlayingStyle.Classic -> ClassicNowPlayingShell(
            modifier = modifier,
            backdrop = backdrop,
            content = content,
            overlay = overlay
        )
        NowPlayingStyle.Expressive -> ExpressiveNowPlayingShell(
            modifier = modifier,
            accentColor = colorScheme.primary,
            coverAverageColor = coverAverageColor,
            backdrop = backdrop,
            content = content,
            overlay = overlay
        )
        NowPlayingStyle.AppleMusic -> AppleMusicNowPlayingShell(
            modifier = modifier,
            accentColor = colorScheme.primary,
            coverAverageColor = coverAverageColor,
            backdrop = backdrop,
            content = content,
            overlay = overlay
        )
    }
}

/** 传统布局：完全跟随应用主题，不额外覆盖背景。 */
@Composable
private fun ClassicNowPlayingShell(
    modifier: Modifier,
    backdrop: ImmersiveBackdrop?,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (!NeriDesign.isClean) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            )
        }
        if (backdrop != null) {
            ImmersiveBackdropLayer(backdrop)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            overlay()
        }
    }
}

/** 强调风格：顶部铺一层强调色渐变，底部保持中性，封面与控件形成更强对比。 */
@Composable
private fun ExpressiveNowPlayingShell(
    modifier: Modifier,
    accentColor: Color,
    coverAverageColor: Int?,
    backdrop: ImmersiveBackdrop?,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = 0.22f),
            accentColor.copy(alpha = 0.08f),
            Color.Transparent
        ),
        start = Offset.Zero,
        end = Offset(400f, 1200f)
    )
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
        )
        // 封面取色叠加，让底色跟随当前歌曲变化
        NowPlayingCoverGradientBackground(coverAverageColor = coverAverageColor)
        if (backdrop != null) {
            ImmersiveBackdropLayer(backdrop)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            overlay()
        }
    }
}

/** Apple Music 风格：深色渐变底，歌词与封面成为唯一视觉焦点。 */
@Composable
private fun AppleMusicNowPlayingShell(
    modifier: Modifier,
    accentColor: Color,
    coverAverageColor: Int?,
    backdrop: ImmersiveBackdrop?,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            Color(0xFF0B0B0F),
            accentColor.copy(alpha = 0.22f),
            Color(0xFF08080C)
        ),
        start = Offset.Zero,
        end = Offset(600f, 1400f)
    )
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
        )
        // 封面取色叠加，让底色跟随当前歌曲变化
        NowPlayingCoverGradientBackground(coverAverageColor = coverAverageColor)
        if (backdrop != null) {
            ImmersiveBackdropLayer(backdrop)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            overlay()
        }
    }
}

/**
 * 沉浸背景层：预模糊封面打底，上下边缘色向控制区自然延伸，
 * 再叠一层暗色 scrim 保证浅/深主题下歌词与控件文字可读。
 */
@Composable
private fun ImmersiveBackdropLayer(backdrop: ImmersiveBackdrop) {
    val blurredBitmap = remember(backdrop) {
        android.graphics.Bitmap.createBitmap(
            backdrop.blurredPixels,
            backdrop.width,
            backdrop.height,
            android.graphics.Bitmap.Config.ARGB_8888
        ).asImageBitmap()
    }
    val topColor = Color(backdrop.palette.topColor)
    val bottomColor = Color(backdrop.palette.bottomColor)
    val edgeBleed = Brush.verticalGradient(
        colors = listOf(
            topColor.copy(alpha = 0.50f),
            Color.Transparent,
            Color.Transparent,
            bottomColor.copy(alpha = 0.46f)
        )
    )
    val scrim = Brush.verticalGradient(
        colors = listOf(
            Color.Black.copy(alpha = 0.18f),
            Color.Black.copy(alpha = 0.08f),
            Color.Black.copy(alpha = 0.34f)
        )
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = BitmapPainter(blurredBitmap),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.42f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(edgeBleed)
                .background(scrim)
        )
    }
}
