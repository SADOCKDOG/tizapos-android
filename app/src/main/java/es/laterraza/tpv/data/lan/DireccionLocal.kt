package es.laterraza.tpv.data.lan

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

/** La IPv4 de la tablet en la red local (preferiblemente el Wi-Fi), o null si no tiene. */
fun ipv4Local(): String? {
    val interfaces = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
    } catch (e: SocketException) {
        return null
    }
    // Una interfaz que falla se salta: no debe impedir ver las demás.
    val candidatas = interfaces.flatMap { i ->
        try {
            if (!i.isUp || i.isLoopback || i.isVirtual) {
                emptyList()
            } else {
                i.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { i.name to it.hostAddress }
            }
        } catch (e: SocketException) {
            emptyList()
        }
    }
    return (candidatas.firstOrNull { it.first.startsWith("wlan") } ?: candidatas.firstOrNull())?.second
}
