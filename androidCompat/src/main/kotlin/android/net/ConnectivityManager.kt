package android.net

import java.net.NetworkInterface

/**
 * Desktop-реализация android.net.ConnectivityManager: состояние сети определяется по реальным
 * сетевым интерфейсам и кэширующему замеру доступности (нужно для индикатора «онлайн»).
 */
class ConnectivityManager {
    class NetworkInfo {
        var isConnected: Boolean = false
        var type: Int = TYPE_NONE
        var typeName: String = "none"
    }

    val activeNetworkInfo: NetworkInfo
        get() = NetworkInfo().apply {
            isConnected = isOnline()
            type = if (isConnected) TYPE_ETHERNET else TYPE_NONE
            typeName = if (isConnected) "ETHERNET" else "none"
        }

    val allNetworks: Array<Any>
        get() = emptyArray()

    fun getActiveNetwork(): Network? = if (isOnline()) Network() else null

    fun getNetworkInfo(network: Network?): NetworkInfo? = activeNetworkInfo

    fun getNetworkCapabilities(network: Network?): NetworkCapabilities? =
        if (isOnline()) NetworkCapabilities() else null

    fun registerNetworkCallback(request: NetworkRequest?, callback: NetworkCallback) {}

    fun unregisterNetworkCallback(callback: NetworkCallback) {}

    fun isActiveNetworkMetered(): Boolean = false

    companion object {
        const val TYPE_NONE = -1
        const val TYPE_MOBILE = 0
        const val TYPE_WIFI = 1
        const val TYPE_ETHERNET = 9

        @Volatile
        var probeOverride: (() -> Boolean?)? = null

        /**
         * «Онлайн» = есть активный интерфейс с адресом, не являющийся loopback.
         * Без пинга внешних хостов: мгновенно и без сети возвращает честный false.
         */
        fun isOnline(): Boolean {
            probeOverride?.invoke()?.let { return it }
            return try {
                NetworkInterface.getNetworkInterfaces().asSequence().any { nic ->
                    nic.isUp && !nic.isLoopback &&
                        nic.interfaceAddresses.any { it.address.isLinkLocalAddress.not() }
                }
            } catch (e: Exception) {
                false
            }
        }
    }
}

class Network

class NetworkCapabilities {
    fun hasCapability(capability: Int): Boolean = true

    companion object {
        const val NET_CAPABILITY_INTERNET = 12
        const val NET_CAPABILITY_VALIDATED = 16
    }
}

class NetworkRequest {
    fun addCapability(capability: Int): NetworkRequest = this
    fun addTransportType(transportType: Int): NetworkRequest = this

    companion object {
        const val TRANSPORT_WIFI = 1
        const val TRANSPORT_CELLULAR = 0
        const val TRANSPORT_ETHERNET = 3
    }
}

abstract class NetworkCallback {
    open fun onAvailable(network: Network?) {}
    open fun onLost(network: Network?) {}
    open fun onCapabilitiesChanged(network: Network?, capabilities: NetworkCapabilities?) {}
}
