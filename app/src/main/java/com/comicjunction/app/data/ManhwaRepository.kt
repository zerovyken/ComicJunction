package com.comicjunction.app.data

import com.comicjunction.app.storage.PrivateCoverStorage
import kotlinx.coroutines.flow.Flow

class ManhwaRepository(
    private val dao: ManhwaDao,
    private val coverStorage: PrivateCoverStorage
) {

    fun observeAll(): Flow<List<ManhwaEntity>> = dao.observeAll()

    fun observeById(id: Long): Flow<ManhwaEntity?> = dao.observeById(id)

    suspend fun getById(id: Long): ManhwaEntity? = dao.getById(id)

    suspend fun getAllOnce(): List<ManhwaEntity> = dao.getAllOnce()

    suspend fun insert(manhwa: ManhwaEntity): Long = dao.insert(manhwa)

    suspend fun update(manhwa: ManhwaEntity) = dao.update(manhwa)

    suspend fun delete(manhwa: ManhwaEntity) {
        // Delete private .bin cover file before removing DB row
        coverStorage.deleteCover(manhwa.coverImagePath)
        dao.deleteById(manhwa.id)
    }

    suspend fun deleteById(id: Long) {
        val existing = dao.getById(id)
        if (existing != null) {
            coverStorage.deleteCover(existing.coverImagePath)
            dao.deleteById(id)
        }
    }

    suspend fun deleteAllWithCovers() {
        val all = dao.getAllOnce()
        all.forEach { coverStorage.deleteCover(it.coverImagePath) }
        dao.deleteAll()
    }

    suspend fun readCoverBytes(coverPath: String?): ByteArray? =
        coverStorage.readCoverBytes(coverPath)

    suspend fun saveRawCoverBytes(bytes: ByteArray): Result<String> =
        coverStorage.saveRawCoverBytes(bytes)

    suspend fun incrementChapter(id: Long) = dao.incrementChapter(id)

    suspend fun decrementChapter(id: Long) = dao.decrementChapter(id)

    suspend fun setChapter(id: Long, chapter: Int) = dao.setChapter(id, chapter.coerceAtLeast(0))

    suspend fun updateTargetUrl(id: Long, url: String) = dao.updateTargetUrl(id, url)

    suspend fun saveAndSetCover(
        manhwaId: Long,
        imageSource: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ): Result<String> {
        val oldPath = dao.getById(manhwaId)?.coverImagePath
        val result = coverStorage.saveCoverFromWebView(
            imageSource = imageSource,
            userAgent = userAgent,
            cookies = cookies,
            refererUrl = refererUrl
        )
        result.onSuccess { newPath ->
            dao.updateCoverPath(manhwaId, newPath)
            if (!oldPath.isNullOrBlank() && oldPath != newPath) {
                coverStorage.deleteCover(oldPath)
            }
        }
        return result
    }
}
