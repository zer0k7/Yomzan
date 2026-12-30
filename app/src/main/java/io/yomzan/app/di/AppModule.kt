package io.yomzan.app.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.data.local.dao.AppOverrideDao
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.data.repository.UsageStatsRepositoryImpl
import io.yomzan.app.domain.repository.UsageRepository
import io.yomzan.app.domain.usecase.CalculateStreaksUseCase
import io.yomzan.app.domain.usecase.GetAppDetailUseCase
import io.yomzan.app.domain.usecase.GetReportUseCase
import io.yomzan.app.domain.usecase.GetTimelineUsageUseCase
import io.yomzan.app.domain.usecase.SaveAppOverrideUseCase
import io.yomzan.app.domain.usecase.SyncUsageDataUseCase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppIconHelper(
        @ApplicationContext context: Context
    ): AppIconHelper {
        return AppIconHelper(context)
    }

    @Provides
    @Singleton
    fun provideUserPreferencesRepository(
        @ApplicationContext context: Context,
        database: io.yomzan.app.data.local.YomzanDatabase
    ): UserPreferencesRepository {
        return UserPreferencesRepository(context, database)
    }

    @Provides
    @Singleton
    fun provideUsageRepository(
        @ApplicationContext context: Context,
        usageDao: UsageDao,
        appOverrideDao: AppOverrideDao,
        appIconHelper: AppIconHelper,
        preferences: UserPreferencesRepository
    ): UsageRepository {
        return UsageStatsRepositoryImpl(context, usageDao, appOverrideDao, appIconHelper, preferences)
    }

    @Provides
    @Singleton
    fun provideGetTimelineUsageUseCase(
        usageRepository: UsageRepository
    ): GetTimelineUsageUseCase {
        return GetTimelineUsageUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideGetReportUseCase(
        usageRepository: UsageRepository
    ): GetReportUseCase {
        return GetReportUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideSyncUsageDataUseCase(
        usageRepository: UsageRepository
    ): SyncUsageDataUseCase {
        return SyncUsageDataUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideGetAppDetailUseCase(
        usageRepository: UsageRepository
    ): GetAppDetailUseCase {
        return GetAppDetailUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideCalculateStreaksUseCase(
        usageRepository: UsageRepository
    ): CalculateStreaksUseCase {
        return CalculateStreaksUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideSaveAppOverrideUseCase(
        usageRepository: UsageRepository
    ): SaveAppOverrideUseCase {
        return SaveAppOverrideUseCase(usageRepository)
    }

    @Provides
    @Singleton
    fun provideNetworkUsageRepository(
        dataSource: io.yomzan.app.data.datasource.NetworkStatsDataSource,
        networkDao: io.yomzan.app.data.local.dao.NetworkUsageDao,
        appOverrideDao: AppOverrideDao
    ): io.yomzan.app.domain.repository.NetworkUsageRepository {
        return io.yomzan.app.data.repository.NetworkUsageRepositoryImpl(dataSource, networkDao, appOverrideDao)
    }

    @Provides
    @Singleton
    fun provideGetDataUsageUseCase(
        repository: io.yomzan.app.domain.repository.NetworkUsageRepository
    ): io.yomzan.app.domain.usecase.GetDataUsageUseCase {
        return io.yomzan.app.domain.usecase.GetDataUsageUseCase(repository)
    }

    @Provides
    @Singleton
    fun provideSyncDataUsageUseCase(
        repository: io.yomzan.app.domain.repository.NetworkUsageRepository
    ): io.yomzan.app.domain.usecase.SyncDataUsageUseCase {
        return io.yomzan.app.domain.usecase.SyncDataUsageUseCase(repository)
    }

    @Provides
    @Singleton
    fun provideAppUpdateManager(
        @ApplicationContext context: Context,
        preferences: UserPreferencesRepository
    ): io.yomzan.app.core.updater.AppUpdateManager {
        return io.yomzan.app.core.updater.AppUpdateManager(context, preferences)
    }
}
