package com.mijia.mcp

internal data class ServiceConfig(
    val port: Int,
    val bindHost: String,
    val bearer: String,
    val allowLan: Boolean,
    val noAuth: Boolean
)

internal class ServiceConfigException(message: String) : IllegalArgumentException(message)

internal object ServiceConfigValidator {
    fun validate(
        portText: String,
        bindHostText: String,
        bearerText: String,
        allowLan: Boolean,
        noAuth: Boolean,
        storedBearer: String
    ): ServiceConfig {
        val port = portText.trim().toIntOrNull()
            ?.takeIf { it in Prefs.MIN_PORT..Prefs.MAX_PORT }
            ?: throw ServiceConfigException(
                "端口需在 ${Prefs.MIN_PORT}-${Prefs.MAX_PORT} 之间"
            )
        if (allowLan && noAuth) {
            throw ServiceConfigException("局域网访问必须启用 Bearer 鉴权")
        }
        val host = if (allowLan) {
            normalizeBindHost(bindHostText.trim().ifEmpty { "0.0.0.0" })
                ?: throw ServiceConfigException("监听地址应为 IPv4 或 IPv6 地址")
        } else {
            "127.0.0.1"
        }
        val bearer = bearerText.trim().ifEmpty { if (noAuth) storedBearer else "" }
        if (bearer.isEmpty()) {
            throw ServiceConfigException("Bearer 不能为空")
        }
        return ServiceConfig(
            port = port,
            bindHost = host,
            bearer = bearer,
            allowLan = allowLan && !noAuth,
            noAuth = noAuth
        )
    }

    fun normalizeBindHost(raw: String): String? {
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
            .matchEntire(raw)
        if (ipv4 != null) {
            val valid = ipv4.groupValues.drop(1).all { part ->
                part.toIntOrNull()?.let { it in 0..255 } == true
            }
            return raw.takeIf { valid }
        }
        return raw.takeIf { it.contains(':') }
    }
}
