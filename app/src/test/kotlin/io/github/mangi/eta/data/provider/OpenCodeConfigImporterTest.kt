package io.github.mangi.eta.data.provider

import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ReasoningEffort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenCodeConfigImporterTest {
    @Test
    fun importsOpenCodeOpenAiProviderAndModelLimits() {
        val result = OpenCodeConfigImporter.parse(
            """
            {
              "provider": {
                "openai": {
                  "options": {
                    "baseURL": "https://sub.omniai.cc/v1",
                    "apiKey": ""
                  },
                  "models": {
                    "gpt-6": {
                      "name": "GPT-6 (Astra)",
                      "limit": { "context": 1050000, "output": 128000 },
                      "options": { "store": false },
                      "variants": {
                        "low": {}, "medium": {}, "high": {}, "xhigh": {}, "max": {}
                      }
                    }
                  }
                }
              },
              "agent": {
                "build": { "options": { "store": false } },
                "plan": { "options": { "store": false } }
              },
              "\$schema": "https://opencode.ai/config.json"
            }
            """.trimIndent(),
        )

        val provider = result.provider
        assertEquals("https://sub.omniai.cc/v1", provider.baseUrl)
        assertEquals(OpenAiEndpointMode.RESPONSES, provider.endpointMode)
        assertEquals(1, provider.models.size)
        assertEquals("gpt-6", provider.models.single().modelId)
        assertEquals("GPT-6 (Astra)", provider.models.single().displayName)
        assertEquals(1_050_000, provider.models.single().contextWindow)
        assertEquals(128_000, provider.models.single().maxOutputTokens)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH,
                ReasoningEffort.XHIGH, ReasoningEffort.MAX),
            provider.models.single().reasoningCapabilities?.supportedEfforts,
        )
        assertTrue(result.warnings.any { "API Key" in it })
        assertTrue(result.warnings.any { "agent.build" in it })
    }

    @Test
    fun allowsExplicitChatCompletionsOverride() {
        val result = OpenCodeConfigImporter.parse(
            """
            {
              "provider": {
                "openai": {
                  "options": { "baseURL": "https://example.com/v1" },
                  "models": { "m": { "name": "Model" } }
                }
              }
            }
            """.trimIndent(),
            endpointMode = OpenAiEndpointMode.CHAT_COMPLETIONS,
        )
        assertEquals(OpenAiEndpointMode.CHAT_COMPLETIONS, result.provider.endpointMode)
    }

    @Test
    fun importsEveryConfiguredModelInStableOrder() {
        val result = OpenCodeConfigImporter.parse(
            """
            {
              "provider": {
                "openai": {
                  "options": { "baseURL": "https://example.com/v1" },
                  "models": {
                    "first": { "name": "First", "limit": { "context": 1000, "output": 100 } },
                    "second": { "name": "Second", "limit": { "context": 2000, "output": 200 } }
                  }
                }
              }
            }
            """.trimIndent(),
        )
        assertEquals(listOf("first", "second"), result.provider.models.map { it.modelId })
        assertEquals(listOf(0, 1), result.provider.models.map { it.sortOrder })
    }
}
