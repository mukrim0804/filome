package com.filome.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkUtilsTest {

    @Test
    fun `detects concurrent Samsung Wi-Fi and Mobile Hotspot swlan0 endpoints`() {
        val endpoints = NetworkUtils.selectLocalEndpoints(
            listOf(
                "rmnet_data0" to "10.120.44.18",
                "swlan0" to "192.168.221.158",
                "wlan0" to "192.168.1.6",
                "tun0" to "10.8.0.2",
            ),
        )

        assertEquals(2, endpoints.size)
        assertEquals(LocalNetworkEndpoint("wlan0", "192.168.1.6", NetworkKind.WIFI), endpoints[0])
        assertEquals(LocalNetworkEndpoint("swlan0", "192.168.221.158", NetworkKind.HOTSPOT), endpoints[1])
    }

    @Test
    fun `detects standalone Mobile Hotspot ap0 and excludes cellular interfaces`() {
        val endpoints = NetworkUtils.selectLocalEndpoints(
            listOf(
                "ccmni0" to "10.42.0.5",
                "v4-rmnet_data1" to "192.0.0.4",
                "ap0" to "192.168.43.1",
                "dummy0" to "192.168.99.1",
            ),
        )

        assertEquals(1, endpoints.size)
        assertEquals(NetworkKind.HOTSPOT, endpoints[0].kind)
        assertEquals("192.168.43.1", endpoints[0].ipAddress)
    }

    @Test
    fun `excludes loopback, public IPs, and deduplicates duplicate interface IPs`() {
        val endpoints = NetworkUtils.selectLocalEndpoints(
            listOf(
                "lo" to "127.0.0.1",
                "wlan0" to "8.8.8.8",
                "wlan0" to "192.168.1.20",
                "wlan0" to "192.168.1.20",
            ),
        )

        assertEquals(1, endpoints.size)
        assertEquals("192.168.1.20", endpoints[0].ipAddress)
    }

    @Test
    fun `classifies wlan1 and 192_168_43_x as hotspot and eth0 or rndis0 as tether`() {
        val endpoints = NetworkUtils.selectLocalEndpoints(
            listOf(
                "rndis0" to "192.168.42.129",
                "wlan1" to "192.168.49.1",
            ),
        )

        assertEquals(2, endpoints.size)
        assertEquals(NetworkKind.HOTSPOT, endpoints[0].kind)
        assertEquals(NetworkKind.ETHERNET_OR_TETHER, endpoints[1].kind)
    }

    @Test
    fun `returns empty list when no private LAN interfaces are available`() {
        val endpoints = NetworkUtils.selectLocalEndpoints(
            listOf(
                "rmnet_data0" to "10.1.2.3",
                "tun0" to "172.16.0.2",
            ),
        )

        assertTrue(endpoints.isEmpty())
    }
}
