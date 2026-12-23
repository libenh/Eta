package io.github.mangi.eta.data.provider

import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ModelSource
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Imports the public OpenCode JSON shape into Eta's existing OpenAI-compatible provider model.
 *
 * OpenCode's "openai" provider conventionally uses the OpenAI SDK's Responses API.
 * The caller may override the protocol after import if the upstream gateway only supports
 * Chat Completions. The config's /v1 suffix alone is not used to infer a protocol.
 */
internal object OpenCodeConfigImporter {
    data class ImportResult(
        val provider: OpenAiCompatibleProviderSetting,
        val warnings: List<String>,
    )

    fun parse(
        source: String,
        apiKeyOverride: String? = null,
        endpointMode: String = OpenAiEndpointMode.RESPONSES,
    ): ImportResult {
        val root = Json.parseToJsonElement(source).jsonObject
        val providerRoot = root["provider"]?.jsonObject
            ?: error("缺少 provider 配置")
        val openAi = providerRoot["openai"]?.jsonObject
            ?: error("找不到 provider.openai")
        val options = openAi["options"]?.jsonObject ?: JsonObject(emptyMap())
        val baseUrl = options.string("baseURL").orEmpty().trim().trimEnd('/')
        require(baseUrl.startsWith("https://") || baseUrl.startsWith("http://")) {
            "options.baseURL 必须是有效的 HTTP(S) 地址"
        }
        val apiKey = apiKeyOverride ?: options.string("apiKey").orEmpty()
        val modelsObject = openAi["models"]?.jsonObject ?: error("缺少 provider.openai.models")
        require(modelsObject.isNotEmpty()) { "模型列表为空" }

        val warnings = mutableListOf<String>()
        val models = modelsObject.map { (modelId, value) ->
            val config = value.jsonObject
            val limit = config["limit"]?.jsonObject
            val variants = config["variants"]?.jsonObject
            val efforts = variants?.keys.orEmpty()
                .mapNotNull(ReasoningEffort::fromWireValue)
                .distinct()
            val context = limit?.int("context")
            val output = limit?.int("output")
            if (context == null || output == null) {
                warnings += "$modelId 未提供完整 limit.context / limit.output"
            }
            Model(
                id = UUID.randomUUID().toString(),
                modelId = modelId,
                displayName = config.string("name")?.takeIf(String::isNotBlank) ?: modelId,
                isEnabled = true,
                sortOrder = modelsObject.keys.indexOf(modelId),
                contextWindow = context,
                maxOutputTokens = output,
                toolCall = true,
                reasoning = efforts.isNotEmpty(),
                reasoningCapabilities = efforts.takeIf(List<ReasoningEffort>::isNotEmpty)?.let {
                    ModelReasoningCapabilities(
                        supportedEfforts = it,
                        defaultEffort = it.firstOrNull { effort -> effort == ReasoningEffort.MEDIUM }
                            ?: it.firstOrNull(),
                        defaultEnabled = true,
                        canDisable = ReasoningEffort.OFF in it,
                    )
                },
                source = ModelSource.MANUAL,
            )
        }

        if (apiKey.isBlank()) warnings += "配置中没有 API Key；保存 Provider 后需要填写密钥"
        if (root["agent"] != null) {
            warnings += "agent.build / agent.plan 属于 OpenCode Agent 配置，未导入 Eta 的 Agent 运行策略"
        }
        if (options["headers"] != null) {
            warnings += "检测到自定义 headers；请在 Eta Provider 的请求头设置中单独配置"
        }

        return ImportResult(
            provider = OpenAiCompatibleProviderSetting(
                id = UUID.randomUUID().toString(),
                name = "OpenCode · OpenAI",
                baseUrl = baseUrl,
                sourceType = ProviderSourceTypes.CUSTOM,
                apiKey = apiKey,
                models = models,
                endpointMode = endpointMode,
            ),
            warnings = warnings,
        )
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.content

    private fun JsonObject.int(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull
}
