package com.afshar.carservicetracker

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/** Presentation only: the web forecast owns distance, interval and date. */
internal data class CompactServiceState(
    val amount: String,
    val caption: String,
    val detail: String,
    val remainingDots: Int?,
) {
    companion object {
        const val DOT_COUNT = 10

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
