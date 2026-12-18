package ca.inventorytracker.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * All money in the app is stored as integer minor units (paise for INR).
 * No Float/Double is ever used for financial values. Division goes through
 * BigDecimal with an explicit rounding mode (HALF_UP by default).
 */
object Money {
    val ROUNDING: RoundingMode = RoundingMode.HALF_UP

    /** Parse a user-entered major-unit string ("1234.5") into minor units (123450). */
    fun parseToMinor(text: String): Long? {
        val cleaned = text.trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return 0L
        return try {
            BigDecimal(cleaned).movePointRight(2).setScale(0, ROUNDING).longValueExact()
        } catch (e: Exception) {
            null
        }
    }

    /** Minor units -> plain major string with 2 decimals, no grouping ("1234.50"). */
    fun toMajorString(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).setScale(2, ROUNDING).toPlainString()

    /** Minor units -> grouped display string without symbol ("1,234.50"). */
    fun format(minor: Long): String {
        val bd = BigDecimal(minor).movePointLeft(2).setScale(2, ROUNDING)
        val plain = bd.toPlainString()
        val parts = plain.split(".")
        val intPart = parts[0].removePrefix("-")
        val grouped = intPart.reversed().chunked(3).joinToString(",").reversed()
        val sign = if (plain.startsWith("-")) "-" else ""
        return sign + grouped + "." + parts[1]
    }

    fun formatWithSymbol(minor: Long, symbol: String): String =
        (if (minor < 0) "-" else "") + symbol + format(kotlin.math.abs(minor))

    /** total / qty rounded to minor units; 0 when qty is 0. */
    fun perUnit(totalMinor: Long, qty: Int): Long {
        if (qty == 0) return 0L
        return BigDecimal(totalMinor).divide(BigDecimal(qty), 0, ROUNDING).longValueExact()
    }

    /** Percentage (0-100 scale, 2dp) as BigDecimal; null when denominator is 0. */
    fun percent(partMinor: Long, wholeMinor: Long): BigDecimal? {
        if (wholeMinor == 0L) return null
        return BigDecimal(partMinor).multiply(BigDecimal(100))
            .divide(BigDecimal(wholeMinor), 2, ROUNDING)
    }
}
