package com.yule.morph.agent

import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.net.FxCalculator
import com.yule.morph.agent.net.FxFormat
import com.yule.morph.agent.net.FxQueryPlanner
import com.yule.morph.agent.net.FxRatesRequest
import com.yule.morph.agent.net.FrankfurterGateway
import com.yule.morph.agent.net.FrankfurterParser
import com.yule.morph.agent.tools.ExchangeRateTool
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrankfurterExchangeTest {
    private val json = Json { ignoreUnknownKeys = true }

    private object NoopEnv : AgentToolEnv {
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult("{}", humanSummary, emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("{}", "")
    }

    private class FakeGateway(private val bodies: Map<String, String>) : FrankfurterGateway {
        val requestedUrls = mutableListOf<Pair<String, FxFormat>>()
        override suspend fun getBody(url: String, format: FxFormat): String {
            requestedUrls.add(url to format)
            return bodies[url] ?: bodies.values.firstOrNull()
                ?: throw IllegalStateException("No fake body for $url")
        }
    }

    @Test
    fun urlBuildersCoverAllFrankfurterParamsAndRoutes() {
        val req = FxRatesRequest(
            base = "USD", quotes = listOf("CNY", "EUR"), date = "", from = "2026-01-01", to = "2026-06-01",
            group = "month", providers = "ECB", expandProviders = true, providerRoute = ""
        )
        val url = FxQueryPlanner.ratesUrl(req)
        assertTrue(url.startsWith("https://api.frankfurter.dev/v2/rates?"))
        assertTrue(url.contains("base=USD"))
        assertTrue(url.contains("quotes=CNY%2CEUR") || url.contains("quotes=CNY,EUR"))
        assertTrue(url.contains("from=2026-01-01") && url.contains("to=2026-06-01"))
        assertTrue(url.contains("group=month") && url.contains("providers=ECB") && url.contains("expand=providers"))

        val providerRouteCsv = FxQueryPlanner.ratesUrl(req.copy(providerRoute = "ECB"), FxFormat.CSV)
        assertTrue(providerRouteCsv.startsWith("https://api.frankfurter.dev/v2/providers/ECB/rates.csv"))
        assertEquals("https://api.frankfurter.dev/v2/rate/USD/CNY?date=2024-05-15", FxQueryPlanner.singleRateUrl("usd", "cny", "2024-05-15"))
        assertEquals("https://api.frankfurter.dev/v2/currencies?scope=all", FxQueryPlanner.currenciesUrl(true))
        assertEquals("https://api.frankfurter.dev/v2/currency/EUR", FxQueryPlanner.currencyUrl("eur"))
        assertEquals("https://api.frankfurter.dev/v2/providers/ECB", FxQueryPlanner.providerUrl("ECB"))
    }

    @Test
    fun parsersHandleJsonSingleObjectNdjsonCsvAndCatalogs() {
        val rows = FrankfurterParser.parseRatesJson(
            """[{"date":"2024-05-15","base":"USD","quote":"CNY","rate":7.2,"providers":[{"key":"ECB","date":"2024-05-15","rate":7.21},{"key":"B","date":"2024-05-14","rate":7.19,"excluded":true}]}]"""
        )
        assertEquals(1, rows.size)
        assertEquals("7.2", rows[0].rate)
        assertEquals(2, rows[0].providers.size)
        assertTrue(rows[0].providers[1].excluded)

        val single = FrankfurterParser.parseRatesJson("""{"date":"2026-12-25","base":"USD","quote":"EUR","rate":0.93545}""")
        assertEquals(1, single.size)

        val nd = FrankfurterParser.parseRates(
            "{\"date\":\"2024-01-01\",\"base\":\"USD\",\"quote\":\"CNY\",\"rate\":7.1}\n{\"date\":\"2024-01-02\",\"base\":\"USD\",\"quote\":\"CNY\",\"rate\":7.3}\n",
            FxFormat.NDJSON
        )
        assertEquals(2, nd.size)
        assertEquals("7.3", FxCalculator.summarize(nd)[0].lastRate)
        assertEquals("2.8169", FxCalculator.summarize(nd)[0].changePercent)

        val csv = FrankfurterParser.parseRates("date,base,quote,rate\n2026-12-25,USD,CNY,6.6865\n", FxFormat.CSV)
        assertEquals("6.6865", csv[0].rate)

        val cur = FrankfurterParser.parseCurrenciesJson("""[{"iso_code":"XAU","name":"Gold","symbol":"XAU","type":"metal","start_date":"2000-01-01","end_date":"2026-12-25"}]""")
        assertEquals("metal", cur[0].type)
        val p = FrankfurterParser.parseProvidersJson("""[{"key":"ECB","name":"European Central Bank","pivot_currency":"EUR","frequency":"daily","currencies":["USD"],"datasets":[{"key":"ECB","default":true}]}]""")
        assertEquals(listOf("ECB"), p[0].datasetKeys)
    }

    @Test
    fun exchangeToolComputesAmountAndBlocksCleanlyWhenAgentNetworkDisabled() = runBlocking {
        val urlPrefix = "https://api.frankfurter.dev/v2/rates"
        val gw = FakeGateway(mapOf("body" to """[{"date":"2026-12-25","base":"USD","quote":"CNY","rate":7.123456},{"date":"2026-12-25","base":"USD","quote":"EUR","rate":0.93}]"""))
        val tool = ExchangeRateTool(gateway = gw, networkDisabledProvider = { false }, networkToolsVisibleProvider = { true })
        val out = json.parseToJsonElement(
            tool.execute(buildJsonObject {
                put("mode", "latest")
                put("base", "USD")
                put("amount", "100")
                put("quotes", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("CNY"), kotlinx.serialization.json.JsonPrimitive("EUR"))))
            }, NoopEnv).payloadJson
        ).jsonObject
        assertTrue(out["ok"]!!.jsonPrimitive.booleanOrNull == true)
        val rates = out["rates"]!!.jsonArray
        assertEquals("712.3456", rates[0].jsonObject["convertedAmount"]!!.jsonPrimitive.content)
        assertTrue(gw.requestedUrls.first().first.startsWith(urlPrefix))

        // 联网工具展示 OFF -> hidden error, zero HTTP requests
        val hiddenGw = FakeGateway(emptyMap())
        val hiddenTool = ExchangeRateTool(gateway = hiddenGw, networkDisabledProvider = { false }, networkToolsVisibleProvider = { false })
        val hOut = json.parseToJsonElement(hiddenTool.execute(buildJsonObject { put("mode", "latest") }, NoopEnv).payloadJson).jsonObject
        assertEquals("NETWORK_TOOLS_HIDDEN", hOut["code"]!!.jsonPrimitive.content)
        assertTrue(hiddenGw.requestedUrls.isEmpty())

        // Agent 联网开关 OFF -> tool is shown to Agent, but execution errors with NETWORK_DISABLED and no HTTP request
        val offGw = FakeGateway(emptyMap())
        val offTool = ExchangeRateTool(gateway = offGw, networkDisabledProvider = { true }, networkToolsVisibleProvider = { true })
        val offOut = json.parseToJsonElement(offTool.execute(buildJsonObject { put("mode", "latest") }, NoopEnv).payloadJson).jsonObject
        assertEquals(false, offOut["ok"]!!.jsonPrimitive.booleanOrNull)
        assertEquals("NETWORK_DISABLED", offOut["code"]!!.jsonPrimitive.content)
        assertTrue(offOut["message"]!!.jsonPrimitive.content.contains("提醒用户"))
        assertTrue(offGw.requestedUrls.isEmpty())
        assertTrue(tool.isNetworkTool && tool.name in com.yule.morph.agent.core.NETWORK_TOOL_NAMES)
    }

    @Test
    fun historicalRequiresDateAndSeriesSupportsNdjson() = runBlocking {
        val ndBody = "{\"date\":\"2024-01-01\",\"base\":\"USD\",\"quote\":\"CNY\",\"rate\":7.0}\n{\"date\":\"2024-01-08\",\"base\":\"USD\",\"quote\":\"CNY\",\"rate\":7.4}\n"
        val gw = FakeGateway(mapOf("b" to ndBody))
        val tool = ExchangeRateTool(gateway = gw, networkDisabledProvider = { false }, networkToolsVisibleProvider = { true })

        val missDate = json.parseToJsonElement(
            tool.execute(buildJsonObject { put("mode", "historical"); put("base", "USD") }, NoopEnv).payloadJson
        ).jsonObject
        assertEquals("DATE_REQUIRED", missDate["code"]!!.jsonPrimitive.content)

        val series = json.parseToJsonElement(
            tool.execute(buildJsonObject {
                put("mode", "series"); put("base", "USD"); put("group", "week")
                put("from", "2024-01-01"); put("to", "2024-01-10"); put("format", "ndjson")
            }, NoopEnv).payloadJson
        ).jsonObject
        assertEquals(true, series["ok"]!!.jsonPrimitive.booleanOrNull)
        assertEquals(2, series["totalRows"]!!.jsonPrimitive.content.toInt())
        val summary = series["quoteSummaries"]!!.jsonArray[0].jsonObject
        assertEquals("7.0", summary["minRate"]!!.jsonPrimitive.content)
        assertEquals("7.4", summary["maxRate"]!!.jsonPrimitive.content)
        assertEquals(FxFormat.NDJSON, gw.requestedUrls.last().second)
        assertFalse(gw.requestedUrls.last().first.contains("group=day"))
        assertTrue(gw.requestedUrls.last().first.contains("group=week"))
    }
}
