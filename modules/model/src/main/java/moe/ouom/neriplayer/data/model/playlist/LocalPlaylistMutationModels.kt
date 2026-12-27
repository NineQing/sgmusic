package moe.ouom.neriplayer.data.model.playlist

import moe.ouom.neriplayer.data.model.playlist.LocalPlaylist
import moe.ouom.neriplayer.data.model.SongItem

data class LocalPlaylistSongAddResult(
    val addedSongs: List<SongItem>,
    val removedStaleSongs: List<SongItem> = emptyList()
) {
    val addedCount: Int
        get() = addedSongs.size

    val staleRemovedCount: Int
        get() = removedStaleSongs.size
}

/**
 * 一次完整文件夹扫描的对账范围: [scannedSongs] 是扫描全集 (不是用户勾选子集),
 * 只有 [completed] 且 [failedCount] 为 0 时才允许据此清理歌单里的失效条目
 */
data class LocalScannedFolderReconcileRequest(
    val folderReference: String,
    val scannedSongs: List<SongItem>,
    val completed: Boolean,
    val failedCount: Int = 0
)

data class LocalPlaylistSongDeleteResult(
    val playlistId: Long,
    val song: SongItem,
    val index: Int
)

data class LocalPlaylistDeleteResult(
    val playlist: LocalPlaylist,
    val index: Int
)
