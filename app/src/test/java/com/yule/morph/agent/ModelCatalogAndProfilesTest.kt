package com.yule.morph.agent

import com.yule.morph.agent.data.AiProfileCodec
import com.yule.morph.agent.data.ModelCandidate
import com.yule.morph.agent.data.ProviderProfile
import com.yule.morph.agent.provider.FetchedModel
import com.yule.morph.agent.provider.ModelCatalogParser
import com.yule.morph.agent.provider.ProviderUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogAndProfilesTest {
    @Test
    fun parsesGatewayRichModelsResponse() {
        val body = """
            {"object":"list","data":[
              {"id":"group/kimi","display_name":"Kimi","context_length":1000000,"context_window":1000000,
               "max_output_tokens":128000,"reasoning":true,
               "reasoning_levels":["low","medium","high","xhigh"],
               "supported_reasoning_levels":[{"effort":"low"},{"effort":"high"}],
               "supported_parameters":["tools","reasoning"]},
              {"id":"plain-model","context_window":32768}
            ]}
        """.trimIndent()
        val list = ModelCatalogParser.parseModelsList(body)
        assertEquals(2, list.size)
        val first = list[0]
        assertEquals("group/kimi", first.id)
        assertEquals("Kimi", first.displayName)
        assertEquals(1_000_000, first.contextWindow)
        assertEquals(128_000, first.maxOutputTokens)
        assertTrue(first.reasoning)
        assertEquals(listOf("low", "medium", "high", "xhigh"), first.reasoningEfforts)
        assertEquals(32_768, list[1].contextWindow)
        assertTrue(!list[1].reasoning)
    }

    @Test
    fun parsesOpenRouterShapeAndModelsDevAndMerges() {
        val or = """
            {"data":[{"id":"deepseek/deepseek-chat","context_length":64000,
              "top_provider":{"max_completion_tokens":8192},
              "supported_parameters":["tools","reasoning_effort"]}]}
        """.trimIndent()
        val orList = ModelCatalogParser.parseModelsList(or)
        assertEquals(64_000, orList[0].contextWindow)
        assertEquals(8_192, orList[0].maxOutputTokens)
        assertTrue(orList[0].reasoningEfforts.isNotEmpty())

        val md = """
            {"deepseek":{"id":"deepseek","models":{
              "deepseek-chat":{"id":"deepseek-chat","name":"DeepSeek Chat","reasoning":true,
                "limit":{"context":128000,"output":32768},
                "reasoning_options":[{"type":"effort","values":["low","high"]},{"type":"toggle"}]}
            }}}
        """.trimIndent()
        val mdMap = ModelCatalogParser.parseModelsDevCatalog(md, listOf("deepseek"))
        val enriched = ModelCatalogParser.enrich(FetchedModel("deepseek/deepseek-chat"), ModelCatalogParser.metadataFor("deepseek/deepseek-chat", mdMap))
        // Bare suffix match finds deepseek-chat from models.dev without overwriting non-zero fields.
        assertEquals(64_000, enriched.contextWindow)
        assertEquals(8_192, enriched.maxOutputTokens)

        val onlyId = ModelCatalogParser.enrich(FetchedModel("deepseek-chat"), ModelCatalogParser.metadataFor("deepseek-chat", mdMap))
        assertEquals(128_000, onlyId.contextWindow)
        assertEquals(listOf("low", "high"), onlyId.reasoningEfforts)
    }

    @Test
    fun normalizesModelsUrl() {
        assertEquals("https://ai-api.yule.best/v1/models", ProviderUrls.normalizeModelsUrl("https://ai-api.yule.best/v1/"))
        assertEquals("https://ai-api.yule.best/models", ProviderUrls.normalizeModelsUrl("https://ai-api.yule.best"))
        assertEquals("https://x.test/v1/models", ProviderUrls.normalizeModelsUrl("https://x.test/v1/chat/completions"))
        assertEquals("https://x.test/models", ProviderUrls.normalizeModelsUrl("https://x.test/models/"))
    }

    @Test
    fun profileCodecRoundTripAndModelSwitchMetadata() {
        val c1 = ModelCandidate("m1", "M1", contextWindow = 32000, maxOutputTokens = 4096, reasoning = true, reasoningEfforts = listOf("low", "high"))
        val p = ProviderProfile("p1", "custom", "我的", "https://a.b/v1", "old", candidates = listOf(c1))
        val decoded = AiProfileCodec.decodeProfiles(AiProfileCodec.encodeProfiles(listOf(p)))!!
        assertEquals(p, decoded[0])

        val switched = AiProfileCodec.withSelectedModel(p, "m1")
        assertEquals(32_000, switched.contextWindow)
        assertEquals(4_096, switched.maxOutputTokens)
        assertEquals("low", switched.reasoningEffort)
    }
}
