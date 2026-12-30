package io.yomzan.app.data.local.dao

import androidx.room.*
import io.yomzan.app.data.local.entity.SettingsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SettingsDao {
    @Query("SELECT * FROM user_settings WHERE id = 1")
    suspend fun current(): SettingsEntity?

    @Query("SELECT * FROM user_settings WHERE id = 1")
    fun observe(): Flow<SettingsEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun initialize(value: SettingsEntity)

    @Update
    suspend fun save(value: SettingsEntity)
}
