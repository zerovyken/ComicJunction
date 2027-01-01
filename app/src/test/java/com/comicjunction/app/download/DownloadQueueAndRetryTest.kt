package com.comicjunction.app.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueAndRetryTest {

    @Test
    fun codec_roundTripsPublicTasksAndExcludesPrivateAndCompleted() {
        val tasks = listOf(
            DownloadTask(
                id = "m_1_5",
                manhwaId = 1L,
                isPrivate = false,
                title = "Tower\tOf\nGod",
                chapter = 5,
                sourceUrl = "https://example.com/ch-5",
                compressionKey = CompressionPreset.COMPACT.key,
                state = DownloadTaskState.DOWNLOADING,
                pagesDone = 10,
                pagesTotal = 25,
                bytesSaved = 450_000L,
                errorMessage = "line1\nline2",
                retryCount = 1,
                createdAtMs = 100L,
                updatedAtMs = 200L
            ),
            DownloadTask(
                id = "p_9_1",
                manhwaId = 9L,
                isPrivate = true,
                title = "Secret Title",
                chapter = 1,
                sourceUrl = "https://secret.example/1",
                state = DownloadTaskState.QUEUED
            ),
            DownloadTask(
                id = "m_2_1",
                manhwaId = 2L,
                isPrivate = false,
                title = "Done Series",
                chapter = 1,
                sourceUrl = "https://example.com/done",
                state = DownloadTaskState.COMPLETED
            ),
            DownloadTask(
                id = "m_3_7",
                manhwaId = 3L,
                isPrivate = false,
                title = "Needs Check",
                chapter = 7,
                sourceUrl = "https://example.com/ch-7",
                state = DownloadTaskState.NEEDS_CHECK,
                errorMessage = "Verification required"
            )
        )

        val encoded = DownloadQueueCodec.encodePublicTasks(tasks)
        assertFalse(encoded.contains("Secret Title"))
        assertFalse(encoded.contains("Done Series"))

        val decoded = DownloadQueueCodec.decodePublicTasks(encoded, restoreActiveAsPaused = true)
        assertEquals(2, decoded.size)

        val first = decoded[0]
        assertEquals("m_1_5", first.id)
        assertEquals("Tower\tOf\nGod", first.title)
        assertEquals(DownloadTaskState.PAUSED, first.state)
        assertEquals(10, first.pagesDone)
        assertEquals(25, first.pagesTotal)
        assertEquals("line1\nline2", first.errorMessage)
        assertFalse(first.isPrivate)

        val second = decoded[1]
        assertEquals("m_3_7", second.id)
        assertEquals(DownloadTaskState.NEEDS_CHECK, second.state)
        assertEquals("Verification required", second.errorMessage)
    }

    @Test
    fun retryPolicy_distinguishesNonRetryableCodesAndRetryAfter() {
        assertTrue(ImageFetchRetry.isNonRetryableHttpCode(404))
        assertTrue(ImageFetchRetry.isNonRetryableHttpCode(403))
        assertTrue(ImageFetchRetry.isNonRetryableHttpCode(410))
        assertFalse(ImageFetchRetry.isNonRetryableHttpCode(429))
        assertFalse(ImageFetchRetry.isNonRetryableHttpCode(503))
        assertFalse(ImageFetchRetry.isNonRetryableHttpCode(500))

        assertEquals(400L, ImageFetchRetry.computeRetryDelayMs(0, null))
        assertEquals(1_000L, ImageFetchRetry.computeRetryDelayMs(1, null))
        assertEquals(3_000L, ImageFetchRetry.computeRetryDelayMs(0, "3"))
        assertEquals(15_000L, ImageFetchRetry.computeRetryDelayMs(0, "120"))
        assertEquals(400L, ImageFetchRetry.computeRetryDelayMs(0, "0"))
    }
}
