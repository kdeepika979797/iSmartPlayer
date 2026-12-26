package com.ismartplayer.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ismartplayer.core.database.dao.AudioDao
import com.ismartplayer.core.database.dao.FolderDao
import com.ismartplayer.core.database.dao.HistoryAndFavoritesDao
import com.ismartplayer.core.database.dao.MediaDownloadDao
import com.ismartplayer.core.database.dao.PlaylistDao
import com.ismartplayer.core.database.dao.PrivateAndSubtitleDao
import com.ismartplayer.core.database.dao.ProgressAndBookmarkDao
import com.ismartplayer.core.database.dao.StreamDao
import com.ismartplayer.core.database.dao.VideoDao
import com.ismartplayer.core.database.entity.AudioEntity
import com.ismartplayer.core.database.entity.BookmarkEntity
import com.ismartplayer.core.database.entity.ExcludedFolderEntity
import com.ismartplayer.core.database.entity.FavoriteEntity
import com.ismartplayer.core.database.entity.FolderEntity
import com.ismartplayer.core.database.entity.MediaDownloadEntity
import com.ismartplayer.core.database.entity.NetworkServerEntity
import com.ismartplayer.core.database.entity.PlaybackHistoryEntity
import com.ismartplayer.core.database.entity.PlaybackProgressEntity
import com.ismartplayer.core.database.entity.PlaylistEntity
import com.ismartplayer.core.database.entity.PlaylistItemEntity
import com.ismartplayer.core.database.entity.PrivateMediaEntity
import com.ismartplayer.core.database.entity.StreamEntity
import com.ismartplayer.core.database.entity.SubtitleDownloadEntity
import com.ismartplayer.core.database.entity.VideoEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        VideoEntity::class,
        AudioEntity::class,
        FolderEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        PlaybackHistoryEntity::class,
        FavoriteEntity::class,
        BookmarkEntity::class,
        StreamEntity::class,
        PlaybackProgressEntity::class,
        ExcludedFolderEntity::class,
        PrivateMediaEntity::class,
        NetworkServerEntity::class,
        SubtitleDownloadEntity::class,
        MediaDownloadEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class ISmartPlayerDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun audioDao(): AudioDao
    abstract fun folderDao(): FolderDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyAndFavoritesDao(): HistoryAndFavoritesDao
    abstract fun progressAndBookmarkDao(): ProgressAndBookmarkDao
    abstract fun streamDao(): StreamDao
    abstract fun privateAndSubtitleDao(): PrivateAndSubtitleDao
    abstract fun mediaDownloadDao(): MediaDownloadDao

    companion object {
        const val DATABASE_NAME = "ismartplayer.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_downloads` (
                        `id` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `localUri` TEXT,
                        `localFilePath` TEXT,
                        `mimeType` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `completedSegments` INTEGER NOT NULL,
                        `totalSegments` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_downloads_sourceUrl` ON `media_downloads` (`sourceUrl`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_downloads_createdAt` ON `media_downloads` (`createdAt`)")
            }
        }

        /**
         * Explicit migration registry so schema upgrades preserve user playlists,
         * favorites, bookmarks, playback progress, and encrypted vault pointers.
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        val CALLBACK = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL("PRAGMA foreign_keys = ON;")
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ISmartPlayerDatabase =
        Room.databaseBuilder(
            context,
            ISmartPlayerDatabase::class.java,
            ISmartPlayerDatabase.DATABASE_NAME
        )
            .addMigrations(*ISmartPlayerDatabase.ALL_MIGRATIONS)
            .addCallback(ISmartPlayerDatabase.CALLBACK)
            .build()

    @Provides fun provideVideoDao(db: ISmartPlayerDatabase): VideoDao = db.videoDao()
    @Provides fun provideAudioDao(db: ISmartPlayerDatabase): AudioDao = db.audioDao()
    @Provides fun provideFolderDao(db: ISmartPlayerDatabase): FolderDao = db.folderDao()
    @Provides fun providePlaylistDao(db: ISmartPlayerDatabase): PlaylistDao = db.playlistDao()
    @Provides fun provideHistoryAndFavoritesDao(db: ISmartPlayerDatabase): HistoryAndFavoritesDao = db.historyAndFavoritesDao()
    @Provides fun provideProgressAndBookmarkDao(db: ISmartPlayerDatabase): ProgressAndBookmarkDao = db.progressAndBookmarkDao()
    @Provides fun provideStreamDao(db: ISmartPlayerDatabase): StreamDao = db.streamDao()
    @Provides fun providePrivateAndSubtitleDao(db: ISmartPlayerDatabase): PrivateAndSubtitleDao = db.privateAndSubtitleDao()
    @Provides fun provideMediaDownloadDao(db: ISmartPlayerDatabase): MediaDownloadDao = db.mediaDownloadDao()
}
