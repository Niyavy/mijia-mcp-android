package com.mijia.mcp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal class McpToolException(
    val kind: String,
    message: String
) : IOException(message)

/**
 * Android 内置功能使用的 MCP 客户端。
 *
 * 所有请求都经由 [Net] 发出，并严格完成 initialize、notifications/initialized
 * 和会话建立流程。调用方只接触 JSON 对象，不需要拼接 JSON 字符串。
 */
internal class McpClient(private val context: Context) {
    private var sessionId: String? = null

    fun initialize(readTimeoutMs: Int = DEFAULT_TIMEOUT_MS): JSONObject {
        val params = JSONObject()
            .put("protocolVersion", PROTOCOL_VERSION)
            .put("capabilities", JSONObject())
            .put(
                "clientInfo",
                JSONObject()
                    .put("name", "android-app")
                    .put("version", "1.3")
            )
        val initialized = rpc(
            method = "initialize",
            params = params,
            readTimeoutMs = readTimeoutMs,
            captureSession = true,
            protocolHeader = false
        )
        val result = initialized.optJSONObject("result")
            ?: throw IOException("MCP 握手响应缺少 result")
        if (sessionId.isNullOrBlank()) {
            throw IOException("MCP 握手未返回会话 ID")
        }

        Net.request(
            "POST",
            endpoint(),
            JSONObject()
                .put("jsonrpc", "2.0")
                .put("method", "notifications/initialized")
                .toString(),
            headers(),
            readTimeoutMs,
            null
        )
        return result
    }

    fun listTools(readTimeoutMs: Int = DEFAULT_TIMEOUT_MS): JSONArray {
        ensureInitialized()
        val response = rpc(
            method = "tools/list",
            params = JSONObject(),
            readTimeoutMs = readTimeoutMs,
            captureSession = false,
            protocolHeader = true
        )
        return response.optJSONObject("result")?.optJSONArray("tools")
            ?: throw IOException("MCP 工具列表响应格式无效")
    }

    fun callTool(
        name: String,
        arguments: JSONObject,
        readTimeoutMs: Int = TOOL_TIMEOUT_MS
    ): JSONObject {
        ensureInitialized()
        val response = rpc(
            method = "tools/call",
            params = JSONObject()
                .put("name", name)
                .put("arguments", arguments),
            readTimeoutMs = readTimeoutMs,
            captureSession = false,
            protocolHeader = true
        )
        val result = response.optJSONObject("result")
            ?: throw IOException("MCP 工具调用响应缺少 result")
        if (result.optBoolean("isError", false)) {
            val structured = result.optJSONObject("structuredContent")
            val kind = structured?.optString("kind")?.takeIf { it.isNotBlank() } ?: ""
            val message = structured?.optString("message")?.takeIf { it.isNotBlank() }
                ?: result.optJSONArray("content")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.takeIf { it.isNotBlank() }
                ?: "MCP 工具调用失败"
            throw McpToolException(kind, message)
        }
        return result
    }

    private fun rpc(
        method: String,
        params: JSONObject,
        readTimeoutMs: Int,
        captureSession: Boolean,
        protocolHeader: Boolean
    ): JSONObject {
        val sessionOut = if (captureSession) arrayOfNulls<String>(1) else null
        val body = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", nextRequestId())
            .put("method", method)
            .put("params", params)
        val raw = Net.request(
            "POST",
            endpoint(),
            body.toString(),
            headers(protocolHeader),
            readTimeoutMs,
            sessionOut
        )
        if (captureSession) {
            sessionId = sessionOut?.get(0)?.takeIf { it.isNotBlank() }
        }
        val payload = Net.payload(raw)
        if (payload.isEmpty()) {
            throw IOException("MCP 未返回 JSON-RPC 响应")
        }
        val response = JSONObject(payload)
        val error = response.optJSONObject("error")
        if (error != null) {
            val code = error.optInt("code", 0)
            val message = error.optString("message").takeIf { it.isNotBlank() }
                ?: "JSON-RPC 错误 $code"
            throw IOException(message)
        }
        return response
    }

    private fun ensureInitialized() {
        if (sessionId.isNullOrBlank()) {
            throw IOException("MCP 会话尚未初始化")
        }
    }

    private fun headers(protocolHeader: Boolean = true): HashMap<String, String> {
        val headers = HashMap<String, String>()
        if (!Prefs.noAuth(context)) {
            headers["Authorization"] = "Bearer ${Prefs.bearer(context)}"
        }
        headers["Accept"] = "application/json, text/event-stream"
        headers["Content-Type"] = "application/json; charset=utf-8"
        sessionId?.takeIf { it.isNotBlank() }?.let { headers["Mcp-Session-Id"] = it }
        if (protocolHeader) {
            headers["MCP-Protocol-Version"] = PROTOCOL_VERSION
        }
        return headers
    }

    private fun endpoint(): String {
        val configured = Prefs.mcpBindHost(context)
        val host = when (configured) {
            "0.0.0.0" -> "127.0.0.1"
            "::" -> "[::1]"
            else -> configured
        }
        return "http://$host:${Prefs.port(context)}/mcp"
    }

    private var requestId = 0

    private fun nextRequestId(): Int {
        requestId += 1
        return requestId
    }

    companion object {
        const val PROTOCOL_VERSION = "2025-06-18"
        const val DEFAULT_TIMEOUT_MS = 15_000
        const val TOOL_TIMEOUT_MS = 60_000
    }
}
