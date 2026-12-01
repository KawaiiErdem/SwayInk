package com.swayink.studio.core.collab

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkAddressHelper {

    fun findLocalIpv4Addresses(): List<String> {
        val candidates = ArrayList<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        candidates.add(ip)
                    }
                }
            }
        }
        if (candidates.isEmpty()) return listOf("127.0.0.1")
        return candidates.distinct().sortedBy { ip ->
            when {
                ip.startsWith("192.168.") -> 0
                ip.startsWith("10.") -> 1
                ip.startsWith("100.") -> 2
                ip.startsWith("172.") -> 3
                else -> 4
            }
        }
    }
}
