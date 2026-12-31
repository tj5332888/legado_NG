package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class NetworkUtilsLanAddressTest {

    private fun addr(ip: String): InetAddress = InetAddress.getByName(ip)

    @Test
    fun vpnTunAddressIsExcludedAndLanAddressComesFirst() {
        val result = NetworkUtils.prioritizeLanAddresses(
            listOf(
                "tun0" to addr("198.18.0.1"),
                "rmnet_data0" to addr("10.180.32.15"),
                "wlan0" to addr("192.168.1.23"),
            )
        )
        assertEquals(listOf("192.168.1.23", "10.180.32.15"), result.map { it.hostAddress })
    }

    @Test
    fun onlyVpnAddressesFallsBackToEmptyRatherThanUnroutableLanHint() {
        val result = NetworkUtils.prioritizeLanAddresses(
            listOf("tun0" to addr("10.8.0.2"), "wg0" to addr("172.16.0.2"))
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun wifiAndEthernetRankAheadOfOtherSiteLocalInterfaces() {
        val result = NetworkUtils.prioritizeLanAddresses(
            listOf(
                "bt-pan" to addr("172.20.10.3"),
                "wlan0" to addr("192.168.31.5"),
                "wlan0" to addr("192.168.31.5"),
                "rmnet_data0" to addr("10.180.32.15"),
            )
        )
        assertEquals(
            listOf("192.168.31.5", "172.20.10.3", "10.180.32.15"),
            result.map { it.hostAddress },
        )
    }

    @Test
    fun isIPv4AddressRejectsInvalidAndIpv6Inputs() {
        assertTrue(NetworkUtils.isIPv4Address("192.168.0.1"))
        assertTrue(!NetworkUtils.isIPv4Address("fe80::1"))
        assertTrue(!NetworkUtils.isIPv4Address("0.0.0.0"))
    }
}
