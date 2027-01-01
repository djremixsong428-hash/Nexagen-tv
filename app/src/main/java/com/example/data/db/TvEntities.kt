package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["groupTitle"]),
        Index(value = ["tvgId"]),
        Index(value = ["channelNumber"]),
        Index(value = ["streamType"])
    ]
)
data class ChannelEntity(
    @PrimaryKey val id: String,
    val tvgId: String,
    val name: String,
    val channelNumber: Int,
    val logoUrl: String,
    val groupTitle: String,
    val streamUrl: String,
    val region: String,
    val backdropKey: String,
    val isHls: Boolean,
    val isCircularLogo: Boolean = false,
    val xtreamStreamId: Int = 0,
    val streamType: String = "live", // "live", "movie", or "series"
    val containerExtension: String = "m3u8"
)

@Entity(tableName = "channel_groups")
data class ChannelGroupEntity(
    @PrimaryKey val groupTitle: String,
    val sortOrder: Int
)

@Entity(tableName = "favourites")
data class FavouriteEntity(
    @PrimaryKey val channelId: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["channelId", "startEpochMs"]),
        Index(value = ["stopEpochMs"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channelId: String,
    val startEpochMs: Long,
    val stopEpochMs: Long,
    val title: String,
    val description: String,
    val category: String
)
