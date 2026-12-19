package com.filome.server

data class ServerConfig(
    val host: String = "0.0.0.0",
    val port: Int = DEFAULT_PORT,
    val deviceName: String = "Android Device",
    val platform: String = "android",
    val appVersion: String = "0.1.0-alpha",
    val protocolVersion: Int = 1,
    val requireAuth: Boolean = false,
) {
    companion object {
        const val DEFAULT_PORT = 8080
    }
}
