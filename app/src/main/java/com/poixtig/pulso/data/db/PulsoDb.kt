package com.poixtig.pulso.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.poixtig.pulso.data.api.ShortVideoItem
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "watched_aweme", indices = [Index(value = ["seen_at"])])
data class WatchedAwemeEntity(
    @PrimaryKey @ColumnInfo(name = "aweme_id") val awemeId: String,
    @ColumnInfo(name = "seen_at") val seenAt: Long,
    @ColumnInfo(name = "source_tab") val sourceTab: String,
    @ColumnInfo(name = "play_ms") val playMs: Long = 0L
)

@Entity(tableName = "cached_feed_queue", indices = [Index(value = ["channel", "cached_at"])])
data class CachedFeedEntity(
    @PrimaryKey @ColumnInfo(name = "aweme_id") val awemeId: String,
    @ColumnInfo(name = "channel") val channel: String,
    @ColumnInfo(name = "cached_at") val cachedAt: Long,
    @ColumnInfo(name = "desc") val desc: String,
    @ColumnInfo(name = "author_name") val authorName: String,
    @ColumnInfo(name = "author_id") val authorId: String,
    @ColumnInfo(name = "video_url") val videoUrl: String,
    @ColumnInfo(name = "cover_url") val coverUrl: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "width") val width: Int,
    @ColumnInfo(name = "height") val height: Int,
    @ColumnInfo(name = "codec_label") val codecLabel: String,
    @ColumnInfo(name = "resolution_label") val resolutionLabel: String,
    @ColumnInfo(name = "like_count") val likeCount: Long,
    @ColumnInfo(name = "collect_count") val collectCount: Long,
    @ColumnInfo(name = "create_time_sec") val createTimeSec: Long = 0L,
    @ColumnInfo(name = "author_avatar_url") val authorAvatarUrl: String = "",
    @ColumnInfo(name = "comment_count") val commentCount: Long = 0L,
    @ColumnInfo(name = "share_count") val shareCount: Long = 0L,
    @ColumnInfo(name = "live_room_id") val liveRoomId: String = ""
) {
    fun toDomain(): ShortVideoItem = ShortVideoItem(
        awemeId = awemeId, desc = desc, authorName = authorName, authorId = authorId,
        authorAvatarUrl = authorAvatarUrl,
        videoUrl = videoUrl, coverUrl = coverUrl, durationMs = durationMs,
        width = width, height = height, codecLabel = codecLabel,
        resolutionLabel = resolutionLabel, likeCount = likeCount, commentCount = commentCount,
        collectCount = collectCount, shareCount = shareCount,
        createTimeSec = createTimeSec, liveRoomId = liveRoomId
    )
    companion object {
        fun fromDomain(item: ShortVideoItem, channel: String, nowMs: Long) = CachedFeedEntity(
            awemeId = item.awemeId, channel = channel, cachedAt = nowMs, desc = item.desc,
            authorName = item.authorName, authorId = item.authorId, videoUrl = item.videoUrl,
            coverUrl = item.coverUrl, durationMs = item.durationMs, width = item.width,
            height = item.height, codecLabel = item.codecLabel,
            resolutionLabel = item.resolutionLabel, likeCount = item.likeCount,
            collectCount = item.collectCount, createTimeSec = item.createTimeSec,
            authorAvatarUrl = item.authorAvatarUrl, commentCount = item.commentCount,
            shareCount = item.shareCount, liveRoomId = item.liveRoomId
        )
    }
}

@Dao
interface WatchedAwemeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchedAwemeEntity)
    @Query("SELECT aweme_id FROM watched_aweme WHERE aweme_id IN (:ids)")
    suspend fun findExistingIds(ids: List<String>): List<String>
    @Query("DELETE FROM watched_aweme WHERE seen_at < :cutoffMs")
    suspend fun deleteExpired(cutoffMs: Long): Int
    @Query("SELECT COUNT(*) FROM watched_aweme")
    fun observeCount(): Flow<Int>
    @Query("DELETE FROM watched_aweme")
    suspend fun clearAll(): Int
}

@Dao
interface CachedFeedDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CachedFeedEntity>)
    @Query("SELECT * FROM cached_feed_queue WHERE channel = :channel AND cached_at >= :minCachedAt ORDER BY cached_at ASC LIMIT :limit")
    suspend fun getFreshForChannel(channel: String, minCachedAt: Long, limit: Int = 15): List<CachedFeedEntity>
    @Query("DELETE FROM cached_feed_queue WHERE aweme_id = :awemeId")
    suspend fun deleteById(awemeId: String)
    @Query("DELETE FROM cached_feed_queue WHERE cached_at < :cutoffMs")
    suspend fun deleteExpired(cutoffMs: Long): Int
    @Query("DELETE FROM cached_feed_queue")
    suspend fun clearAll(): Int
}

@Entity(tableName = "recent_watched_video", indices = [Index(value = ["watched_at"])])
data class RecentWatchedEntity(
    @PrimaryKey @ColumnInfo(name = "aweme_id") val awemeId: String,
    @ColumnInfo(name = "watched_at") val watchedAt: Long,
    @ColumnInfo(name = "play_ms") val playMs: Long = 0L,
    @ColumnInfo(name = "desc") val desc: String,
    @ColumnInfo(name = "author_name") val authorName: String,
    @ColumnInfo(name = "author_id") val authorId: String,
    @ColumnInfo(name = "author_avatar_url") val authorAvatarUrl: String = "",
    @ColumnInfo(name = "video_url") val videoUrl: String,
    @ColumnInfo(name = "cover_url") val coverUrl: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "width") val width: Int,
    @ColumnInfo(name = "height") val height: Int,
    @ColumnInfo(name = "codec_label") val codecLabel: String,
    @ColumnInfo(name = "resolution_label") val resolutionLabel: String,
    @ColumnInfo(name = "like_count") val likeCount: Long,
    @ColumnInfo(name = "collect_count") val collectCount: Long,
    @ColumnInfo(name = "comment_count") val commentCount: Long = 0L,
    @ColumnInfo(name = "share_count") val shareCount: Long = 0L,
    @ColumnInfo(name = "create_time_sec") val createTimeSec: Long = 0L,
    @ColumnInfo(name = "live_room_id") val liveRoomId: String = ""
) {
    fun toDomain(): ShortVideoItem = ShortVideoItem(
        awemeId = awemeId, desc = desc, authorName = authorName, authorId = authorId,
        authorAvatarUrl = authorAvatarUrl, videoUrl = videoUrl, coverUrl = coverUrl,
        durationMs = durationMs, width = width, height = height, codecLabel = codecLabel,
        resolutionLabel = resolutionLabel, likeCount = likeCount, commentCount = commentCount,
        collectCount = collectCount, shareCount = shareCount,
        createTimeSec = createTimeSec, liveRoomId = liveRoomId
    )
    companion object {
        fun fromDomain(item: ShortVideoItem, watchedAtMs: Long, playMs: Long = 0L) = RecentWatchedEntity(
            awemeId = item.awemeId, watchedAt = watchedAtMs, playMs = playMs,
            desc = item.desc, authorName = item.authorName, authorId = item.authorId,
            authorAvatarUrl = item.authorAvatarUrl, videoUrl = item.videoUrl, coverUrl = item.coverUrl,
            durationMs = item.durationMs, width = item.width, height = item.height,
            codecLabel = item.codecLabel, resolutionLabel = item.resolutionLabel,
            likeCount = item.likeCount, collectCount = item.collectCount,
            commentCount = item.commentCount, shareCount = item.shareCount,
            createTimeSec = item.createTimeSec, liveRoomId = item.liveRoomId
        )
    }
}

@Dao
interface RecentWatchedDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentWatchedEntity)
    @Query("SELECT * FROM recent_watched_video ORDER BY watched_at DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 100): List<RecentWatchedEntity>
    @Query("DELETE FROM recent_watched_video WHERE aweme_id NOT IN (SELECT aweme_id FROM recent_watched_video ORDER BY watched_at DESC LIMIT :limit)")
    suspend fun trimToLimit(limit: Int = 100)
    @Query("UPDATE recent_watched_video SET play_ms = :playMs, watched_at = :watchedAt WHERE aweme_id = :awemeId")
    suspend fun updatePlayPosition(awemeId: String, playMs: Long, watchedAt: Long)
    @Query("DELETE FROM recent_watched_video")
    suspend fun clearAll(): Int
}

@Database(entities = [WatchedAwemeEntity::class, CachedFeedEntity::class, RecentWatchedEntity::class], version = 5, exportSchema = false)
abstract class PulsoDatabase : RoomDatabase() {
    abstract fun watchedAwemeDao(): WatchedAwemeDao
    abstract fun cachedFeedDao(): CachedFeedDao
    abstract fun recentWatchedDao(): RecentWatchedDao
    companion object {
        @Volatile private var instance: PulsoDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `cached_feed_queue` (`aweme_id` TEXT NOT NULL, `channel` TEXT NOT NULL, `cached_at` INTEGER NOT NULL, `desc` TEXT NOT NULL, `author_name` TEXT NOT NULL, `author_id` TEXT NOT NULL, `video_url` TEXT NOT NULL, `cover_url` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `codec_label` TEXT NOT NULL, `resolution_label` TEXT NOT NULL, `like_count` INTEGER NOT NULL, `collect_count` INTEGER NOT NULL, PRIMARY KEY(`aweme_id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_feed_queue_channel_cached_at` ON `cached_feed_queue` (`channel`, `cached_at`)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_feed_queue` ADD COLUMN `create_time_sec` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_feed_queue` ADD COLUMN `author_avatar_url` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cached_feed_queue` ADD COLUMN `comment_count` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_feed_queue` ADD COLUMN `share_count` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_feed_queue` ADD COLUMN `live_room_id` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `recent_watched_video` (`aweme_id` TEXT NOT NULL, `watched_at` INTEGER NOT NULL, `play_ms` INTEGER NOT NULL DEFAULT 0, `desc` TEXT NOT NULL, `author_name` TEXT NOT NULL, `author_id` TEXT NOT NULL, `author_avatar_url` TEXT NOT NULL DEFAULT '', `video_url` TEXT NOT NULL, `cover_url` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `codec_label` TEXT NOT NULL, `resolution_label` TEXT NOT NULL, `like_count` INTEGER NOT NULL, `collect_count` INTEGER NOT NULL, `comment_count` INTEGER NOT NULL DEFAULT 0, `share_count` INTEGER NOT NULL DEFAULT 0, `create_time_sec` INTEGER NOT NULL DEFAULT 0, `live_room_id` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`aweme_id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recent_watched_video_watched_at` ON `recent_watched_video` (`watched_at`)")
            }
        }

        fun getInstance(context: Context): PulsoDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, PulsoDatabase::class.java, "pulso_dedup.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build().also { instance = it }
        }
    }
}
