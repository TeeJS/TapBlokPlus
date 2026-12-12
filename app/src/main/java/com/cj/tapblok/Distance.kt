package com.cj.tapblok

import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/** How the home radius is shown and typed. The radius itself is always stored in metres. */
enum class DistanceUnit(val code: String, val label: String) {
    METRES("m", "Metres"),
    MILES("mi", "Miles");

    companion object {
        fun fromCode(code: String?): DistanceUnit? = entries.firstOrNull { it.code == code }

        /** Miles where people use them (US, UK, Liberia, Myanmar); metres everywhere else. */
        fun defaultFor(country: String): DistanceUnit =
            if (country.uppercase(Locale.ROOT) in setOf("US", "GB", "LR", "MM")) MILES else METRES
    }
}

/** Pure metres/miles arithmetic for the home radius, kept apart from the UI so it can be tested. */
object Distance {
    private const val METRES_PER_MILE = 1609.344

    fun milesToMetres(miles: Double): Int = (miles * METRES_PER_MILE).roundToInt()

    /**
     * Miles to two decimals, without trailing zeros: "5", "0.1", "0.09". Two decimals is enough
     * that any figure typed to two decimals reads back exactly as typed after being stored as
     * whole metres.
     */
    private fun milesText(metres: Int): String =
        String.format(Locale.US, "%.2f", metres / METRES_PER_MILE).trimEnd('0').trimEnd('.')

    /** "150 m" or "5 mi". */
    fun format(metres: Int, unit: DistanceUnit): String = when (unit) {
        DistanceUnit.METRES -> "$metres m"
        DistanceUnit.MILES -> "${milesText(metres)} mi"
    }

    /** The bare number to pre-fill the edit box with. */
    fun editText(metres: Int, unit: DistanceUnit): String = when (unit) {
        DistanceUnit.METRES -> metres.toString()
        DistanceUnit.MILES -> milesText(metres)
    }

    /** The largest value that may be typed, as text, never rounding up past [maxMetres]. */
    fun maxText(maxMetres: Int, unit: DistanceUnit): String = when (unit) {
        DistanceUnit.METRES -> "$maxMetres m"
        DistanceUnit.MILES ->
            String.format(Locale.US, "%.2f", floor(maxMetres / METRES_PER_MILE * 100) / 100) + " mi"
    }

    /**
     * What the user typed, as metres, or null if it is not a usable distance. Miles take a
     * decimal point (a comma is accepted too); metres are whole numbers.
     */
    fun parse(text: String, unit: DistanceUnit, maxMetres: Int): Int? {
        val cleaned = text.trim().replace(',', '.')
        val metres = when (unit) {
            DistanceUnit.METRES -> cleaned.toIntOrNull()
            DistanceUnit.MILES -> {
                if (cleaned.isEmpty() || cleaned.any { !it.isDigit() && it != '.' }) return null
                cleaned.toDoubleOrNull()?.takeIf { it.isFinite() && it <= 1_000 }?.let(::milesToMetres)
            }
        } ?: return null
        return metres.takeIf { it in 0..maxMetres }
    }
}
