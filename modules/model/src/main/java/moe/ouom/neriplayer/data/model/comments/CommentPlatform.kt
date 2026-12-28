package moe.ouom.neriplayer.data.model.comments

/**
 * 评论来源平台。
 *
 * 注意: 平台只由歌曲的「逻辑音源」决定 (SongItem 的 channelId / album 来源标记)，
 * 与最终播放地址 (MediaItem / streamUrl / 播放回退结果) 无关。
 */
enum class CommentPlatform {
    NETEASE,
    BILIBILI,
    QQ,
    KUGOU,
    KUWO;

    /**
     * 当前应用内是否支持点赞 / 回复 / 发送评论。
     *
     * QQ / 酷狗 / 酷我目前只接入了匿名的评论读取接口，写操作尚未验证，
     * 因此仅支持查看评论；界面据此隐藏输入框并禁用点赞与回复入口。
     */
    val supportsCommentWrite: Boolean
        get() = this == NETEASE || this == BILIBILI
}
