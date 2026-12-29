package io.yomzan.app.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.yomzan.app.core.util.Constants
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.dao.AppOverrideDao
import io.yomzan.app.data.local.dao.UsageDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): YomzanDatabase {
        return Room.databaseBuilder(
            context,
            YomzanDatabase::class.java,
            Constants.DATABASE_NAME
        ).addMigrations(*io.yomzan.app.data.local.historyMigrations).build()
    }

    @Provides
    @Singleton
    fun provideUsageDao(database: YomzanDatabase): UsageDao {
        return database.usageDao()
    }

    @Provides
    @Singleton
    fun provideAppOverrideDao(database: YomzanDatabase): AppOverrideDao {
        return database.appOverrideDao()
    }

    @Provides
    @Singleton
    fun provideNetworkUsageDao(database: YomzanDatabase): io.yomzan.app.data.local.dao.NetworkUsageDao {
        return database.networkUsageDao()
    }
}
