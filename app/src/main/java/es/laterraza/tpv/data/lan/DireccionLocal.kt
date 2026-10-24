package es.laterraza.tpv.data.lan

import java.net.Inet4Address
import java.net.NetworkInterface

/** La IPv4 de la tablet en la red local (preferiblemente el Wi-Fi), o null si no tiene. */
fun ipv4Local(): String? {
    val candidatas = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { i -> i.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { i.name to it.hostAddress } }
    return (candidatas.firstOrNull { it.first.startsWith("wlan") } ?: candidatas.firstOrNull())?.second
}
