package com.afshar.carservicetracker

import kotlin.math.min

/** A small, original round-dot typeface. Geometry is independent of Android and theme. */
internal object ServiceDialTypography {
    const val WIDTH = 344
    const val HEIGHT = 128
    private const val UNIT_SCALE = .62f
    private const val UNIT_GAP = 1.4f
    private const val DOT_RADIUS = .43f
    private const val PADDING = 5f

    data class Dot(val x: Float, val y: Float, val radius: Float, val isUnit: Boolean)

    private val glyphs = mapOf(
        '0' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
        '1' to listOf("010", "110", "010", "010", "010", "010", "111"),
        '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
        '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
        '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
        '5' to listOf("11111", "10000", "10000", "11110", "00001", "00001", "11110"),
        '6' to listOf("01110", "10000", "10000", "11110", "10001", "10001", "01110"),
        '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
        '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
        '9' to listOf("01110", "10001", "10001", "01111", "00001", "00001", "01110"),
        ',' to listOf("00", "00", "00", "00", "00", "01", "10"),
        'k' to listOf("1000", "1000", "1000", "1001", "1010", "1100", "1010", "1001"),
        'm' to listOf("110110", "101001", "101001", "101001", "101001"),
    )

    private fun width(text: String): Float =
        text.sumOf { glyphs.getValue(it).first().length + 1 }.toFloat() - 1f

    /** Unit is deliberately smaller and shares the bottom baseline, never stacked. */
    fun layout(amount: String): List<Dot> {
        require(amount.isNotEmpty() && amount.all { it in '0'..'9' || it == ',' })
        val amountWidth = width(amount)
        val totalWidth = amountWidth + UNIT_GAP + width("km") * UNIT_SCALE
        val scale = min((WIDTH - PADDING * 2) / totalWidth, (HEIGHT - PADDING * 2) / 7f)
        val x = (WIDTH - totalWidth * scale) / 2f
        val y = (HEIGHT - 7f * scale) / 2f

        return buildList {
            fun draw(text: String, startX: Float, step: Float, isUnit: Boolean) {
                var cursor = startX
                text.forEach { character ->
                    val rows = glyphs.getValue(character)
                    val top = y + 7f * scale - rows.size * step
                    rows.forEachIndexed { rowIndex, row ->
                        row.forEachIndexed { column, pixel ->
                            if (pixel == '1') add(Dot(
                                cursor + (column + .5f) * step,
                                top + (rowIndex + .5f) * step,
                                DOT_RADIUS * step,
                                isUnit,
                            ))
                        }
                    }
                    cursor += (rows.first().length + 1) * step
                }
            }
            draw(amount, x, scale, false)
            draw("km", x + (amountWidth + UNIT_GAP) * scale, scale * UNIT_SCALE, true)
        }
    }
}
