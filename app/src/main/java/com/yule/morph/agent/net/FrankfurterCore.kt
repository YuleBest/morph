package com.yule.morph.agent.net

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

enum class FxFormat(val mime: String) {
    JSON("application/json"),
    CSV("text/csv"),
    NDJSON("application/x-ndjson")
}

data class FxProviderPoint(
    val key: String,
    val date: String,
    val rate: String,
    val excluded: Boolean = false
)

data class FxRow(
    val date: String,
    val base: String,
    val quote: String,
    val rate: String,
    val providers: List<FxProviderPoint> = emptyList()
)

data class FxCurrency(
    val code: String,
    val name: String,
    val symbol: String = "",
    val type: String = "currency",
    val startDate: String = "",
    val endDate: String = "",
    val providers: List<String> = emptyList()
)

data class FxProvider(
    val key: String,
    val name: String,
    val countryCode: String = "",
    val pivotCurrency: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val frequency: String = "",
    val rateType: String = "",
    val currencies: List<String> = emptyList(),
    val datasetKeys: List<String> = emptyList()
)

/** Full parameter set supported by Frankfurter v2 /rates endpoints. */
data class FxRatesRequest(
    val base: String = "CNY",
    val quotes: List<String> = emptyList(),
    val date: String = "",
    val from: String = "",
    val to: String = "",
    val group: String = "",
    val providers: String = "",
    val expandProviders: Boolean = false,
    val providerRoute: String = ""
)

/** Gateway abstraction: tool and tests only see URL + format -> body text (no OkHttp dependency). */
interface FrankfurterGateway {
    suspend fun getBody(url: String, format: FxFormat = FxFormat.JSON): String
}

class FrankfurterApiException(val statusCode: Int?, override val message: String) : Exception(message)

object FxQueryPlanner {
    const val API_ORIGIN = "https://api.frankfurter.dev"

    private fun enc(v: String): String = URLEncoder.encode(v, Charsets.UTF_8)

    fun cleanCode(raw: String): String = raw.trim().uppercase().filter { it.isLetterOrDigit() || it == '_' }

    fun validateDate(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return try {
            LocalDate.parse(t, DateTimeFormatter.ISO_LOCAL_DATE).toString()
        } catch (e: Exception) {
            throw IllegalArgumentException("日期格式不正确：「$t」，请使用 YYYY-MM-DD（例如 2024-05-15）")
        }
    }

    private fun queryString(pairs: List<Pair<String, String>>): String {
        val filtered = pairs.filter { it.second.isNotBlank() }
        if (filtered.isEmpty()) return ""
        return "?" + filtered.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
    }

    fun ratesUrl(req: FxRatesRequest, format: FxFormat = FxFormat.JSON): String {
        val pr = req.providerRoute.trim()
        val basePath = if (pr.isNotEmpty()) "/v2/providers/${enc(pr)}/rates" else "/v2/rates"
        val csvSuffix = if (format == FxFormat.CSV) ".csv" else ""
        val groupClean = req.group.trim().lowercase().let { if (it == "week" || it == "month") it else "" }
        val qs = queryString(
            listOf(
                "base" to req.base.trim().uppercase(),
                "quotes" to req.quotes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct().joinToString(","),
                "date" to req.date.trim(),
                "from" to req.from.trim(),
                "to" to req.to.trim(),
                "group" to groupClean,
                "providers" to req.providers.trim(),
                "expand" to if (req.expandProviders) "providers" else ""
            )
        )
        return API_ORIGIN + basePath + csvSuffix + qs
    }

    fun singleRateUrl(
        base: String,
        quote: String,
        date: String = "",
        providers: String = "",
        providerRoute: String = ""
    ): String {
        val pr = providerRoute.trim()
        val path = if (pr.isNotEmpty()) {
            "/v2/providers/${enc(pr)}/rate/${enc(base.trim().uppercase())}/${enc(quote.trim().uppercase())}"
        } else {
            "/v2/rate/${enc(base.trim().uppercase())}/${enc(quote.trim().uppercase())}"
        }
        return API_ORIGIN + path + queryString(listOf("date" to date.trim(), "providers" to providers.trim()))
    }

    fun currenciesUrl(scopeAll: Boolean = false): String =
        API_ORIGIN + "/v2/currencies" + queryString(listOf("scope" to if (scopeAll) "all" else ""))

    fun currencyUrl(code: String): String = "$API_ORIGIN/v2/currency/${enc(code.trim().uppercase())}"
    fun providersUrl(): String = "$API_ORIGIN/v2/providers"
    fun providerUrl(key: String): String = "$API_ORIGIN/v2/providers/${enc(key.trim())}"
}

object FrankfurterParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun parseRow(o: JsonObject): FxRow {
        val rate = (o["rate"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val provs = (o["providers"] as? JsonArray).orEmpty().mapNotNull { el ->
            val po = el as? JsonObject ?: return@mapNotNull null
            FxProviderPoint(
                key = po.str("key"),
                date = po.str("date"),
                rate = (po["rate"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                excluded = po["excluded"]?.let { (it as? JsonPrimitive)?.booleanOrNull } == true
            )
        }
        return FxRow(
            date = o.str("date"),
            base = o.str("base"),
            quote = o.str("quote"),
            rate = rate,
            providers = provs
        )
    }

    fun parseRatesJson(body: String): List<FxRow> {
        val el = json.parseToJsonElement(body.trim())
        return when (el) {
            is JsonArray -> el.mapNotNull { it as? JsonObject }.map(::parseRow)
            is JsonObject -> {
                val errMsg = el.str("message")
                if (errMsg.isNotEmpty() && el["rate"] == null) throw IllegalArgumentException(errMsg)
                listOf(parseRow(el))
            }
            else -> throw IllegalArgumentException("无法识别的汇率响应格式")
        }
    }

    fun parseRatesNdjson(body: String): List<FxRow> =
        body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.flatMap { parseRatesJson(it) }.toList()

    private fun csvFields(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> { out.add(sb.toString()); sb.setLength(0) }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    fun parseRatesCsv(body: String): List<FxRow> {
        val lines = body.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.size < 2) return emptyList()
        val header = csvFields(lines.first()).map { it.trim() }
        val di = header.indexOf("date").coerceAtLeast(0)
        val bi = header.indexOf("base").coerceAtLeast(1)
        val qi = header.indexOf("quote").coerceAtLeast(2)
        val ri = header.indexOf("rate").coerceAtLeast(3)
        return lines.drop(1).mapNotNull { line ->
            val cols = csvFields(line)
            if (cols.size <= ri) null else FxRow(cols[di], cols[bi], cols[qi], cols[ri])
        }
    }

    fun parseRates(body: String, format: FxFormat): List<FxRow> = when (format) {
        FxFormat.JSON -> parseRatesJson(body)
        FxFormat.NDJSON -> parseRatesNdjson(body)
        FxFormat.CSV -> parseRatesCsv(body)
    }

    private fun parseCurrencyObj(o: JsonObject): FxCurrency = FxCurrency(
        code = o.str("iso_code"),
        name = o.str("name"),
        symbol = o.str("symbol"),
        type = o.str("type").ifBlank { "currency" },
        startDate = o.str("start_date"),
        endDate = o.str("end_date"),
        providers = (o["providers"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    )

    fun parseCurrenciesJson(body: String): List<FxCurrency> {
        val arr = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { it as? JsonObject }.map(::parseCurrencyObj)
    }

    fun parseCurrencyDetailJson(body: String): FxCurrency {
        val obj = json.parseToJsonElement(body) as? JsonObject ?: throw IllegalArgumentException("币种详情格式错误")
        return parseCurrencyObj(obj)
    }

    private fun parseProviderObj(o: JsonObject): FxProvider = FxProvider(
        key = o.str("key"),
        name = o.str("name"),
        countryCode = o.str("country_code"),
        pivotCurrency = o.str("pivot_currency"),
        startDate = o.str("start_date"),
        endDate = o.str("end_date"),
        frequency = o.str("frequency"),
        rateType = o.str("rate_type"),
        currencies = (o["currencies"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        datasetKeys = (o["datasets"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("key") }
    )

    fun parseProvidersJson(body: String): List<FxProvider> {
        val arr = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { it as? JsonObject }.map(::parseProviderObj)
    }

    fun parseProviderDetailJson(body: String): FxProvider {
        val obj = json.parseToJsonElement(body) as? JsonObject ?: throw IllegalArgumentException("来源详情格式错误")
        return parseProviderObj(obj)
    }
}

/** BigDecimal conversion + series stats so neither UI nor model needs mental arithmetic. */
object FxCalculator {
    fun multiply(amount: BigDecimal, rate: BigDecimal): String =
        amount.multiply(rate).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    data class QuoteStats(
        val quote: String,
        val count: Int,
        val firstDate: String,
        val firstRate: String,
        val lastDate: String,
        val lastRate: String,
        val minRate: String,
        val maxRate: String,
        val changePercent: String?
    )

    fun summarize(rows: List<FxRow>): List<QuoteStats> =
        rows.groupBy { it.quote }.map { (quote, list) ->
            val sorted = list.sortedBy { it.date }
            val rates = sorted.mapNotNull { r -> r.rate.toBigDecimalOrNull() }
            val first = rates.firstOrNull()
            val last = rates.lastOrNull()
            val min = rates.minOrNull()
            val max = rates.maxOrNull()
            val changePct = if (first != null && last != null && first.compareTo(BigDecimal.ZERO) != 0) {
                last.subtract(first).divide(first, 8, RoundingMode.HALF_UP)
                    .multiply(BigDecimal(100)).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            } else null
            QuoteStats(
                quote = quote,
                count = list.size,
                firstDate = sorted.firstOrNull()?.date.orEmpty(),
                firstRate = first?.stripTrailingZeros()?.toPlainString().orEmpty(),
                lastDate = sorted.lastOrNull()?.date.orEmpty(),
                lastRate = last?.stripTrailingZeros()?.toPlainString().orEmpty(),
                minRate = min?.stripTrailingZeros()?.toPlainString().orEmpty(),
                maxRate = max?.stripTrailingZeros()?.toPlainString().orEmpty(),
                changePercent = changePct
            )
        }
}
