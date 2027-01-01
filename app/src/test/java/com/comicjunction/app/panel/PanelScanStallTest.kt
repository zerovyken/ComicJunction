package com.comicjunction.app.panel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelScanStallTest {

    @Test
    fun shouldStopScanOnStall_stopsOnlyWhenEnoughPanelsAndEnoughEmptySteps() {
        // Not enough panels yet — keep scanning for lazy-loaded pages
        assertFalse(PanelExtractor.shouldStopScanOnStall(foundCount = 0, consecutiveNoNewSteps = 10))
        assertFalse(PanelExtractor.shouldStopScanOnStall(foundCount = 7, consecutiveNoNewSteps = 5))

        // Enough panels, but haven't stalled long enough
        assertFalse(PanelExtractor.shouldStopScanOnStall(foundCount = 40, consecutiveNoNewSteps = 0))
        assertFalse(PanelExtractor.shouldStopScanOnStall(foundCount = 40, consecutiveNoNewSteps = 4))

        // Enough panels AND consecutive empty scroll steps -> stop early
        assertTrue(PanelExtractor.shouldStopScanOnStall(foundCount = 8, consecutiveNoNewSteps = 5))
        assertTrue(PanelExtractor.shouldStopScanOnStall(foundCount = 85, consecutiveNoNewSteps = 6))
    }
}
