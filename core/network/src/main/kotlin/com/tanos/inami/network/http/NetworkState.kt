package com.tanos.inami.network.http

enum class NetworkKind { WIFI, MOBILE, ETHERNET, OTHER }

/** What the phone is on right now, in one value: read apart, its parts could belong to two different networks. */
data class NetworkState(
    val connected: Boolean,
    /** Data on this network may cost money. Unknown counts as metered. */
    val metered: Boolean,
    val kind: NetworkKind = NetworkKind.OTHER,
    val vpn: Boolean = false,
)

/** What Android says about one network. A VPN reports the transports and the cost of the network under it as well. */
internal data class NetworkFacts(
    val internet: Boolean,
    val notMetered: Boolean,
    /** A carrier lifts the limit for a while, such as on 5G. */
    val temporarilyNotMetered: Boolean = false,
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val ethernet: Boolean = false,
    val vpn: Boolean = false,
)

/**
 * Follows the app's default network. A hotspot and a Wi-Fi marked as metered are metered, and a network Android
 * blocks for the app (its own Data Saver or a battery limit, in the background) counts as no connection.
 */
internal class NetworkTracker(initial: NetworkFacts?) {
    private var facts = initial
    private var blocked = false

    fun changed(now: NetworkFacts): NetworkState {
        facts = now
        return state()
    }

    fun blocked(now: Boolean): NetworkState {
        blocked = now
        return state()
    }

    fun lost(): NetworkState {
        facts = null
        blocked = false
        return state()
    }

    fun state(): NetworkState {
        val now = facts ?: return NetworkState(connected = false, metered = true)
        return NetworkState(
            connected = now.internet && !blocked,
            metered = !now.notMetered && !now.temporarilyNotMetered,
            kind = when {
                // Android may hold a Wi-Fi and a mobile network together under a VPN; what costs money decides.
                now.cellular -> NetworkKind.MOBILE
                now.wifi -> NetworkKind.WIFI
                now.ethernet -> NetworkKind.ETHERNET
                else -> NetworkKind.OTHER
            },
            vpn = now.vpn,
        )
    }
}
