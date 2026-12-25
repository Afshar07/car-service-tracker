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

    const val LABEL_HEIGHT = 60

    // Five-row uppercase lettering matches the compact pixel labels on Nothing OS.
    private val labelGlyphs = mapOf(
        '0' to listOf("0110", "1001", "1001", "1001", "0110"),
        '1' to listOf("010", "110", "010", "010", "111"),
        '2' to listOf("1110", "0001", "0110", "1000", "1111"),
        '3' to listOf("1110", "0001", "0110", "0001", "1110"),
        '4' to listOf("1001", "1001", "1111", "0001", "0001"),
        '5' to listOf("1111", "1000", "1110", "0001", "1110"),
        '6' to listOf("0111", "1000", "1110", "1001", "0110"),
        '7' to listOf("1111", "0001", "0010", "0100", "0100"),
        '8' to listOf("0110", "1001", "0110", "1001", "0110"),
        '9' to listOf("0110", "1001", "0111", "0001", "1110"),
        'A' to listOf("0110", "1001", "1111", "1001", "1001"),
        'B' to listOf("1110", "1001", "1110", "1001", "1110"),
        'C' to listOf("0111", "1000", "1000", "1000", "0111"),
        'D' to listOf("1110", "1001", "1001", "1001", "1110"),
        'E' to listOf("1111", "1000", "1110", "1000", "1111"),
        'F' to listOf("1111", "1000", "1110", "1000", "1000"),
        'G' to listOf("0111", "1000", "1011", "1001", "0111"),
        'H' to listOf("1001", "1001", "1111", "1001", "1001"),
        'I' to listOf("111", "010", "010", "010", "111"),
        'J' to listOf("0011", "0001", "0001", "1001", "0110"),
        'K' to listOf("1001", "1010", "1100", "1010", "1001"),
        'L' to listOf("1000", "1000", "1000", "1000", "1111"),
        'M' to listOf("10001", "11011", "10101", "10001", "10001"),
        'N' to listOf("1001", "1101", "1011", "1001", "1001"),
        'O' to listOf("0110", "1001", "1001", "1001", "0110"),
        'P' to listOf("1110", "1001", "1110", "1000", "1000"),
        'Q' to listOf("0110", "1001", "1001", "1011", "0111"),
        'R' to listOf("1110", "1001", "1110", "1010", "1001"),
        'S' to listOf("0111", "1000", "0110", "0001", "1110"),
        'T' to listOf("11111", "00100", "00100", "00100", "00100"),
        'U' to listOf("1001", "1001", "1001", "1001", "0110"),
        'V' to listOf("10001", "10001", "01010", "01010", "00100"),
        'W' to listOf("10001", "10001", "10101", "11011", "10001"),
        'X' to listOf("1001", "1001", "0110", "1001", "1001"),
        'Y' to listOf("1001", "1001", "0110", "0010", "0010"),
        'Z' to listOf("1111", "0001", "0110", "1000", "1111"),
        ' ' to listOf("00", "00", "00", "00", "00"),
        '.' to listOf("0", "0", "0", "0", "1"),
        '·' to listOf("0", "0", "1", "0", "0"),
        '-' to listOf("000", "000", "111", "000", "000"),
        '/' to listOf("0001", "0010", "0010", "0100", "1000"),
    )

    fun labelLayout(label: String): List<Dot>? {
        val text = label.uppercase(java.util.Locale.US)
        if (text.isBlank() || text.any { it !in labelGlyphs }) return null
        val width = text.sumOf { labelGlyphs.getValue(it).first().length + 1 }.toFloat() - 1f
        val step = min((WIDTH - PADDING * 2) / width, (LABEL_HEIGHT - PADDING * 2) / 5f)
        // Avoid rendering unreadably tiny strings if an old snapshot has an unexpected date.
        if (step < 4f) return null
        var cursor = (WIDTH - width * step) / 2f
        val top = (LABEL_HEIGHT - 5f * step) / 2f
        return buildList {
            text.forEach { character ->
                val glyph = labelGlyphs.getValue(character)
                glyph.forEachIndexed { rowIndex, row ->
                    row.forEachIndexed { column, pixel ->
                        if (pixel == '1') add(Dot(
                            cursor + (column + .5f) * step,
                            top + (rowIndex + .5f) * step,
                            DOT_RADIUS * step,
                            false,
                        ))
                    }
                }
                cursor += (glyph.first().length + 1) * step
            }
        }
    }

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
