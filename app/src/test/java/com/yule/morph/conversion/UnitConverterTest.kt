package com.yule.morph.conversion

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitConverterTest {

    private fun assertDecimalEquals(expected: String, actual: BigDecimal) {
        assertEquals(
            "expected $expected but was $actual",
            0,
            BigDecimal(expected).compareTo(actual),
        )
    }

    @Test
    fun standardCategoriesHaveExpectedOrderAndLabels() {
        val categories = UnitConverter.standardCategories
        assertEquals(
            listOf("length", "area", "volume", "weight", "temperature", "speed", "pressure", "power"),
            categories.map { it.id },
        )
        assertEquals(
            listOf("长度", "面积", "体积", "重量", "温度", "速度", "压强", "功率"),
            categories.map { it.label },
        )
        assertEquals(
            listOf("mm", "cm", "m", "km", "um", "in", "ft", "yd", "mi", "nmi", "chi"),
            categories[0].items.map { it.id },
        )
        assertEquals(
            listOf("mm2", "cm2", "m2", "km2", "mu", "ha", "acre", "in2", "ft2", "yd2", "mi2"),
            categories[1].items.map { it.id },
        )
        assertEquals(
            listOf("ml", "l", "m3", "in3", "ft3", "floz", "galus", "galuk", "tsp", "tbsp"),
            categories[2].items.map { it.id },
        )
        assertEquals(
            listOf("mg", "g", "kg", "t", "jin", "liang", "lb", "oz", "ct"),
            categories[3].items.map { it.id },
        )
        assertEquals(
            listOf("c", "f", "k"),
            categories[4].items.map { it.id },
        )
        assertEquals(
            listOf("ms", "kmh", "kn", "mph", "fts", "mach"),
            categories[5].items.map { it.id },
        )
        assertEquals(
            listOf("pa", "hpa", "kpa", "mpa", "bar", "mbar", "atm", "mmhg", "psi", "kgcm2"),
            categories[6].items.map { it.id },
        )
        assertEquals(
            listOf("w", "kw", "mw", "ps", "hp", "btuh"),
            categories[7].items.map { it.id },
        )
    }

    @Test
    fun categoryByIdFindsKnownAndReturnsNullForUnknown() {
        val length = UnitConverter.categoryById("length")
        assertNotNull(length)
        assertEquals("长度", length!!.label)
        assertEquals(UnitItem("mi", "mi", "英里"), length.items.first { it.id == "mi" })
        assertNull(UnitConverter.categoryById("unknown"))
    }

    @Test
    fun mileConvertsToExactKilometers() {
        assertDecimalEquals(
            "1.609344",
            UnitConverter.convertBig("length", BigDecimal.ONE, "mi", "km"),
        )
        assertEquals(
            1.609344,
            UnitConverter.convert("length", 1.0, "mi", "km"),
            1e-12,
        )
        assertEquals(
            0.621371192237334,
            UnitConverter.convert("length", 1.0, "km", "mi"),
            1e-12,
        )
    }

    @Test
    fun lengthUnitsMatchDefinitions() {
        assertDecimalEquals("1000", UnitConverter.convertBig("length", BigDecimal.ONE, "km", "m"))
        assertDecimalEquals("25.4", UnitConverter.convertBig("length", BigDecimal.ONE, "in", "mm"))
        assertDecimalEquals("12", UnitConverter.convertBig("length", BigDecimal.ONE, "ft", "in"))
        assertDecimalEquals("3", UnitConverter.convertBig("length", BigDecimal.ONE, "yd", "ft"))
        assertDecimalEquals("5280", UnitConverter.convertBig("length", BigDecimal.ONE, "mi", "ft"))
        assertDecimalEquals("1852", UnitConverter.convertBig("length", BigDecimal.ONE, "nmi", "m"))
        assertDecimalEquals("1000", UnitConverter.convertBig("length", BigDecimal.ONE, "mm", "um"))
        val chiToM = UnitConverter.convert("length", 1.0, "chi", "m")
        assertEquals(1.0 / 3.0, chiToM, 1e-12)
    }

    @Test
    fun areaMuAndAcreConversions() {
        val muExpected = BigDecimal(2000).divide(
            BigDecimal(3),
            MathContext(24, RoundingMode.HALF_UP),
        )
        assertDecimalEquals(
            muExpected.toPlainString(),
            UnitConverter.convertBig("area", BigDecimal.ONE, "mu", "m2"),
        )
        assertDecimalEquals(
            "0.0015",
            UnitConverter.convertBig("area", BigDecimal.ONE, "m2", "mu"),
        )
        assertDecimalEquals("10000", UnitConverter.convertBig("area", BigDecimal.ONE, "ha", "m2"))
        assertDecimalEquals("4046.8564224", UnitConverter.convertBig("area", BigDecimal.ONE, "acre", "m2"))
        assertDecimalEquals(
            "2589988.110336",
            UnitConverter.convertBig("area", BigDecimal.ONE, "mi2", "m2"),
        )
        assertDecimalEquals(
            "15",
            UnitConverter.convertBig("area", BigDecimal.ONE, "ha", "mu"),
        )
    }

    @Test
    fun weightUnitsMatchDefinitions() {
        assertDecimalEquals("0.5", UnitConverter.convertBig("weight", BigDecimal.ONE, "jin", "kg"))
        assertDecimalEquals("2", UnitConverter.convertBig("weight", BigDecimal.ONE, "kg", "jin"))
        assertDecimalEquals("0.05", UnitConverter.convertBig("weight", BigDecimal.ONE, "liang", "kg"))
        assertDecimalEquals("0.1", UnitConverter.convertBig("weight", BigDecimal.ONE, "liang", "jin"))
        assertDecimalEquals("0.45359237", UnitConverter.convertBig("weight", BigDecimal.ONE, "lb", "kg"))
        assertDecimalEquals("16", UnitConverter.convertBig("weight", BigDecimal.ONE, "lb", "oz"))
        assertDecimalEquals("0.2", UnitConverter.convertBig("weight", BigDecimal.ONE, "ct", "g"))
        assertDecimalEquals("1000", UnitConverter.convertBig("weight", BigDecimal.ONE, "t", "kg"))
        assertDecimalEquals("1000000", UnitConverter.convertBig("weight", BigDecimal.ONE, "kg", "mg"))
    }

    @Test
    fun temperatureConversionsAreAccurate() {
        assertDecimalEquals("212", UnitConverter.convertBig("temperature", BigDecimal("100"), "c", "f"))
        assertDecimalEquals("373.15", UnitConverter.convertBig("temperature", BigDecimal("100"), "c", "k"))
        assertDecimalEquals("32", UnitConverter.convertBig("temperature", BigDecimal("0"), "c", "f"))
        assertDecimalEquals("0", UnitConverter.convertBig("temperature", BigDecimal("32"), "f", "c"))
        assertDecimalEquals("-40", UnitConverter.convertBig("temperature", BigDecimal("-40"), "c", "f"))
        assertDecimalEquals("-40", UnitConverter.convertBig("temperature", BigDecimal("-40"), "f", "c"))
        assertDecimalEquals("0", UnitConverter.convertBig("temperature", BigDecimal("273.15"), "k", "c"))
        assertDecimalEquals("32", UnitConverter.convertBig("temperature", BigDecimal("273.15"), "k", "f"))
        assertDecimalEquals("212", UnitConverter.convertBig("temperature", BigDecimal("373.15"), "k", "f"))
        assertDecimalEquals("100", UnitConverter.convertBig("temperature", BigDecimal("212"), "f", "c"))
        assertDecimalEquals("373.15", UnitConverter.convertBig("temperature", BigDecimal("212"), "f", "k"))
        assertEquals(100.0, UnitConverter.convert("temperature", 212.0, "f", "c"), 1e-12)
    }

    @Test
    fun volumeUnitsMatchDefinitions() {
        assertDecimalEquals("3.785411784", UnitConverter.convertBig("volume", BigDecimal.ONE, "galus", "l"))
        assertDecimalEquals("4.54609", UnitConverter.convertBig("volume", BigDecimal.ONE, "galuk", "l"))
        assertDecimalEquals("0.0295735295625", UnitConverter.convertBig("volume", BigDecimal.ONE, "floz", "l"))
        assertDecimalEquals("1000", UnitConverter.convertBig("volume", BigDecimal.ONE, "m3", "l"))
        assertDecimalEquals("1000", UnitConverter.convertBig("volume", BigDecimal.ONE, "l", "ml"))
        assertDecimalEquals("3", UnitConverter.convertBig("volume", BigDecimal.ONE, "tbsp", "tsp"))
        assertDecimalEquals("128", UnitConverter.convertBig("volume", BigDecimal.ONE, "galus", "floz"))
        assertDecimalEquals(
            "16.387064",
            UnitConverter.convertBig("volume", BigDecimal.ONE, "in3", "ml"),
        )
    }

    @Test
    fun speedUnitsMatchDefinitions() {
        assertDecimalEquals("1.852", UnitConverter.convertBig("speed", BigDecimal.ONE, "kn", "kmh"))
        assertDecimalEquals("343", UnitConverter.convertBig("speed", BigDecimal.ONE, "mach", "ms"))
        assertDecimalEquals("1.609344", UnitConverter.convertBig("speed", BigDecimal.ONE, "mph", "kmh"))
        assertDecimalEquals("0.44704", UnitConverter.convertBig("speed", BigDecimal.ONE, "mph", "ms"))
        assertDecimalEquals("3.6", UnitConverter.convertBig("speed", BigDecimal.ONE, "ms", "kmh"))
        assertDecimalEquals("0.3048", UnitConverter.convertBig("speed", BigDecimal.ONE, "fts", "ms"))
    }

    @Test
    fun pressureConversionsAreAccurate() {
        assertDecimalEquals(
            "2.20632233381387552",
            UnitConverter.convertBig("pressure", BigDecimal("32"), "psi", "bar"),
        )
        assertEquals(2.206, UnitConverter.convert("pressure", 32.0, "psi", "bar"), 0.001)
        assertDecimalEquals("101325", UnitConverter.convertBig("pressure", BigDecimal.ONE, "atm", "pa"))
        assertDecimalEquals("1.01325", UnitConverter.convertBig("pressure", BigDecimal.ONE, "atm", "bar"))
        assertDecimalEquals("133.322387415", UnitConverter.convertBig("pressure", BigDecimal.ONE, "mmhg", "pa"))
        assertDecimalEquals("98066.5", UnitConverter.convertBig("pressure", BigDecimal.ONE, "kgcm2", "pa"))
        assertDecimalEquals("1000000", UnitConverter.convertBig("pressure", BigDecimal.ONE, "mpa", "pa"))
        assertDecimalEquals("1000", UnitConverter.convertBig("pressure", BigDecimal.ONE, "bar", "mbar"))
        assertEquals(
            14.695948775513,
            UnitConverter.convert("pressure", 1.0, "atm", "psi"),
            1e-9,
        )
    }

    @Test
    fun powerPsAndHpAreDistinct() {
        assertDecimalEquals("735.49875", UnitConverter.convertBig("power", BigDecimal.ONE, "ps", "w"))
        assertDecimalEquals("745.69987158227022", UnitConverter.convertBig("power", BigDecimal.ONE, "hp", "w"))
        assertDecimalEquals("1000", UnitConverter.convertBig("power", BigDecimal.ONE, "kw", "w"))
        assertDecimalEquals("1000000", UnitConverter.convertBig("power", BigDecimal.ONE, "mw", "w"))
        assertDecimalEquals("0.29307107", UnitConverter.convertBig("power", BigDecimal.ONE, "btuh", "w"))
        val psToHp = UnitConverter.convert("power", 1.0, "ps", "hp")
        assertTrue(psToHp in 0.98..0.99)
        assertFalse(psToHp == 1.0)
        assertEquals(
            745.69987158227022 / 735.49875,
            UnitConverter.convert("power", 1.0, "hp", "ps"),
            1e-12,
        )
    }

    @Test
    fun unknownCategoryOrUnitThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBig("nope", BigDecimal.ONE, "m", "km")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBig("length", BigDecimal.ONE, "nope", "km")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBig("length", BigDecimal.ONE, "m", "nope")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convert("length", Double.NaN, "m", "km")
        }
    }

    @Test
    fun formatDecimalStripsZerosAndChoosesNotation() {
        assertEquals("1.23", UnitConverter.formatDecimal(BigDecimal("1.230000")))
        assertEquals("0", UnitConverter.formatDecimal(BigDecimal("0.000")))
        assertEquals("0", UnitConverter.formatDecimal(BigDecimal("-0.000")))
        assertEquals("100", UnitConverter.formatDecimal(BigDecimal("100.00")))
        assertEquals("-12.5", UnitConverter.formatDecimal(BigDecimal("-12.5000")))
        assertEquals("0.000001", UnitConverter.formatDecimal(BigDecimal("0.000001")))
        assertEquals("0.00000123", UnitConverter.formatDecimal(BigDecimal("0.0000012300")))
        assertEquals("1.23E-8", UnitConverter.formatDecimal(BigDecimal("1.23E-8")))
        assertEquals("1.234E+12", UnitConverter.formatDecimal(BigDecimal("1.234E+12")))
        assertEquals("1.23", UnitConverter.formatDecimal(BigDecimal("1.23456"), maxScale = 2))
        assertEquals("1.24", UnitConverter.formatDecimal(BigDecimal("1.235"), maxScale = 2))
    }

    @Test
    fun convertBaseHandlesHugeIntegersAndPrefixes() {
        val bigHex = "FFFFFFFFFFFFFFFFFFFFFFFF"
        val bigDec = "79228162514264337593543950335"
        assertTrue(java.math.BigInteger(bigDec).compareTo(java.math.BigInteger.valueOf(Long.MAX_VALUE)) > 0)
        assertEquals(bigDec, UnitConverter.convertBase(bigHex, 16, 10))
        assertEquals(bigHex, UnitConverter.convertBase(bigDec, 10, 16))
        assertEquals("255", UnitConverter.convertBase("0xFF", 16, 10))
        assertEquals("10", UnitConverter.convertBase("0b1010", 2, 10))
        assertEquals("15", UnitConverter.convertBase("0o17", 8, 10))
        assertEquals("65535", UnitConverter.convertBase(" FF_FF ", 16, 10))
        assertEquals("AA", UnitConverter.convertBase("1010 1010", 2, 16))
        assertEquals("-255", UnitConverter.convertBase("-FF", 16, 10))
        assertEquals("-16", UnitConverter.convertBase("-0x10", 16, 10))
        assertEquals("DEADBEEF", UnitConverter.convertBase("deadbeef", 16, 16))
        assertEquals("42", UnitConverter.convertBase("101010", 2, 10))
        assertEquals("2A", UnitConverter.convertBase("42", 10, 16))
    }

    @Test
    fun convertBaseRoundTripsBeyondLongMaxValue() {
        val twoPow100 = "1267650600228229401496703205376"
        val hex = UnitConverter.convertBase(twoPow100, 10, 16)
        assertEquals("1" + "0".repeat(25), hex)
        assertEquals(twoPow100, UnitConverter.convertBase(hex, 16, 10))
        val binary = UnitConverter.convertBase(twoPow100, 10, 2)
        assertEquals("1" + "0".repeat(100), binary)
        assertEquals(twoPow100, UnitConverter.convertBase(binary, 2, 10))
        val octal = UnitConverter.convertBase(twoPow100, 10, 8)
        assertEquals(twoPow100, UnitConverter.convertBase(octal, 8, 10))
    }

    @Test
    fun convertBaseToAllUsesLinkedOrder() {
        val result = UnitConverter.convertBaseToAll("255", 10)
        assertEquals(listOf(2, 8, 10, 16), result.keys.toList())
        assertEquals("11111111", result[2])
        assertEquals("377", result[8])
        assertEquals("255", result[10])
        assertEquals("FF", result[16])
        val fromHex = UnitConverter.convertBaseToAll("ff", 16)
        assertEquals(listOf(2, 8, 10, 16), fromHex.keys.toList())
        assertEquals("11111111", fromHex[2])
        assertEquals("377", fromHex[8])
        assertEquals("255", fromHex[10])
        assertEquals("FF", fromHex[16])
    }

    @Test
    fun convertBaseRejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("12G", 16, 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("102", 2, 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("   ", 10, 16)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("0x", 16, 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("10", 1, 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBase("10", 10, 37)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.convertBaseToAll("10", 0)
        }
    }

    @Test
    fun timestampSecondsAndMillisConvertToSameInstant() {
        val expected = Instant.ofEpochSecond(1700000000L)
        assertEquals(expected, UnitConverter.timestampToInstant("1700000000"))
        assertEquals(expected, UnitConverter.timestampToInstant("1700000000000"))
        assertEquals(expected, UnitConverter.timestampToInstant("1700000000", UnitConverter.TimestampUnitMode.SECONDS))
        assertEquals(expected, UnitConverter.timestampToInstant("1700000000000", UnitConverter.TimestampUnitMode.MILLIS))
        assertEquals(1700000000L, UnitConverter.timestampToInstant("1700000000").epochSecond)
        assertEquals("2023-11-14 22:13:20", UnitConverter.formatDateTime(expected, ZoneOffset.UTC))
        assertEquals("2023-11-14T22:13:20Z", UnitConverter.formatIso(expected, ZoneOffset.UTC))
        assertEquals(
            "2023-11-15T06:13:20+08:00",
            UnitConverter.formatIso(expected, ZoneId.of("Asia/Shanghai")),
        )
        assertEquals("1700000000", UnitConverter.formatEpochSeconds(expected))
        assertEquals("1700000000000", UnitConverter.formatEpochMillis(expected))
    }

    @Test
    fun timestampAutoThresholdAndNegativeValues() {
        assertEquals(
            Instant.ofEpochSecond(9999999999L),
            UnitConverter.timestampToInstant("9999999999"),
        )
        assertEquals(
            Instant.ofEpochMilli(10000000000L),
            UnitConverter.timestampToInstant("10000000000"),
        )
        assertEquals(
            Instant.ofEpochSecond(-1L),
            UnitConverter.timestampToInstant("-1"),
        )
        assertEquals(
            "1969-12-31 23:59:59",
            UnitConverter.formatDateTime(UnitConverter.timestampToInstant("-1"), ZoneOffset.UTC),
        )
        assertEquals(
            Instant.ofEpochMilli(-1000L),
            UnitConverter.timestampToInstant("-1000", UnitConverter.TimestampUnitMode.MILLIS),
        )
        assertEquals(
            Instant.ofEpochSecond(1000L),
            UnitConverter.timestampToInstant(" 1000 ", UnitConverter.TimestampUnitMode.SECONDS),
        )
    }

    @Test
    fun timestampRejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("abc")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("12.5")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("-")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("+100")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.timestampToInstant("99999999999999999999999999")
        }
    }

    @Test
    fun dateTimeToInstantSupportsAllListedFormats() {
        val expected = Instant.parse("2023-11-14T22:13:20Z")
        assertEquals(expected, UnitConverter.dateTimeToInstant("2023-11-14 22:13:20", ZoneOffset.UTC))
        assertEquals(expected, UnitConverter.dateTimeToInstant("2023/11/14 22:13:20", ZoneOffset.UTC))
        assertEquals(expected, UnitConverter.dateTimeToInstant("2023-11-14T22:13:20", ZoneOffset.UTC))
        assertEquals(expected, UnitConverter.dateTimeToInstant("2023-11-14T22:13:20Z", ZoneOffset.UTC))
        assertEquals(expected, UnitConverter.dateTimeToInstant("2023-11-15T06:13:20+08:00", ZoneOffset.UTC))
        assertEquals(
            Instant.parse("2023-11-14T22:13:00Z"),
            UnitConverter.dateTimeToInstant("2023-11-14 22:13", ZoneOffset.UTC),
        )
        assertEquals(
            Instant.parse("2023-11-14T22:13:00Z"),
            UnitConverter.dateTimeToInstant("2023/11/14 22:13", ZoneOffset.UTC),
        )
        assertEquals(
            Instant.parse("2023-11-14T00:00:00Z"),
            UnitConverter.dateTimeToInstant("2023-11-14", ZoneOffset.UTC),
        )
        assertEquals(
            Instant.parse("2023-11-13T16:00:00Z"),
            UnitConverter.dateTimeToInstant("2023/11/14", ZoneId.of("Asia/Shanghai")),
        )
    }

    @Test
    fun dateTimeToInstantRoundTripsFormattedValues() {
        val instant = Instant.parse("2023-11-14T22:13:20Z")
        val shanghai = ZoneId.of("Asia/Shanghai")
        val formatted = UnitConverter.formatDateTime(instant, shanghai)
        assertEquals("2023-11-15 06:13:20", formatted)
        assertEquals(instant, UnitConverter.dateTimeToInstant(formatted, shanghai))
        val newYork = ZoneId.of("America/New_York")
        val nyFormatted = UnitConverter.formatDateTime(instant, newYork)
        assertEquals("2023-11-14 17:13:20", nyFormatted)
        assertEquals(instant, UnitConverter.dateTimeToInstant(nyFormatted, newYork))
        val iso = UnitConverter.formatIso(instant, shanghai)
        assertEquals(instant, UnitConverter.dateTimeToInstant(iso, ZoneOffset.UTC))
    }

    @Test
    fun dateTimeToInstantRejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.dateTimeToInstant("", ZoneOffset.UTC)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.dateTimeToInstant("not-a-date", ZoneOffset.UTC)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.dateTimeToInstant("2023-13-01", ZoneOffset.UTC)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnitConverter.dateTimeToInstant("2023-02-30", ZoneOffset.UTC)
        }
    }
}
