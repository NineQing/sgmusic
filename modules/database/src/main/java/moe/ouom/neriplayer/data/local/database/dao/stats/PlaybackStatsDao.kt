package moe.ouom.neriplayer.data.local.database.dao.stats

import androidx.room.Dao
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import androidx.room.Query
import androidx.room.Upsert
import moe.ouom.neriplayer.data.local.database.entity.stats.PlaybackStatBucketEntity
import moe.ouom.neriplayer.data.local.database.entity.stats.PlaybackStatCounterShardEntity
import moe.ouom.neriplayer.data.local.database.entity.stats.PlaybackStatDailyCounterShardEntity
import moe.ouom.neriplayer.data.local.database.entity.stats.PlaybackStatEntity

data class PlaybackStatsSummaryRow(
    val trackCount: Long,
    val totalPlayCount: Long,
    val totalListenMs: Long
)

/** 按天聚合的聆听时长（高低 32 位拆分，避免大数值溢出）。 */
data class PlaybackStatsDailySumRow(
    val dayStartAt: Long,
    val hi: Long,
    val lo: Long,
    val playCount: Long
)

/** 按艺人聚合的聆听时长。 */
data class PlaybackStatsArtistSumRow(
    val artist: String,
    val hi: Long,
    val lo: Long,
    val playCount: Long
)

@Dao
interface PlaybackStatsDao {
    @Query(
        "SELECT * FROM playback_stat " +
            "ORDER BY last_played_at DESC, identity_key ASC"
    )
    suspend fun getStats(): List<PlaybackStatEntity>

    @Query(
        "SELECT * FROM playback_stat_bucket " +
            "ORDER BY day_start_at ASC, identity_key ASC"
    )
    suspend fun getBuckets(): List<PlaybackStatBucketEntity>

    @Query(
        "SELECT * FROM playback_stat_counter_shard " +
            "ORDER BY identity_key ASC, device_id ASC, epoch_started_at ASC"
    )
    suspend fun getCounterShards(): List<PlaybackStatCounterShardEntity>

    @Query(
        "SELECT * FROM playback_stat_daily_counter_shard " +
            "ORDER BY day_start_at ASC, identity_key ASC, device_id ASC, " +
            "epoch_started_at ASC"
    )
    suspend fun getDailyCounterShards(): List<PlaybackStatDailyCounterShardEntity>

    @Upsert
    suspend fun upsertStats(stats: List<PlaybackStatEntity>)

    @Upsert
    suspend fun upsertBuckets(buckets: List<PlaybackStatBucketEntity>)

    @Upsert
    suspend fun upsertCounterShards(shards: List<PlaybackStatCounterShardEntity>)

    @Upsert
    suspend fun upsertDailyCounterShards(
        shards: List<PlaybackStatDailyCounterShardEntity>
    )

    @Query(
        "DELETE FROM playback_stat_counter_shard " +
            "WHERE identity_key IN (:identityKeys)"
    )
    suspend fun deleteCounterShards(identityKeys: List<String>)

    @Query(
        "DELETE FROM playback_stat_daily_counter_shard " +
            "WHERE identity_key IN (:identityKeys)"
    )
    suspend fun deleteDailyCounterShards(identityKeys: List<String>)

    @Query(
        "DELETE FROM playback_stat_bucket WHERE identity_key IN (:identityKeys)"
    )
    suspend fun deleteBuckets(identityKeys: List<String>)

    @Query("DELETE FROM playback_stat WHERE identity_key IN (:identityKeys)")
    suspend fun deleteStats(identityKeys: List<String>)

    @Query("DELETE FROM playback_stat_daily_counter_shard")
    suspend fun deleteAllDailyCounterShards()

    @Query("DELETE FROM playback_stat_counter_shard")
    suspend fun deleteAllCounterShards()

    @Query("DELETE FROM playback_stat_bucket")
    suspend fun deleteAllBuckets()

    @Query("DELETE FROM playback_stat")
    suspend fun deleteAllStats()

    @Query("SELECT * FROM playback_stat WHERE identity_key = :key")
    suspend fun getTrack(key: String): PlaybackStatEntity?

    @Query("SELECT * FROM playback_stat_bucket WHERE day_start_at = :day AND identity_key = :key")
    suspend fun getBucket(day: Long, key: String): PlaybackStatBucketEntity?

    @Query("SELECT * FROM playback_stat_counter_shard WHERE identity_key = :key ORDER BY device_id, epoch_started_at")
    suspend fun getTrackCounters(key: String): List<PlaybackStatCounterShardEntity>

    @Query("SELECT * FROM playback_stat_daily_counter_shard WHERE day_start_at = :day AND identity_key = :key ORDER BY device_id, epoch_started_at")
    suspend fun getBucketCounters(day: Long, key: String): List<PlaybackStatDailyCounterShardEntity>

    @Query("SELECT * FROM playback_stat ORDER BY identity_key LIMIT :limit")
    suspend fun firstIdentityPage(limit: Int): List<PlaybackStatEntity>

    @Query("SELECT * FROM playback_stat WHERE identity_key > :after ORDER BY identity_key LIMIT :limit")
    suspend fun nextIdentityPage(after: String, limit: Int): List<PlaybackStatEntity>

    suspend fun identityPage(after: String?, limit: Int): List<PlaybackStatEntity> =
        if (after == null) firstIdentityPage(limit) else nextIdentityPage(after, limit)

    @Query("SELECT * FROM playback_stat_bucket ORDER BY day_start_at, identity_key LIMIT :limit")
    suspend fun firstBucketPage(limit: Int): List<PlaybackStatBucketEntity>

    @Query("SELECT * FROM playback_stat_bucket WHERE (day_start_at, identity_key) > (:day, :identity) ORDER BY day_start_at, identity_key LIMIT :limit")
    suspend fun nextBucketPage(day: Long, identity: String, limit: Int): List<PlaybackStatBucketEntity>

    suspend fun bucketPage(day: Long?, identity: String?, limit: Int): List<PlaybackStatBucketEntity> =
        if (day == null) firstBucketPage(limit) else nextBucketPage(day, requireNotNull(identity), limit)

    @Query("SELECT * FROM playback_stat_bucket ORDER BY identity_key, day_start_at LIMIT :limit")
    suspend fun firstBucketIdentityPage(limit: Int): List<PlaybackStatBucketEntity>

    @Query("SELECT * FROM playback_stat_bucket WHERE (identity_key, day_start_at) > (:identity, :day) ORDER BY identity_key, day_start_at LIMIT :limit")
    suspend fun nextBucketIdentityPage(identity: String, day: Long, limit: Int): List<PlaybackStatBucketEntity>

    suspend fun bucketIdentityPage(identity: String?, day: Long?, limit: Int): List<PlaybackStatBucketEntity> =
        if (identity == null) firstBucketIdentityPage(limit) else nextBucketIdentityPage(identity, requireNotNull(day), limit)

    @Query("SELECT * FROM playback_stat WHERE identity_key IN (:keys)")
    suspend fun tracksByKeys(keys: List<String>): List<PlaybackStatEntity>

    @Query("SELECT * FROM playback_stat_counter_shard WHERE identity_key IN (:keys) ORDER BY identity_key, device_id, epoch_started_at")
    suspend fun trackCountersByKeys(keys: List<String>): List<PlaybackStatCounterShardEntity>

    @Query("SELECT * FROM playback_stat_daily_counter_shard WHERE day_start_at = :day AND identity_key IN (:keys) ORDER BY identity_key, device_id, epoch_started_at")
    suspend fun dailyCountersByKeys(day: Long, keys: List<String>): List<PlaybackStatDailyCounterShardEntity>

    @Query("SELECT * FROM playback_stat_counter_shard WHERE identity_key = :key AND device_id = :deviceId AND epoch_started_at = :epoch")
    suspend fun getOwnedCounter(key: String, deviceId: String, epoch: Long): PlaybackStatCounterShardEntity?

    @Query("SELECT * FROM playback_stat_daily_counter_shard WHERE day_start_at = :day AND identity_key = :key AND device_id = :deviceId AND epoch_started_at = :epoch")
    suspend fun getOwnedDailyCounter(day: Long, key: String, deviceId: String, epoch: Long): PlaybackStatDailyCounterShardEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM playback_stat_bucket LIMIT 1)")
    suspend fun hasBuckets(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM playback_stat LIMIT 1)")
    suspend fun hasStats(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM playback_stat s WHERE NOT EXISTS " +
        "(SELECT 1 FROM playback_stat_bucket b WHERE b.identity_key = s.identity_key) LIMIT 1)")
    suspend fun hasLegacyStats(): Boolean

    @Query("SELECT value FROM migration_metadata WHERE key = 'playback_stats_revision'")
    fun observeRevision(): Flow<String?>

    @Query("SELECT value FROM migration_metadata WHERE key = 'playback_stats_cleared_at'")
    fun observeClearedAt(): Flow<String?>

    @RawQuery
    suspend fun queryStats(query: SupportSQLiteQuery): List<PlaybackStatEntity>

    @RawQuery
    suspend fun querySummary(query: SupportSQLiteQuery): PlaybackStatsSummaryRow

    @Query(
        "SELECT day_start_at AS dayStartAt, " +
            "SUM(MAX(total_listen_ms, 0) >> 32) AS hi, " +
            "SUM(MAX(total_listen_ms, 0) & 4294967295) AS lo, " +
            "SUM(play_count) AS playCount " +
            "FROM playback_stat_bucket WHERE day_start_at >= :start AND day_start_at < :end " +
            "GROUP BY day_start_at ORDER BY day_start_at ASC"
    )
    suspend fun dailySums(start: Long, end: Long): List<PlaybackStatsDailySumRow>

    @Query(
        "SELECT COALESCE(NULLIF(artist, ''), '未知艺人') AS artist, " +
            "SUM(MAX(total_listen_ms, 0) >> 32) AS hi, " +
            "SUM(MAX(total_listen_ms, 0) & 4294967295) AS lo, " +
            "SUM(play_count) AS playCount " +
            "FROM playback_stat_bucket WHERE day_start_at >= :start AND day_start_at < :end " +
            "GROUP BY artist ORDER BY hi DESC, lo DESC LIMIT 8"
    )
    suspend fun artistSums(start: Long, end: Long): List<PlaybackStatsArtistSumRow>
}
