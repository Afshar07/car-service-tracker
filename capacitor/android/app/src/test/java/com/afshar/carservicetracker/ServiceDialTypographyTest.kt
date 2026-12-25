package com.afshar.carservicetracker

import org.junit.Assert.*
import org.junit.Test

class ServiceDialTypographyTest {
    @Test fun allDigitsAndGroupingRenderInsideMask() {
        for (amount in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "1,280", "9,999,999", "9,223,372,036,854,775,807")) {
            val dots = ServiceDialTypography.layout(amount)
            assertTrue(dots.any { !it.isUnit })
            assertTrue(dots.any { it.isUnit })
            for (dot in dots) {
                assertTrue(dot.radius > 0f)
                assertTrue(dot.x - dot.radius >= 0f)
                assertTrue(dot.x + dot.radius <= ServiceDialTypography.WIDTH)
                assertTrue(dot.y - dot.radius >= 0f)
                assertTrue(dot.y + dot.radius <= ServiceDialTypography.HEIGHT)
            }
        }
    }

    @Test fun unitIsSmallerToRightAndBottomAligned() {
        val dots = ServiceDialTypography.layout("1,280")
        val digits = dots.filterNot { it.isUnit }
        val unit = dots.filter { it.isUnit }
        assertTrue(unit.minOf { it.x - it.radius } > digits.maxOf { it.x + it.radius })
        assertTrue(unit.first().radius < digits.first().radius)
        assertTrue(unit.minOf { it.y } > digits.minOf { it.y })
        assertEquals(digits.maxOf { it.y + it.radius }, unit.maxOf { it.y + it.radius }, 1f)
    }

    @Test fun uppercaseLabelsAndDatesFitTheMask() {
        val labels = listOf("Left · est.", "Due soon", "Service due", "Overdue", "Next service", "Service", "Tap to set up") +
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec").map { "Est. $it 25" }
        labels.forEach { label ->
            val dots = requireNotNull(ServiceDialTypography.labelLayout(label))
            assertTrue(dots.isNotEmpty())
            assertEquals(dots, ServiceDialTypography.labelLayout(label.uppercase(java.util.Locale.US)))
            dots.forEach { dot ->
                assertTrue(dot.x - dot.radius >= 0f)
                assertTrue(dot.x + dot.radius <= ServiceDialTypography.WIDTH)
                assertTrue(dot.y - dot.radius >= 0f)
                assertTrue(dot.y + dot.radius <= ServiceDialTypography.LABEL_HEIGHT)
            }
        }
        assertNull(ServiceDialTypography.labelLayout(" "))
        assertNull(ServiceDialTypography.labelLayout("تاریخ"))
        assertNull(ServiceDialTypography.labelLayout("A".repeat(100)))
    }

    @Test fun formattedSnapshotAmountsKeepExactNumbers() {
        val states = listOf(
            CompactServiceState.from(1280, "on-track", .5f, "Jan 25"),
            CompactServiceState.from(-250, "overdue", 0f, null),
            CompactServiceState.from(0, "overdue", 0f, null),
        )
        assertEquals(listOf("1,280", "250", "0"), states.map { it.amount })
        states.forEach { assertTrue(ServiceDialTypography.layout(it.amount).isNotEmpty()) }
    }
}
