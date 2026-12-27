package moe.ouom.neriplayer.data.local.playlist

import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.test.runTest
import moe.ouom.neriplayer.data.local.media.LocalSongSupport
import moe.ouom.neriplayer.data.local.playlist.system.LocalFilesPlaylist
import moe.ouom.neriplayer.data.model.SongItem
import moe.ouom.neriplayer.data.model.playlist.DISPLAY_ORDER_SONG_ORDER_VERSION
import moe.ouom.neriplayer.data.model.playlist.LocalPlaylist
import moe.ouom.neriplayer.data.model.playlist.LocalScannedFolderReconcileRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalPlaylistScannedFolderReconcileTest : LocalPlaylistRepositoryTestSupport() {
    private val folderReference =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic"

    @Test
    fun `folder rescan import shrinks local files from stale stock to the scan result`() = runTest {
        val scanned = (1L..28L).map { id -> safSong(id = id, fileName = "Song-$id.mp3") }
        val stale = (101L..173L).map { id ->
            safSong(id = id, fileName = ".trashed-1700000000-Old-$id.mp3")
        }
        val otherFolder = safSong(id = 900, fileName = "Other.mp3", folder = "Download")
        val repository = repository(
            localFilesSongs = scanned + stale + otherFolder
        )

        // 用户只勾选其中一首导入, 对账仍按扫描全集清理存量失效条目
        val result = repository.addScannedSongsToLocalFilesPlaylistWithResult(
            songs = listOf(scanned.first()),
            reconcileRequest = LocalScannedFolderReconcileRequest(
                folderReference = folderReference,
                scannedSongs = scanned,
                completed = true
            )
        )

        assertEquals(0, result.addedCount)
        assertEquals(stale.size, result.staleRemovedCount)
        val stored = repository.playlists.value
            .single { it.id == LocalFilesPlaylist.SYSTEM_ID }
            .songs
        assertEquals(29, stored.size)
        assertEquals(
            (scanned.map { it.id } + otherFolder.id).toSet(),
            stored.map { it.id }.toSet()
        )
    }

    @Test
    fun `failed or empty folder scan import keeps every existing entry`() = runTest {
        val scanned = listOf(safSong(id = 1, fileName = "Song-1.mp3"))
        val stale = safSong(id = 2, fileName = ".trashed-1700000000-Old.mp3")

        listOf(
            LocalScannedFolderReconcileRequest(folderReference, scanned, completed = false),
            LocalScannedFolderReconcileRequest(folderReference, scanned, completed = true, failedCount = 1),
            LocalScannedFolderReconcileRequest(folderReference, emptyList(), completed = true)
        ).forEach { request ->
            val repository = repository(localFilesSongs = scanned + stale)
            val result = repository.addScannedSongsToLocalFilesPlaylistWithResult(
                songs = scanned,
                reconcileRequest = request
            )
            assertEquals(0, result.staleRemovedCount)
            assertEquals(
                2,
                repository.playlists.value
                    .single { it.id == LocalFilesPlaylist.SYSTEM_ID }
                    .songs.size
            )
        }
    }

    @Test
    fun `folder rescan import into a user playlist removes only that folder stale entries`() = runTest {
        val scanned = listOf(safSong(id = 1, fileName = "Song-1.mp3"))
        val stale = safSong(id = 2, fileName = "Gone.mp3")
        val otherFolder = safSong(id = 3, fileName = "Other.mp3", folder = "Download")
        val repository = repository(
            localFilesSongs = emptyList(),
            userPlaylistSongs = scanned + stale + otherFolder
        )

        val result = repository.addScannedSongsToPlaylistWithResult(
            playlistId = 12L,
            songs = scanned,
            reconcileRequest = LocalScannedFolderReconcileRequest(
                folderReference = folderReference,
                scannedSongs = scanned,
                completed = true
            )
        )

        assertEquals(1, result.staleRemovedCount)
        assertEquals(
            listOf(1L, 3L),
            repository.playlists.value.single { it.id == 12L }.songs.map { it.id }.sorted()
        )
    }

    private fun repository(
        localFilesSongs: List<SongItem>,
        userPlaylistSongs: List<SongItem> = emptyList()
    ): LocalPlaylistRepository {
        val storage = RecordingStorage(
            primary = Gson().toJson(
                listOf(
                    LocalPlaylist(
                        id = LocalFilesPlaylist.SYSTEM_ID,
                        name = "Local Files",
                        songs = localFilesSongs.toMutableList(),
                        modifiedAt = 1_000L,
                        songOrderVersion = DISPLAY_ORDER_SONG_ORDER_VERSION
                    ),
                    LocalPlaylist(
                        id = 12L,
                        name = "Mine",
                        songs = userPlaylistSongs.toMutableList(),
                        modifiedAt = 1_000L,
                        songOrderVersion = DISPLAY_ORDER_SONG_ORDER_VERSION
                    )
                )
            )
        )
        return LocalPlaylistRepository.createForTest(
            context = mockContext(),
            file = File(tempFolder.root, "scanned_folder_reconcile.json"),
            storage = storage,
            syncMutationStore = RecordingSyncMutationStore()
        )
    }

    private fun safSong(id: Long, fileName: String, folder: String = "Music") = SongItem(
        id = id,
        name = fileName.removeSuffix(".mp3"),
        artist = "Artist",
        album = LocalSongSupport.LOCAL_ALBUM_IDENTITY,
        albumId = 0,
        durationMs = 1_000,
        coverUrl = null,
        mediaUri = "content://com.android.externalstorage.documents/tree/" +
            "primary%3A$folder/document/primary%3A$folder%2F$fileName",
        localFileName = fileName,
        localFilePath = "/storage/emulated/0/$folder/$fileName",
        channelId = "local",
        audioId = id.toString()
    )
}
