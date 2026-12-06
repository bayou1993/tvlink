package com.tvlink.core

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.InterfaceAddress

/** 本机网络信息：共享页「本机 IP」与子网扫描的公共工具。 */
object Net {

    /**
     * 取本机局域网 IPv4：优先 192.168/10./172.16-31 私网段，
     * 再退而求其次取任意非回环 IPv4。无网络返回 ""。
     */
    fun localIp(): String {
        val all = mutableListOf<InetAddress>()
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress }
                .forEach { all.add(it) }
        }
        fun score(a: InetAddress): Int {
            val s = a.hostAddress ?: return 0
            return when {
                s.startsWith("192.168.") -> 4
                s.startsWith("10.") -> 3
                s.startsWith("172.16.") || s.startsWith("172.17.") || s.startsWith("172.18.") ||
                    s.startsWith("172.19.") || s.startsWith("172.2") || s.startsWith("172.30.") || s.startsWith("172.31.") -> 2
                else -> 1
            }
        }
        return all.maxByOrNull(::score)?.hostAddress ?: ""
    }

    /** 第一块非回环网卡的主 IPv4（含掩码位数），供 /24 子网扫描用；失败返回 null。 */
    fun primaryIpv4WithMask(): Pair<String, Int>? = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .forEach { nic ->
                nic.interfaceAddresses.asSequence()
                    .filter { it.broadcast != null } // 只取点到点/广播型（以太网/WiFi）
                    .mapNotNull { ia ->
                        val addr = ia.address as? Inet4Address ?: return@mapNotNull null
                        if (addr.isLoopbackAddress) null else Pair(addr.hostAddress!!, ia.networkPrefixLength.toInt())
                    }
                    .firstOrNull()
                    ?.let { return it }
            }
        null
    }.getOrNull()

    /** 给定 a.b.c.d/24 → 同网段 .1...254 主机列表（掩码不是 /24 时按前缀截取，最多 512 个）。 */
    fun subnetHosts(ip: String, prefixLen: Int): List<String> {
        val parts = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return emptyList()
        val base = (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
        val mask = if (prefixLen in 16..30) (-1 shl (32 - prefixLen)) else 0 shl 0 or 0xFFFFFF shl (32 - 24).let { 8 } // /24 常规
        val network = base and mask
        val hosts = mutableListOf<String>()
        var i = 1
        while (i < 255 && hosts.size < 512) {
            val candidate = network or i
            if ((candidate and mask.inv()) == 0) {
                hosts.add("${(candidate ushr 24) and 0xFF}.${(candidate ushr 16) and 0xFF}.${(candidate ushr 8) and 0xFF}.${candidate and 0xFF}")
            }
            i++
        }
        return hosts
    }
}