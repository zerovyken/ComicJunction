package com.comicjunction.app.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateHubSequenceInvariantTest {

    @Test
    fun defaultUnlockSequence_remainsIntact() {
        assertEquals(
            listOf(
                TriggerAction.LOGO_LONG_PRESS,
                TriggerAction.FILTER_COMPLETED,
                TriggerAction.FILTER_READING
            ),
            TriggerAction.DEFAULT_SEQUENCE
        )
        assertEquals(5, TriggerAction.DEFAULT_TIME_LIMIT_SECONDS)
        assertTrue(TriggerAction.DEFAULT_SEQUENCE.size in TriggerAction.MIN_STEPS..TriggerAction.MAX_STEPS)
    }

    @Test
    fun triggerActions_roundTripKeysCleanly() {
        assertEquals(7, TriggerAction.entries.size)
        for (action in TriggerAction.entries) {
            assertEquals(action, TriggerAction.fromKey(action.key))
        }
        assertNull(TriggerAction.fromKey("unknown_action"))
    }
}
