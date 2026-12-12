package com.cj.tapblok

import java.util.Locale
import kotlin.math.roundToInt

/** How the home radius is shown. The radius itself is always stored in metres. */
enum class DistanceUnit(val code: String, val label: String) {
    METRES("m", "Metres"),
    FEET("ft", "Feet");

    companion object {
        fun fromCode(code: String?): DistanceUnit? = entries.firstOrNull { it.code == code }

        /** Feet where people use them (US, Liberia, Myanmar); metres everywhere else. */
        fun defaultFor(country: String): DistanceUnit =
            if (country.uppercase(Locale.ROOT) in setOf("US", "LR", "MM")) FEET else METRES
    }
}

/** Pure metres/feet arithmetic for the home radius, kept apart from the UI so it can be tested. */
object Distance {
    private const val METRES_PER_FOOT = 0.3048
    private const val FEET_PER_MILE = 5280

    fun feetToMetres(feet: Int): Int = (feet * METRES_PER_FOOT).roundToInt()

    fun metresToFeet(metres: Int): Int = (metres / METRES_PER_FOOT).roundToInt()

    /**
     * The feet figure to show for a stored radius. Converting to whole metres and back can be a
     * foot or two off (500 ft -> 152 m -> 499 ft), so the number the user typed wins for as long
     * as it still describes the stored radius.
     */
    fun shownFeet(metres: Int, typedFeet: Int?): Int =
        if (typedFeet != null && feetToMetres(typedFeet) == metres) typedFeet else metresToFeet(metres)

    fun formatMetres(metres: Int): String = "$metres m"

    /** "492 ft", or "1.2 mi" from a mile up. */
    fun formatFeet(feet: Int): String =
        if (feet < FEET_PER_MILE) "$feet ft"
        else String.format(Locale.US, "%.1f mi", feet / FEET_PER_MILE.toDouble())
}
