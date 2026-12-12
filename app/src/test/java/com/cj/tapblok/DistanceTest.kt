package com.cj.tapblok

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DistanceTest {
    private val max = 10_000

    @Test
    fun `five miles is stored as 8047 metres and reads back as five`() {
        assertEquals(8047, Distance.parse("5", DistanceUnit.MILES, max))
        assertEquals("5 mi", Distance.format(8047, DistanceUnit.MILES))
        assertEquals("5", Distance.editText(8047, DistanceUnit.MILES))
        assertEquals("8047 m", Distance.format(8047, DistanceUnit.METRES))
    }

    @Test
    fun `the default radius reads as 0_09 miles`() {
        assertEquals("0.09 mi", Distance.format(150, DistanceUnit.MILES))
        assertEquals("150 m", Distance.format(150, DistanceUnit.METRES))
    }

    @Test
    fun `any miles figure typed to two decimals reads back as typed`() {
        for (hundredths in 0..621) {
            val typed = String.format(java.util.Locale.US, "%.2f", hundredths / 100.0)
                .trimEnd('0').trimEnd('.')
            val metres = Distance.parse(typed, DistanceUnit.MILES, max)!!
            assertEquals(typed, Distance.editText(metres, DistanceUnit.MILES))
        }
    }

    @Test
    fun `miles accept a decimal point or comma`() {
        assertEquals(161, Distance.parse("0.1", DistanceUnit.MILES, max))
        assertEquals(161, Distance.parse("0,1", DistanceUnit.MILES, max))
        assertEquals(161, Distance.parse(" .1 ", DistanceUnit.MILES, max))
        assertEquals(0, Distance.parse("0", DistanceUnit.MILES, max))
    }

    @Test
    fun `unusable input is refused`() {
        assertNull(Distance.parse("", DistanceUnit.MILES, max))
        assertNull(Distance.parse(".", DistanceUnit.MILES, max))
        assertNull(Distance.parse("1.2.3", DistanceUnit.MILES, max))
        assertNull(Distance.parse("-1", DistanceUnit.MILES, max))
        assertNull(Distance.parse("1e3", DistanceUnit.MILES, max))
        assertNull(Distance.parse("6.22", DistanceUnit.MILES, max))
        assertNull(Distance.parse("1.5", DistanceUnit.METRES, max))
        assertNull(Distance.parse("10001", DistanceUnit.METRES, max))
        assertEquals(10_000, Distance.parse("10000", DistanceUnit.METRES, max))
    }

    @Test
    fun `the stated maximum can itself be typed`() {
        assertEquals("6.21 mi", Distance.maxText(max, DistanceUnit.MILES))
        assertEquals(9994, Distance.parse("6.21", DistanceUnit.MILES, max))
        assertEquals("10000 m", Distance.maxText(max, DistanceUnit.METRES))
    }

    @Test
    fun `unit defaults to miles only where miles are used`() {
        assertEquals(DistanceUnit.MILES, DistanceUnit.defaultFor("US"))
        assertEquals(DistanceUnit.MILES, DistanceUnit.defaultFor("us"))
        assertEquals(DistanceUnit.METRES, DistanceUnit.defaultFor("DE"))
        assertEquals(DistanceUnit.METRES, DistanceUnit.defaultFor(""))
        assertEquals(DistanceUnit.MILES, DistanceUnit.fromCode("mi"))
        assertNull(DistanceUnit.fromCode("ft"))
    }
}
