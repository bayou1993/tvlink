package com.tvtools.app.util

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** 本机网络信息：顶栏「本机 IP」显示用。 */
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
}