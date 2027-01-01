package com.comicjunction.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ManhwaDao {

    @Query("SELECT * FROM manhwa ORDER BY lastUpdated DESC, id DESC")
    fun observeAll(): Flow<List<ManhwaEntity>>

    @Query("SELECT * FROM manhwa WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<ManhwaEntity?>

    @Query("SELECT * FROM manhwa WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ManhwaEntity?

    @Query("SELECT * FROM manhwa ORDER BY lastUpdated DESC, id DESC")
    suspend fun getAllOnce(): List<ManhwaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(manhwa: ManhwaEntity): Long

    @Update
    suspend fun update(manhwa: ManhwaEntity)

    @Delete
    suspend fun delete(manhwa: ManhwaEntity)

    @Query("DELETE FROM manhwa WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM manhwa")
    suspend fun deleteAll()

    @Query(
        "UPDATE manhwa SET currentChapter = currentChapter + 1, lastUpdated = :timestamp WHERE id = :id"
    )
    suspend fun incrementChapter(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query(
        "UPDATE manhwa SET currentChapter = CASE WHEN currentChapter > 0 THEN currentChapter - 1 ELSE 0 END, lastUpdated = :timestamp WHERE id = :id"
    )
    suspend fun decrementChapter(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query(
        "UPDATE manhwa SET currentChapter = :chapter, lastUpdated = :timestamp WHERE id = :id"
    )
    suspend fun setChapter(id: Long, chapter: Int, timestamp: Long = System.currentTimeMillis())

    @Query(
        "UPDATE manhwa SET targetUrl = :url, lastUpdated = :timestamp WHERE id = :id"
    )
    suspend fun updateTargetUrl(id: Long, url: String, timestamp: Long = System.currentTimeMillis())

    @Query(
        "UPDATE manhwa SET coverImagePath = :coverPath, lastUpdated = :timestamp WHERE id = :id"
    )
    suspend fun updateCoverPath(
        id: Long,
        coverPath: String?,
        timestamp: Long = System.currentTimeMillis()
    )
}
