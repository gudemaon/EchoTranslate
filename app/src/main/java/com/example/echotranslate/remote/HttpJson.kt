package com.example.echotranslate.remote

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** 简单的 JSON POST 请求工具（基于 HttpURLConnection，不引入第三方依赖）。 */
internal object HttpJson {

    /**
     * 向 [url] 发送 JSON POST，返回响应文本；[apiKey] 非空时才附带 Bearer 认证
     * （支持无 Key 的 OpenAI 兼容服务）。
     * 非 2xx、网络异常、超时均转换为 [ApiException]（中文可读消息）。
     */
    fun post(
        url: String,
        apiKey: String,
        body: JSONObject,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 60_000
    ): String {
        var connection: HttpURLConnection? = null
        // Phase 05-A：连接复用。成功路径**不** disconnect——响应读尽并关闭流后，
        // HttpURLConnection 的 keep-alive 缓存会把这条 TCP/TLS 连接留给同 host 的
        // 下一次请求（省一次建连+握手）；只有失败路径才 disconnect，避免半读连接残留。
        var success = false
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                throw ApiException("服务器返回 HTTP $code${snippet(text)}")
            }
            success = true
            return text
        } catch (e: ApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ApiException("请求超时，请检查网络后重试", e)
        } catch (e: UnknownHostException) {
            throw ApiException("无法解析服务器地址，请检查 Base URL 与网络", e)
        } catch (e: IOException) {
            throw ApiException("网络请求失败：${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw ApiException("请求地址无效：$url", e)
        } finally {
            if (!success) connection?.disconnect()
        }
    }

    /**
     * 向 [url] 发送 JSON POST，返回**原始二进制响应体**（如 OpenAI 兼容
     * /audio/speech 直接返回的音频字节）。[apiKey] 非空时才附带 Bearer 认证
     * （支持无 Key 的本地服务）。非 2xx、网络异常、超时均转换为 [ApiException]。
     */
    fun postBinary(
        url: String,
        apiKey: String,
        body: JSONObject,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 120_000
    ): ByteArray {
        var connection: HttpURLConnection? = null
        // Phase 05-A：同 post()——成功路径保留连接供 keep-alive 复用，失败才 disconnect。
        var success = false
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "audio/mpeg, */*")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val bytes = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.use { it.readBytes() }
                ?: ByteArray(0)
            if (code !in 200..299) {
                // 错误响应通常是 JSON 文本，按 UTF-8 解码后附在错误信息里
                throw ApiException("服务器返回 HTTP $code${snippet(String(bytes, Charsets.UTF_8))}")
            }
            if (bytes.isEmpty()) throw ApiException("语音合成服务返回音频为空")
            success = true
            return bytes
        } catch (e: ApiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ApiException("请求超时，请检查网络后重试", e)
        } catch (e: UnknownHostException) {
            throw ApiException("无法解析服务器地址，请检查 Base URL 与网络", e)
        } catch (e: IOException) {
            throw ApiException("网络请求失败：${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw ApiException("请求地址无效：$url", e)
        } finally {
            if (!success) connection?.disconnect()
        }
    }

    /** 截取响应片段附在错误信息里，便于排查。 */
    private fun snippet(text: String): String =
        if (text.isBlank()) ""
        else "：" + text.take(160).replace("\r", " ").replace("\n", " ")
}