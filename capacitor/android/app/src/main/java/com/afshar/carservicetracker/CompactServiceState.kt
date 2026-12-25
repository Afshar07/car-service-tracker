package com.afshar.carservicetracker

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Presentation only: the web forecast owns distance, interval and date. */
internal data class CompactServiceState(
    val amount: String,
    val caption: String,
    val detail: String,
    val remainingDots: Int?,
) {
    companion object {
        const val DOT_COUNT = 24

        fun from(remaining: Long?, status: String?, fraction: Float?, dateLabel: String?): CompactServiceState {
            if (remaining == null || remaining == Long.MIN_VALUE || status == "not-configured") {
                return CompactServiceState("—", "Service interval", "Tap to set up", null)
            }
            val overdue = remaining <= 0L || status == "overdue"
            val amount = NumberFormat.getIntegerInstance(Locale.US).format(abs(remaining))
            val dots = fraction?.takeIf { it.isFinite() && it in 0f..1f }?.let {
                if (overdue) 0 else ceil(it.toDouble() * DOT_COUNT - 0.000001).toInt().coerceIn(1, DOT_COUNT)
            }
            return CompactServiceState(
                amount = amount,
                caption = if (remaining < 0L) "km overdue" else "km left · est.",
                detail = when {
                    remaining < 0L -> "Overdue"
                    overdue -> "Service due"
                    status == "due-soon" -> "Due soon"
                    !dateLabel.isNullOrBlank() -> "Est. $dateLabel"
                    else -> "Next service"
                },
                remainingDots = dots,
            )
        }
    }
}

/** Normalized clock coordinates, shared by every radial dot mask. */
internal object ServiceDialGeometry {
    const val RING_RADIUS = 0.426f
    const val DOT_RADIUS = 0.017f

    fun position(index: Int): Pair<Float, Float> {
        require(index in 0 until CompactServiceState.DOT_COUNT)
        val angle = 2.0 * Math.PI * index / CompactServiceState.DOT_COUNT
        return Pair(
            0.5f + RING_RADIUS * sin(angle).toFloat(),
            0.5f - RING_RADIUS * cos(angle).toFloat(),
        )
    }
}
