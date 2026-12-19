package com.filome.app.util

import java.net.Inet4Address
import java.net.NetworkInterface

enum class NetworkKind(val label: String) {
    WIFI("Wi-Fi"),
    HOTSPOT("Hotspot HP"),
    ETHERNET_OR_TETHER("LAN / Tether"),
    OTHER("Local LAN"),
}

data class LocalNetworkEndpoint(
    val interfaceName: String,
    val ipAddress: String,
    val kind: NetworkKind,
)

object NetworkUtils {

    private val EXCLUDED_PREFIXES = listOf(
        "lo",
        "rmnet",
        "v4-rmnet",
        "ccmni",
        "pdp",
        "tun",
        "tap",
        "ppp",
        "dummy",
        "clat",
        "ip_vti",
        "sit",
        "epdg",
        "ims",
    )

    /**
     * Returns all reachable private IPv4 LAN endpoints (Wi-Fi, Hotspot/SoftAP, Ethernet/Tether),
     * excluding cellular carrier-NAT and VPN tunnel interfaces.
     */
    fun getLocalEndpoints(): List<LocalNetworkEndpoint> {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }

            val raw = interfaces.flatMap { iface ->
                val name = iface.name.orEmpty().lowercase()
                iface.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && it.isSiteLocalAddress }
                    .mapNotNull { addr -> addr.hostAddress?.let { ip -> name to ip } }
            }
            selectLocalEndpoints(raw)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Finds the primary local LAN IPv4 address for this device.
     */
    fun getLocalIpv4Address(): String? = getLocalEndpoints().firstOrNull()?.ipAddress

    internal fun selectLocalEndpoints(rawInterfaces: List<Pair<String, String>>): List<LocalNetworkEndpoint> {
        val seenIps = LinkedHashSet<String>()
        val endpoints = mutableListOf<LocalNetworkEndpoint>()

        for ((rawName, ip) in rawInterfaces) {
            val name = rawName.trim().lowercase()
            if (name.isBlank() || ip.isBlank()) continue
            if (EXCLUDED_PREFIXES.any { prefix -> name.startsWith(prefix) }) continue
            if (!isPrivateIpv4(ip)) continue
            if (!seenIps.add(ip)) continue

            endpoints.add(
                LocalNetworkEndpoint(
                    interfaceName = name,
                    ipAddress = ip,
                    kind = classifyInterface(name, ip),
                ),
            )
        }

        return endpoints.sortedWith(
            compareBy<LocalNetworkEndpoint> { priorityOf(it.kind) }
                .thenBy { it.interfaceName }
                .thenBy { it.ipAddress },
        )
    }

    internal fun classifyInterface(name: String, ipAddress: String): NetworkKind {
        return when {
            name.startsWith("swlan") ||
                name.startsWith("ap") ||
                name.startsWith("softap") ||
                name.startsWith("p2p-wlan") ||
                name == "wlan1" ||
                name == "wlan2" ||
                ipAddress.startsWith("192.168.43.") -> NetworkKind.HOTSPOT

            name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("wlp") -> NetworkKind.WIFI

            name.startsWith("eth") ||
                name.startsWith("en") ||
                name.startsWith("rndis") ||
                name.startsWith("usb") ||
                name.startsWith("ncm") -> NetworkKind.ETHERNET_OR_TETHER

            else -> NetworkKind.OTHER
        }
    }

    private fun priorityOf(kind: NetworkKind): Int = when (kind) {
        NetworkKind.WIFI -> 0
        NetworkKind.HOTSPOT -> 1
        NetworkKind.ETHERNET_OR_TETHER -> 2
        NetworkKind.OTHER -> 3
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b) = octets[0] to octets[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }
}
