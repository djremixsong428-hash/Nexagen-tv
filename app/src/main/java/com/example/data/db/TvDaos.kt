package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels ORDER BY channelNumber ASC, name ASC")
    fun observeAllChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun countChannels(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearChannels()

    @Query("SELECT * FROM channel_groups ORDER BY sortOrder ASC")
    fun observeGroups(): Flow<List<ChannelGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroups(groups: List<ChannelGroupEntity>)

    @Query("DELETE FROM channel_groups")
    suspend fun clearGroups()
}

@Dao
interface FavouriteDao {
    @Query("SELECT channelId FROM favourites ORDER BY addedAtMs DESC")
    fun observeFavouriteIds(): Flow<List<String>>

    @Query("SELECT EXISTS(SELECT 1 FROM favourites WHERE channelId = :channelId)")
    suspend fun isFavourite(channelId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavourite(favourite: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE channelId = :channelId")
    suspend fun removeFavourite(channelId: String)
}

@Dao
interface EpgDao {
    @Query("SELECT * FROM epg_programs WHERE stopEpochMs > :minStopMs ORDER BY channelId ASC, startEpochMs ASC")
    fun observeUpcomingPrograms(minStopMs: Long): Flow<List<EpgProgramEntity>>

    @Query("SELECT COUNT(*) FROM epg_programs")
    suspend fun countPrograms(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs")
    suspend fun clearPrograms()
}
