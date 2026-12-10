package com.example.echotranslate.remote

import android.util.Log
import com.example.echotranslate.data.ModelConfig
import com.example.echotranslate.data.TranslateLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URL

/** 通用 OpenAI 兼容 /chat/completions 文本翻译客户端（中、英、日互译）；Base URL / Model ID 自定义，API Key 可选。 */
class DeepSeekClient {

    /** 把 [text] 从 [source] 翻译到 [target]，返回译文。 */
    suspend fun translate(
        config: ModelConfig,
        source: TranslateLang,
        target: TranslateLang,
        text: String
    ): String = withContext(Dispatchers.IO) {
        val raw = postChat(
            config = config,
            messages = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("role", "system")
                        put("content", buildSystemPrompt(source, target))
                    }
                )
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", text)
                    }
                )
            },
            inputChars = text.length
        )
        parseContent(raw)
    }

    /** 连接测试：发一条最小请求，验证配置与网络可用。 */
    suspend fun testConnection(config: ModelConfig): String = withContext(Dispatchers.IO) {
        val raw = postChat(
            config = config,
            messages = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "这是一条连接测试消息，请只回复：OK")
                    }
                )
            },
            inputChars = 32
        )
        parseContent(raw)
    }

    private suspend fun postChat(
        config: ModelConfig,
        messages: JSONArray,
        inputChars: Int
    ): String {
        requireConfig(config)
        val deepSeek = isDeepSeekEndpoint(config)
        val body = JSONObject().apply {
            put("model", config.modelId.trim())
            put("stream", false)
            put("messages", messages)
            // Phase 05-A：按原文长度宽估输出上限，防止模型输出冗长内容拖慢整条链路
            put("max_tokens", maxTokensFor(inputChars))
            // Phase 05-A：DeepSeek 接口关闭思考模式（不产出推理内容，显著缩短首字耗时）；
            // 其他服务商一律不加该参数，保持兼容。
            if (deepSeek) {
                put("thinking", JSONObject().apply { put("type", "disabled") })
            }
        }
        val url = chatEndpoint(config.baseUrl)
        val key = config.apiKey.trim()
        return try {
            HttpJson.post(url = url, apiKey = key, body = body)
        } catch (e: ApiException) {
            // 服务端不识别 thinking 参数（旧版接口 / 网关不透传）时去掉它重试一次。
            // 仅对 400/422（参数被拒）重试；401/403/429 等是真实错误，原样抛出。
            if (!deepSeek) throw e
            val msg = e.message.orEmpty()
            if (!msg.contains("HTTP 400") && !msg.contains("HTTP 422")) throw e
            Log.w(TAG, "thinking 参数被拒（$msg），去掉后重试一次")
            HttpJson.post(
                url = url,
                apiKey = key,
                body = JSONObject(body.toString()).apply { remove("thinking") }
            )
        }
    }

    private fun requireConfig(config: ModelConfig) {
        if (config.baseUrl.isBlank()) throw ApiException("请先在设置中配置翻译模型的 Base URL")
        // API Key 可选：部分 OpenAI 兼容服务（局域网 / 本地推理）不需要鉴权
        if (config.modelId.isBlank()) throw ApiException("请先在设置中配置翻译模型的 Model ID")
    }

    /** Phase 05-A：精简 Prompt——只要求译文本身，最短指令减少输入 token 与「自由发挥」空间。 */
    private fun buildSystemPrompt(source: TranslateLang, target: TranslateLang): String =
        "把下面的内容从${source.label}翻译成${target.label}，只输出译文。"

    /**
     * Phase 05-A：输出长度上限——按原文字符数 ×4 + 256 宽估（中/英/日互译的实际
     * token 数远低于此），并夹在 [512, 8192]；超长输入才可能触顶，短句不受影响。
     */
    private fun maxTokensFor(inputChars: Int): Int =
        (inputChars * 4 + 256).coerceIn(512, 8192)

    /** 解析 OpenAI 兼容响应：优先给出 error.message，再取 choices[0].message.content。 */
    private fun parseContent(raw: String): String {
        val obj = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw ApiException("无法解析翻译响应", e)
        }
        obj.optJSONObject("error")?.let { err ->
            throw ApiException("翻译服务出错：${err.optString("message", "未知错误")}")
        }
        val content = obj.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
            .trim()
        if (content.isEmpty()) throw ApiException("翻译服务返回内容为空")
        return content
    }

    internal companion object {
        private const val TAG = "DeepSeekClient"

        /**
         * 把用户配置的 Base URL 规范化为 /chat/completions 端点：
         * - 已以 /chat/completions 结尾 → 原样使用
         * - 以 /v1 结尾 → 追加 /chat/completions
         * - 其他 → 追加 /v1/chat/completions（DeepSeek 两种 base 均可用）
         */
        fun chatEndpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            if (base.isEmpty()) throw ApiException("翻译模型的 Base URL 为空")
            return when {
                base.endsWith("/chat/completions") -> base
                base.endsWith("/v1") -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }
        }

        /**
         * Phase 05-A：判断是否 DeepSeek 接口（只有这类端点才附加 thinking 参数）：
         * Base URL 的 host 含 deepseek，或 Model ID 以 deepseek 开头（网关转发场景）。
         * 只用于决定是否发送可选参数，不改变、不覆盖用户配置的 modelId（不绑定固定模型）；
         * 服务端不识别该参数时由 [postChat] 的回退重试兜底。
         */
        fun isDeepSeekEndpoint(config: ModelConfig): Boolean {
            val host = try {
                URL(config.baseUrl.trim()).host.orEmpty()
            } catch (_: Exception) {
                ""
            }
            return host.contains("deepseek", ignoreCase = true) ||
                config.modelId.trim().lowercase().startsWith("deepseek")
        }
    }
}