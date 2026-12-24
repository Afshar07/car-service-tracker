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
        assertEquals(4, state.remainingDots)
        assertEquals(24, CompactServiceState.from(10000, "on-track", 1f, null).remainingDots)
        assertEquals(3, CompactServiceState.from(1000, "due-soon", .1f, null).remainingDots)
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
    @Test fun radialDotsStartAtTwelveAndAdvanceClockwise() {
        val top = ServiceDialGeometry.position(0)
        val right = ServiceDialGeometry.position(6)
        val bottom = ServiceDialGeometry.position(12)
        val left = ServiceDialGeometry.position(18)
        assertEquals(.5f, top.first, .0001f)
        assertEquals(.074f, top.second, .0001f)
        assertEquals(.926f, right.first, .0001f)
        assertEquals(.5f, right.second, .0001f)
        assertEquals(.926f, bottom.second, .0001f)
        assertEquals(.074f, left.first, .0001f)
        val positions = (0 until CompactServiceState.DOT_COUNT).map(ServiceDialGeometry::position)
        assertEquals(24, positions.distinct().size)
        for ((x, y) in positions) {
            val distance = kotlin.math.sqrt((x - .5f) * (x - .5f) + (y - .5f) * (y - .5f))
            assertEquals(ServiceDialGeometry.RING_RADIUS, distance, .0001f)
            assertTrue(x - ServiceDialGeometry.DOT_RADIUS >= 0f && x + ServiceDialGeometry.DOT_RADIUS <= 1f)
            assertTrue(y - ServiceDialGeometry.DOT_RADIUS >= 0f && y + ServiceDialGeometry.DOT_RADIUS <= 1f)
        }
        assertEquals(12, CompactServiceState.from(5000, "on-track", .5f, null).remainingDots)
        assertEquals(1, CompactServiceState.from(1, "due-soon", .0001f, null).remainingDots)
    }
}
