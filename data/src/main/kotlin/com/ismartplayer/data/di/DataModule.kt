package com.ismartplayer.data.di

import com.ismartplayer.data.repository.LibraryStateRepositoryImpl
import com.ismartplayer.data.repository.MediaDownloadRepositoryImpl
import com.ismartplayer.data.repository.MediaRepositoryImpl
import com.ismartplayer.data.repository.MusicRepositoryImpl
import com.ismartplayer.data.repository.NetworkRepositoryImpl
import com.ismartplayer.data.repository.OpenSubtitlesRepository
import com.ismartplayer.data.repository.PlaylistRepositoryImpl
import com.ismartplayer.data.repository.PrivateFolderRepositoryImpl
import com.ismartplayer.data.repository.SettingsRepositoryImpl
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaDownloadRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.MusicRepository
import com.ismartplayer.domain.repository.NetworkRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.PrivateFolderRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindModule {
    @Binds @Singleton abstract fun bindMediaRepository(impl: MediaRepositoryImpl): MediaRepository
    @Binds @Singleton abstract fun bindMusicRepository(impl: MusicRepositoryImpl): MusicRepository
    @Binds @Singleton abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository
    @Binds @Singleton abstract fun bindLibraryStateRepository(impl: LibraryStateRepositoryImpl): LibraryStateRepository
    @Binds @Singleton abstract fun bindNetworkRepository(impl: NetworkRepositoryImpl): NetworkRepository
    @Binds @Singleton abstract fun bindPrivateFolderRepository(impl: PrivateFolderRepositoryImpl): PrivateFolderRepository
    @Binds @Singleton abstract fun bindSubtitleDownloadRepository(impl: OpenSubtitlesRepository): SubtitleDownloadRepository
    @Binds @Singleton abstract fun bindMediaDownloadRepository(impl: MediaDownloadRepositoryImpl): MediaDownloadRepository
    @Binds @Singleton abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkClientModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}
