package com.example.minicpm_v_demo.field

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Monitors real-time network availability so the UI truthfully displays whether
 * the device is running in physical airplane/offline mode.
 */
class NetworkStatusMonitor(
    context: Context,
    private val onOfflineChanged: (isOffline: Boolean) -> Unit,
) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = notifyCurrent()
        override fun onLost(network: Network) = notifyCurrent()
        override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) = notifyCurrent()
    }

    fun isCurrentlyOffline(): Boolean {
        FieldAgentServiceLocator.overrideOfflineState?.let { return it }
        val active = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(active) ?: return true
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return !hasInternet
    }

    fun start() {
        notifyCurrent()
        if (!registered) {
            runCatching {
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, callback)
                registered = true
            }
        }
    }

    fun stop() {
        if (registered) {
            runCatching { cm.unregisterNetworkCallback(callback) }
            registered = false
        }
    }

    private fun notifyCurrent() {
        onOfflineChanged(isCurrentlyOffline())
    }
}
