package moe.ouom.neriplayer.data.model.comments

/**
 * 歌曲对应的评论逻辑音源。
 *
 * @param resourceId 网易云为歌曲 id, Bilibili 也可能是历史打包播放 id;
 *   QQ 为数字 songId (未知时为稳定歌曲 id); 酷狗为数字 audio_id (未知时为稳定歌曲 id); 酷我为 rid
 * @param secondaryId Bilibili 的 bvid (若已知), QQ 的 songmid, 酷狗的 32 位 hash, 网易云/酷我为 null
 * @param subResourceId 保留 Bilibili cid, 历史打包 id 需要按分 P 校验; 酷狗为数字 audio_id
 * @param resourceTitle 没有 BV 号或 cid 时，播放侧还需要按标题匹配分 P
 * @param hasExplicitResourceId 保留 audioId 是否明确提供，沿用播放侧的历史 id 判定
 */
data class CommentSource(
    val platform: CommentPlatform,
    val resourceId: Long,
    val secondaryId: String? = null,
    val subResourceId: Long? = null,
    val resourceTitle: String? = null,
    val hasExplicitResourceId: Boolean = false
) {
    /** 逻辑来源键，Bilibili 分页缓存另按确认后的 aid 绑定 */
    val key: String
        get() = "${platform.name}:$resourceId"
}
