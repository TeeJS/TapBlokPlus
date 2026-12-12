package com.cj.tapblok

import org.junit.Assert.assertEquals
import org.junit.Test

class DistanceTest {

    @Test
    fun `the default radius reads as 492 feet`() {
        assertEquals(492, Distance.metresToFeet(150))
        assertEquals(150, Distance.feetToMetres(492))
    }

    @Test
    fun `a typed feet figure is shown back unchanged`() {
        val metres = Distance.feetToMetres(500)
        assertEquals(152, metres)
        assertEquals(499, Distance.metresToFeet(metres))
        assertEquals(500, Distance.shownFeet(metres, typedFeet = 500))
    }

    @Test
    fun `a typed feet figure is dropped once the radius has moved`() {
        assertEquals(492, Distance.shownFeet(150, typedFeet = 500))
        assertEquals(492, Distance.shownFeet(150, typedFeet = null))
    }

    @Test
    fun `feet become miles from a mile up`() {
        assertEquals("492 ft", Distance.formatFeet(492))
        assertEquals("5279 ft", Distance.formatFeet(5279))
        assertEquals("1.0 mi", Distance.formatFeet(5280))
        assertEquals("6.2 mi", Distance.formatFeet(Distance.metresToFeet(10_000)))
        assertEquals("150 m", Distance.formatMetres(150))
    }

    @Test
    fun `unit defaults to feet only where feet are used`() {
        assertEquals(DistanceUnit.FEET, DistanceUnit.defaultFor("US"))
        assertEquals(DistanceUnit.FEET, DistanceUnit.defaultFor("us"))
        assertEquals(DistanceUnit.METRES, DistanceUnit.defaultFor("GB"))
        assertEquals(DistanceUnit.METRES, DistanceUnit.defaultFor(""))
        assertEquals(DistanceUnit.FEET, DistanceUnit.fromCode("ft"))
        assertEquals(null, DistanceUnit.fromCode("yd"))
    }
}
