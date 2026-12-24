package com.afshar.carservicetracker

import org.junit.Assert.*
import org.junit.Test

class CompactServiceStateTest {
    @Test fun missingOrUnconfiguredDoesNotInventProgress() {
        val missing = CompactServiceState.from(null, "not-configured", null, null)
        assertEquals("—", missing.amount)
        assertEquals("Tap to set up", missing.detail)
        assertNull(missing.remainingDots)
        assertNull(CompactServiceState.from(Long.MIN_VALUE, "on-track", 1f, null).remainingDots)
    }

    @Test fun healthyUsesSnapshotAndRoundedGauge() {
        val state = CompactServiceState.from(1280, "on-track", .128f, "Jan 25")
        assertEquals("1,280", state.amount)
        assertEquals("km left · est.", state.caption)
        assertEquals("Est. Jan 25", state.detail)
        assertEquals(2, state.remainingDots)
        assertEquals(10, CompactServiceState.from(10000, "on-track", 1f, null).remainingDots)
        assertEquals(1, CompactServiceState.from(1000, "due-soon", .1f, null).remainingDots)
    }

    @Test fun overdueAndDueSoonAreWordsNotColors() {
        val overdue = CompactServiceState.from(-250, "overdue", 0f, null)
        assertEquals("250", overdue.amount)
        assertEquals("km overdue", overdue.caption)
        assertEquals("Service due", overdue.detail)
        assertEquals(0, overdue.remainingDots)
        assertEquals("Service due", CompactServiceState.from(0, "overdue", 0f, null).detail)
        assertEquals("Due soon", CompactServiceState.from(50, "due-soon", .005f, "Jan 1").detail)
    }

    @Test fun oldSnapshotsAndInvalidFractionsDoNotFakeADial() {
        assertNull(CompactServiceState.from(500, "on-track", -1f, null).remainingDots)
        assertNull(CompactServiceState.from(500, "on-track", Float.NaN, null).remainingDots)
        assertEquals("500", CompactServiceState.from(500, "on-track", null, null).amount)
    }
}
