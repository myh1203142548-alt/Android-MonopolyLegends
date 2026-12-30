package com.antigravity.monopoly.lan

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

data class LocalInterfaceInfo(
    val interfaceName: String,
    val ipAddress: String,
    val broadcastAddress: String?
)

object LanNetworkUtils {

    /**
     * Enumerates active IPv4 Wi-Fi, Hotspot, and Ethernet/USB interfaces without requiring location permissions.
     */
    fun getActiveLanInterfaces(): List<LocalInterfaceInfo> {
        val list = mutableListOf<LocalInterfaceInfo>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (nif in Collections.list(interfaces)) {
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name?.lowercase() ?: ""
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") || name.startsWith("dummy")) {
                    continue
                }
                for (ia in nif.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val bcast = ia.broadcast?.hostAddress
                        list.add(
                            LocalInterfaceInfo(
                                interfaceName = nif.name ?: "lan",
                                ipAddress = ip,
                                broadcastAddress = bcast
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        return list.sortedBy { info ->
            val n = info.interfaceName.lowercase()
            when {
                n.startsWith("ap") || n.startsWith("softap") || n.startsWith("swlan") -> 0
                n.startsWith("wlan") -> 1
                n.startsWith("eth") || n.startsWith("rndis") -> 2
                else -> 3
            }
        }
    }

    fun getBroadcastTargets(): List<InetAddress> {
        val targets = LinkedHashSet<String>()
        for (info in getActiveLanInterfaces()) {
            if (!info.broadcastAddress.isNullOrBlank()) {
                targets.add(info.broadcastAddress)
            } else {
                val parts = info.ipAddress.split('.')
                if (parts.size == 4) {
                    targets.add("${parts[0]}.${parts[1]}.${parts[2]}.255")
                }
            }
        }
        targets.add("255.255.255.255")
        return targets.mapNotNull { host ->
            try {
                InetAddress.getByName(host)
            } catch (_: Exception) {
                null
            }
        }
    }
}
