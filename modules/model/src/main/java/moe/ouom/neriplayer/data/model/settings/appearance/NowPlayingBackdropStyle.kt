package moe.ouom.neriplayer.data.model.settings.appearance

/**
 * 播放页背景风格。
 *
 * SOFT_GRADIENT 保持原有封面平均色柔和渐变；
 * IMMERSIVE_BLEED 使用封面缩略预模糊与上下边缘取色，把封面色彩自然延伸到控制区。
 */
enum class NowPlayingBackdropStyle(val storageValue: String) {
    SOFT_GRADIENT("soft_gradient"),
    IMMERSIVE_BLEED("immersive_bleed");

    companion object {
        const val DEFAULT_STORAGE_VALUE = "soft_gradient"

        fun fromStorage(value: String?): NowPlayingBackdropStyle =
            entries.firstOrNull { it.storageValue == value } ?: SOFT_GRADIENT
    }
}
