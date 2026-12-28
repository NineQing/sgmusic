package moe.ouom.neriplayer.platform.comments

import java.util.Locale
import moe.ouom.neriplayer.platform.bilibili.playback.resolver.biliBvidOrNull
import moe.ouom.neriplayer.platform.bilibili.playback.resolver.biliCidOrNull
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentSource
import moe.ouom.neriplayer.data.model.SongSourceTags
import moe.ouom.neriplayer.data.model.SongItem

internal const val BILIBILI_CHANNEL_ID = "bilibili"
internal const val NETEASE_CHANNEL_ID = "netease"
internal const val QQ_CHANNEL_ID = "qq"
internal const val KUGOU_CHANNEL_ID = "kugou"
internal const val KUWO_CHANNEL_ID = "kw"

private val QQ_CHANNELS = setOf("qq", "tx", "qqmusic")
private val KUGOU_CHANNELS = setOf("kugou", "kg")
private val KUWO_CHANNELS = setOf("kw", "kuwo")

/**
 * 根据歌曲的「逻辑音源」解析评论来源。
 *
 * 关键规则: 平台只由 SongItem 的原始平台信息决定 ——
 * 显式 [SongItem.channelId] 优先, 其次才是 [SongItem.album] 的来源标记;
 * **绝不**由最终播放地址 (mediaUri / streamUrl) 或播放回退结果推断。
 *
 * 因此网易云歌曲即使音频回退到 Bilibili, 仍然返回网易云评论来源 (任务书 §49.2 的规范用例)。
 *
 * @return 平台不支持评论时返回 null (本地歌曲 / YouTube Music / 未知来源 / 缺少必要平台字段)
 */
fun resolveCommentSource(song: SongItem?): CommentSource? {
    if (song == null) return null

    val channelId = song.channelId?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val platform = when {
        channelId == BILIBILI_CHANNEL_ID -> CommentPlatform.BILIBILI
        channelId == NETEASE_CHANNEL_ID -> CommentPlatform.NETEASE
        channelId in QQ_CHANNELS -> CommentPlatform.QQ
        channelId in KUGOU_CHANNELS -> CommentPlatform.KUGOU
        channelId in KUWO_CHANNELS -> CommentPlatform.KUWO
        // channelId 缺失或未知时, 才回退到 album 的来源标记
        song.album.startsWith(SongSourceTags.BILIBILI, ignoreCase = true) ->
            CommentPlatform.BILIBILI

        song.album.startsWith(SongSourceTags.NETEASE, ignoreCase = true) ->
            CommentPlatform.NETEASE

        else -> null
    } ?: return null

    return when (platform) {
        CommentPlatform.QQ -> resolveQqCommentSource(song)
        CommentPlatform.KUGOU -> resolveKugouCommentSource(song)
        CommentPlatform.KUWO -> resolveKuwoCommentSource(song)
        CommentPlatform.NETEASE, CommentPlatform.BILIBILI -> resolveNeteaseOrBiliSource(song, platform)
    }
}

private fun resolveNeteaseOrBiliSource(song: SongItem, platform: CommentPlatform): CommentSource? {
    val explicitResourceId = song.audioId?.trim()?.toLongOrNull()?.takeIf { it > 0L }
    val resourceId = explicitResourceId
        ?: song.id.takeIf { it > 0L }
        ?: return null
    val isBili = platform == CommentPlatform.BILIBILI
    val normalizedSong = if (isBili) song.copy(channelId = BILIBILI_CHANNEL_ID) else song
    val bvid = normalizedSong.biliBvidOrNull().takeIf { isBili }
    val cid = normalizedSong.biliCidOrNull().takeIf { isBili }

    return CommentSource(
        platform = platform,
        resourceId = resourceId,
        secondaryId = bvid,
        subResourceId = cid,
        resourceTitle = song.name.takeIf { isBili && bvid == null && cid == null },
        hasExplicitResourceId = isBili && explicitResourceId != null
    )
}

/**
 * QQ 音乐: 评论接口要求数字 songId (topid), 而歌曲对象里通常只有 songmid (audioId)。
 * 数字 id 已知时直接作为资源 id, 否则用稳定的 [SongItem.id] 作为缓存身份,
 * 把 songmid 放进 secondaryId 供仓库层解析成数字 songId。
 */
private fun resolveQqCommentSource(song: SongItem): CommentSource? {
    val audio = song.audioId?.trim().orEmpty()
    if (audio.isEmpty()) return null
    val numericId = audio.toLongOrNull()?.takeIf { it > 0L }
    val resourceId = numericId ?: song.id.takeIf { it > 0L } ?: return null
    return CommentSource(
        platform = CommentPlatform.QQ,
        resourceId = resourceId,
        secondaryId = audio.takeIf { numericId == null },
        resourceTitle = song.name
    )
}

/**
 * 酷狗音乐: 评论接口需要数字 audio_id (childrenid) 与 32 位 hash (extdata)。
 * 搜索/浏览结果里 audioId 是数字 audio_id、platformHash 是 hash;
 * 账号歌单曲目可能只有 hash, 此时用稳定歌曲 id 作为缓存身份, 由仓库层按 hash 反查 audio_id。
 */
private fun resolveKugouCommentSource(song: SongItem): CommentSource? {
    val audioIdText = song.audioId?.trim().orEmpty()
    val audioId = audioIdText.toLongOrNull()?.takeIf { it > 0L }
    val hash = song.platformHash?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        ?: audioIdText.lowercase(Locale.ROOT).takeIf { it.length == 32 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
        ?: return null
    val resourceId = audioId ?: song.id.takeIf { it > 0L } ?: return null
    return CommentSource(
        platform = CommentPlatform.KUGOU,
        resourceId = resourceId,
        secondaryId = hash,
        subResourceId = audioId,
        resourceTitle = song.name
    )
}

/** 酷我音乐: 评论接口的 sid 就是搜索/浏览结果里的歌曲 rid (audioId)。 */
private fun resolveKuwoCommentSource(song: SongItem): CommentSource? {
    val rid = song.audioId?.trim()?.toLongOrNull()?.takeIf { it > 0L }
        ?: song.id.takeIf { it > 0L }
        ?: return null
    return CommentSource(
        platform = CommentPlatform.KUWO,
        resourceId = rid,
        resourceTitle = song.name
    )
}
