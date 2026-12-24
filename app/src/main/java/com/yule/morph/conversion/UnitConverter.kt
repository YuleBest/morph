package com.yule.morph.conversion

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

data class UnitItem(val id: String, val shortLabel: String, val fullName: String)

data class UnitCategory(val id: String, val label: String, val items: List<UnitItem>)

object UnitConverter {

    private val MC = MathContext(24, RoundingMode.HALF_UP)

    private data class UnitDef(
        val item: UnitItem,
        val num: BigDecimal,
        val den: BigDecimal = BigDecimal.ONE,
        val offsetBase: BigDecimal = BigDecimal.ZERO,
    )

    private data class CategoryDef(
        val category: UnitCategory,
        val units: List<UnitDef>,
    ) {
        fun findUnit(id: String): UnitDef {
            val exact = units.firstOrNull { it.item.id == id }
            if (exact != null) return exact
            return units.firstOrNull { it.item.id.equals(id, ignoreCase = true) }
                ?: throw IllegalArgumentException("未知的单位：$id")
        }
    }

    private fun dec(text: String): BigDecimal = BigDecimal(text)

    private fun unit(
        id: String,
        shortLabel: String,
        fullName: String,
        num: String,
        den: String = "1",
        offsetBase: String = "0",
    ): UnitDef = UnitDef(
        item = UnitItem(id, shortLabel, fullName),
        num = dec(num),
        den = dec(den),
        offsetBase = dec(offsetBase),
    )

    private fun category(id: String, label: String, units: List<UnitDef>): CategoryDef =
        CategoryDef(UnitCategory(id, label, units.map { it.item }), units)

    private val categoryDefs: List<CategoryDef> = listOf(
        category(
            "length", "长度",
            listOf(
                unit("mm", "mm", "毫米", "0.001"),
                unit("cm", "cm", "厘米", "0.01"),
                unit("m", "m", "米", "1"),
                unit("km", "km", "千米", "1000"),
                unit("um", "μm", "微米", "0.000001"),
                unit("in", "in", "英寸", "0.0254"),
                unit("ft", "ft", "英尺", "0.3048"),
                unit("yd", "yd", "码", "0.9144"),
                unit("mi", "mi", "英里", "1609.344"),
                unit("nmi", "nmi", "海里", "1852"),
                unit("chi", "尺", "市尺", "1", "3"),
            ),
        ),
        category(
            "area", "面积",
            listOf(
                unit("mm2", "mm²", "平方毫米", "0.000001"),
                unit("cm2", "cm²", "平方厘米", "0.0001"),
                unit("m2", "m²", "平方米", "1"),
                unit("km2", "km²", "平方千米", "1000000"),
                unit("mu", "亩", "亩", "2000", "3"),
                unit("ha", "ha", "公顷", "10000"),
                unit("acre", "acre", "英亩", "4046.8564224"),
                unit("in2", "in²", "平方英寸", "0.00064516"),
                unit("ft2", "ft²", "平方英尺", "0.09290304"),
                unit("yd2", "yd²", "平方码", "0.83612736"),
                unit("mi2", "mi²", "平方英里", "2589988.110336"),
            ),
        ),
        category(
            "volume", "体积",
            listOf(
                unit("ml", "mL", "毫升", "0.001"),
                unit("l", "L", "升", "1"),
                unit("m3", "m³", "立方米", "1000"),
                unit("in3", "in³", "立方英寸", "0.016387064"),
                unit("ft3", "ft³", "立方英尺", "28.316846592"),
                unit("floz", "fl oz", "美制液量盎司", "0.0295735295625"),
                unit("galus", "gal (US)", "美制加仑", "3.785411784"),
                unit("galuk", "gal (UK)", "英制加仑", "4.54609"),
                unit("tsp", "tsp", "茶匙", "0.00492892159375"),
                unit("tbsp", "tbsp", "汤匙", "0.01478676478125"),
            ),
        ),
        category(
            "weight", "重量",
            listOf(
                unit("mg", "mg", "毫克", "0.000001"),
                unit("g", "g", "克", "0.001"),
                unit("kg", "kg", "千克", "1"),
                unit("t", "t", "吨", "1000"),
                unit("jin", "斤", "市斤", "0.5"),
                unit("liang", "两", "市两", "0.05"),
                unit("lb", "lb", "磅", "0.45359237"),
                unit("oz", "oz", "盎司", "0.028349523125"),
                unit("ct", "ct", "克拉", "0.0002"),
            ),
        ),
        category(
            "temperature", "温度",
            listOf(
                // Base is Celsius: toBase = (value + offsetBase) * num / den
                unit("c", "°C", "摄氏度", "1", "1", "0"),
                unit("f", "°F", "华氏度", "5", "9", "-32"),
                unit("k", "K", "开尔文", "1", "1", "-273.15"),
            ),
        ),
        category(
            "speed", "速度",
            listOf(
                unit("ms", "m/s", "米/秒", "1"),
                unit("kmh", "km/h", "千米/时", "5", "18"),
                unit("kn", "kn", "节", "1852", "3600"),
                unit("mph", "mph", "英里/时", "0.44704"),
                unit("fts", "ft/s", "英尺/秒", "0.3048"),
                unit("mach", "Mach", "马赫", "343"),
            ),
        ),
        category(
            "pressure", "压强",
            listOf(
                unit("pa", "Pa", "帕斯卡", "1"),
                unit("hpa", "hPa", "百帕", "100"),
                unit("kpa", "kPa", "千帕", "1000"),
                unit("mpa", "MPa", "兆帕", "1000000"),
                unit("bar", "bar", "巴", "100000"),
                unit("mbar", "mbar", "毫巴", "100"),
                unit("atm", "atm", "标准大气压", "101325"),
                unit("mmhg", "mmHg", "毫米汞柱", "133.322387415"),
                unit("psi", "psi", "磅力/平方英寸", "6894.757293168361"),
                unit("kgcm2", "kgf/cm²", "千克力/平方厘米", "98066.5"),
            ),
        ),
        category(
            "power", "功率",
            listOf(
                unit("w", "W", "瓦", "1"),
                unit("kw", "kW", "千瓦", "1000"),
                unit("mw", "MW", "兆瓦", "1000000"),
                unit("ps", "PS", "公制马力", "735.49875"),
                unit("hp", "hp", "英制马力", "745.69987158227022"),
                unit("btuh", "BTU/h", "英热单位/时", "0.29307107"),
            ),
        ),
    )

    val standardCategories: List<UnitCategory> = categoryDefs.map { it.category }

    fun categoryById(id: String): UnitCategory? =
        categoryDefs.firstOrNull { it.category.id == id }?.category

    private fun categoryDefById(id: String): CategoryDef =
        categoryDefs.firstOrNull { it.category.id == id }
            ?: throw IllegalArgumentException("未知的单位类别：$id")

    fun convertBig(
        categoryId: String,
        value: BigDecimal,
        fromId: String,
        toId: String,
    ): BigDecimal {
        val cat = categoryDefById(categoryId)
        val from = cat.findUnit(fromId)
        val to = cat.findUnit(toId)
        if (from === to) return value
        val numerator = value.add(from.offsetBase)
            .multiply(from.num)
            .multiply(to.den)
        val denominator = from.den.multiply(to.num)
        return numerator.divide(denominator, MC).subtract(to.offsetBase)
    }

    fun convert(categoryId: String, value: Double, fromId: String, toId: String): Double {
        if (value.isNaN() || value.isInfinite()) {
            throw IllegalArgumentException("数值无效：$value")
        }
        return convertBig(categoryId, BigDecimal.valueOf(value), fromId, toId).toDouble()
    }

    fun formatDecimal(value: BigDecimal, maxScale: Int = 8): String {
        if (value.signum() == 0) return "0"
        val abs = value.abs()
        val lower = BigDecimal("0.000001")
        val upper = BigDecimal("1000000000000")
        if (abs >= lower && abs < upper) {
            val scale = maxScale.coerceAtLeast(0)
            val rounded = value.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros()
            if (rounded.signum() == 0) return "0"
            return rounded.toPlainString()
        }
        val precision = maxScale.coerceAtLeast(1)
        val rounded = value.round(MathContext(precision, RoundingMode.HALF_UP)).stripTrailingZeros()
        return rounded.toString()
    }

    fun convertBase(input: String, fromRadix: Int, toRadix: Int): String {
        requireRadix(fromRadix)
        requireRadix(toRadix)
        val parsed = parseBigInteger(input, fromRadix)
        return parsed.toString(toRadix).uppercase(Locale.ROOT)
    }

    fun convertBaseToAll(input: String, fromRadix: Int): Map<Int, String> {
        requireRadix(fromRadix)
        val parsed = parseBigInteger(input, fromRadix)
        val result = LinkedHashMap<Int, String>()
        for (radix in intArrayOf(2, 8, 10, 16)) {
            result[radix] = parsed.toString(radix).uppercase(Locale.ROOT)
        }
        return result
    }

    private fun requireRadix(radix: Int) {
        if (radix !in 2..36) {
            throw IllegalArgumentException("进制必须在 2 到 36 之间：$radix")
        }
    }

    private fun parseBigInteger(input: String, radix: Int): BigInteger {
        var text = input.trim()
        if (text.isEmpty()) throw IllegalArgumentException("输入不能为空")
        var negative = false
        if (text.startsWith("-")) {
            negative = true
            text = text.substring(1)
        } else if (text.startsWith("+")) {
            text = text.substring(1)
        }
        val prefix = when (radix) {
            16 -> "0x"
            2 -> "0b"
            8 -> "0o"
            else -> null
        }
        if (prefix != null && text.startsWith(prefix, ignoreCase = true)) {
            text = text.substring(2)
        }
        val cleaned = buildString {
            for (ch in text) {
                if (ch.isWhitespace() || ch == '_') continue
                append(ch)
            }
        }
        if (cleaned.isEmpty()) throw IllegalArgumentException("输入不能为空")
        for (ch in cleaned) {
            if (Character.digit(ch, radix) < 0) {
                throw IllegalArgumentException("无效的 ${radix} 进制字符：'$ch'")
            }
        }
        val magnitude = BigInteger(cleaned, radix)
        return if (negative) magnitude.negate() else magnitude
    }

    enum class TimestampUnitMode { AUTO, SECONDS, MILLIS }

    fun timestampToInstant(
        input: String,
        mode: TimestampUnitMode = TimestampUnitMode.AUTO,
    ): Instant {
        val text = input.trim()
        if (text.isEmpty()) throw IllegalArgumentException("时间戳不能为空")
        var digits = text
        val negative = digits.startsWith("-")
        if (negative) digits = digits.substring(1)
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) {
            throw IllegalArgumentException("无效的时间戳：$input")
        }
        val useMillis = when (mode) {
            TimestampUnitMode.AUTO -> digits.length >= 11
            TimestampUnitMode.SECONDS -> false
            TimestampUnitMode.MILLIS -> true
        }
        val magnitude = BigInteger(digits)
        val signed = if (negative) magnitude.negate() else magnitude
        return try {
            if (useMillis) {
                Instant.ofEpochMilli(signed.longValueExact())
            } else {
                Instant.ofEpochSecond(signed.longValueExact())
            }
        } catch (e: ArithmeticException) {
            throw IllegalArgumentException("时间戳超出支持范围：$input", e)
        } catch (e: DateTimeException) {
            throw IllegalArgumentException("时间戳超出支持范围：$input", e)
        }
    }

    fun formatEpochSeconds(instant: Instant): String = instant.epochSecond.toString()

    fun formatEpochMillis(instant: Instant): String = instant.toEpochMilli().toString()

    private val DATE_TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun formatDateTime(instant: Instant, zone: ZoneId): String =
        DATE_TIME_FORMATTER.withZone(zone).format(instant)

    fun formatIso(instant: Instant, zone: ZoneId): String =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(zone).format(instant)

    private val localDateTimeFormats: List<DateTimeFormatter> = listOf(
        "uuuu-MM-dd HH:mm:ss",
        "uuuu-MM-dd HH:mm",
        "uuuu/MM/dd HH:mm:ss",
        "uuuu/MM/dd HH:mm",
        "uuuu-MM-dd'T'HH:mm:ss",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT) }

    private val localDateFormats: List<DateTimeFormatter> = listOf(
        "uuuu-MM-dd",
        "uuuu/MM/dd",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT) }

    fun dateTimeToInstant(text: String, zone: ZoneId): Instant {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("日期时间不能为空")
        try {
            return OffsetDateTime.parse(trimmed, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
        } catch (e: Exception) {
            // fall through to other formats
        }
        try {
            return Instant.parse(trimmed)
        } catch (e: Exception) {
            // fall through to local formats
        }
        for (formatter in localDateTimeFormats) {
            try {
                return LocalDateTime.parse(trimmed, formatter).atZone(zone).toInstant()
            } catch (e: Exception) {
                // try next format
            }
        }
        for (formatter in localDateFormats) {
            try {
                return LocalDate.parse(trimmed, formatter).atStartOfDay(zone).toInstant()
            } catch (e: Exception) {
                // try next format
            }
        }
        throw IllegalArgumentException("无法解析日期时间：$text")
    }
}
