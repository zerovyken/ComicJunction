package com.comicjunction.app.data

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

object ManhwaStatus {
    const val READING = "Reading"
    const val COMPLETED = "Completed"
    const val ON_HOLD = "On Hold"

    val all: List<String> = listOf(READING, COMPLETED, ON_HOLD)
}

@Immutable
@Entity(tableName = "manhwa")
data class ManhwaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val coverImagePath: String? = null,
    val targetUrl: String,
    val currentChapter: Int = 0,
    val status: String = ManhwaStatus.READING,
    val lastUpdated: Long = System.currentTimeMillis()
)
