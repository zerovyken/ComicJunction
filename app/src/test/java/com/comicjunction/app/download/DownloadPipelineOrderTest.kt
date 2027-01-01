package com.comicjunction.app.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadPipelineOrderTest {

    @Test
    fun filterNewOrdered_deduplicatesAndPreservesStrictOrder() {
        val seen = LinkedHashSet<String>()

        val first = PipelineUrlQueue.filterNewOrdered(
            seen,
            listOf("https://cdn.example/1.webp", " ", "https://cdn.example/2.webp", "https://cdn.example/1.webp")
        )
        assertEquals(
            listOf("https://cdn.example/1.webp", "https://cdn.example/2.webp"),
            first
        )

        val second = PipelineUrlQueue.filterNewOrdered(
            seen,
            listOf("https://cdn.example/2.webp", "https://cdn.example/3.webp", "https://cdn.example/4.webp")
        )
        assertEquals(
            listOf("https://cdn.example/3.webp", "https://cdn.example/4.webp"),
            second
        )
        assertEquals(
            listOf(
                "https://cdn.example/1.webp",
                "https://cdn.example/2.webp",
                "https://cdn.example/3.webp",
                "https://cdn.example/4.webp"
            ),
            seen.toList()
        )
    }
}
