package moe.ouom.neriplayer.data.local.media

import moe.ouom.neriplayer.data.model.SongItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSongSupportScannedFolderReconcileTest {
    private val folderReference =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic"

    @Test
    fun `rescan removes stale and trashed entries under the scanned folder only`() {
        val keptScanned = safSong(id = 1, fileName = "Keep.mp3")
        val staleMissing = safSong(id = 2, fileName = "Gone.mp3")
        val trashed = safSong(id = 3, fileName = ".trashed-1700000000-Old.mp3")
        val otherFolder = safSong(id = 4, fileName = "Other.mp3", folder = "Download")
        val online = SongItem(
            id = 5, name = "Online", artist = "Artist", album = "Album", albumId = 7,
            durationMs = 1_000, coverUrl = null, channelId = "netease", audioId = "5"
        )
        val mediaStoreOnly = SongItem(
            id = 6, name = "Unknown folder", artist = "Artist",
            album = LocalSongSupport.LOCAL_ALBUM_IDENTITY, albumId = 0,
            durationMs = 1_000, coverUrl = null,
            mediaUri = "content://media/external/audio/media/42",
            localFileName = ".trashed-1700000000-Unknown.mp3",
            channelId = "local", audioId = "6"
        )

        val result = LocalSongSupport.reconcileScannedFolderEntries(
            existingSongs = listOf(
                keptScanned, staleMissing, trashed, otherFolder, online, mediaStoreOnly
            ),
            scannedSongs = listOf(keptScanned),
            scannedFolderReference = folderReference,
            scanCompleted = true
        )

        assertEquals(listOf(1L, 4L, 5L, 6L), result.keptSongs.map { it.id })
        assertEquals(listOf(2L, 3L), result.removedSongs.map { it.id })
    }

    @Test
    fun `path entries under the scanned folder are reconciled against saf scan results`() {
        val scanned = safSong(id = 1, fileName = "Keep.mp3")
        val stalePathEntry = SongItem(
            id = 2, name = "Gone", artist = "Artist",
            album = LocalSongSupport.LOCAL_ALBUM_IDENTITY, albumId = 0,
            durationMs = 1_000, coverUrl = null,
            mediaUri = "/storage/emulated/0/Music/Sub/Gone.mp3",
            localFileName = "Gone.mp3",
            localFilePath = "/storage/emulated/0/Music/Sub/Gone.mp3",
            channelId = "local", audioId = "2"
        )
        val siblingPrefixEntry = stalePathEntry.copy(
            id = 3,
            mediaUri = "/storage/emulated/0/MusicBackup/Gone.mp3",
            localFilePath = "/storage/emulated/0/MusicBackup/Gone.mp3",
            audioId = "3"
        )

        val result = LocalSongSupport.reconcileScannedFolderEntries(
            existingSongs = listOf(stalePathEntry, siblingPrefixEntry),
            scannedSongs = listOf(scanned),
            scannedFolderReference = folderReference,
            scanCompleted = true
        )

        assertEquals(listOf(3L), result.keptSongs.map { it.id })
        assertEquals(listOf(2L), result.removedSongs.map { it.id })
    }

    @Test
    fun `empty incomplete or failed scans never wipe existing entries`() {
        val existing = listOf(safSong(id = 2, fileName = "Gone.mp3"))
        val scanned = listOf(safSong(id = 1, fileName = "Keep.mp3"))

        val cases = listOf(
            Triple(emptyList<SongItem>(), true, 0),
            Triple(scanned, false, 0),
            Triple(scanned, true, 1)
        )
        cases.forEach { (songs, completed, failedCount) ->
            val result = LocalSongSupport.reconcileScannedFolderEntries(
                existingSongs = existing,
                scannedSongs = songs,
                scannedFolderReference = folderReference,
                scanCompleted = completed,
                scanFailedCount = failedCount
            )
            assertEquals(existing, result.keptSongs)
            assertEquals(emptyList<SongItem>(), result.removedSongs)
        }

        val noFolder = LocalSongSupport.reconcileScannedFolderEntries(
            existingSongs = existing,
            scannedSongs = scanned,
            scannedFolderReference = null,
            scanCompleted = true
        )
        assertEquals(existing, noFolder.keptSongs)
        assertEquals(emptyList<SongItem>(), noFolder.removedSongs)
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
