package com.example.lab7

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

class NetworkMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun isCurrentlyConnected(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    val isOnline: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val online = isCurrentlyConnected()
                Log.d("NETWORK_LOG", "Sieć dostępna (onAvailable), internet potwierdzony: $online")
                trySend(online)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                Log.d("NETWORK_LOG", "Zmiana możliwości sieci (validated = $validated)")
                trySend(validated)
            }

            override fun onLost(network: Network) {
                Log.d("NETWORK_LOG", "Utracono połączenie sieciowe (onLost)")
                trySend(isCurrentlyConnected())
            }
        }

        val initial = isCurrentlyConnected()
        Log.d("NETWORK_LOG", "Rejestracja NetworkCallback. Stan początkowy: $initial")
        trySend(initial)

        connectivityManager.registerDefaultNetworkCallback(callback)

        awaitClose {
            Log.d("NETWORK_LOG", "Wyrejestrowanie NetworkCallback (awaitClose)")
            connectivityManager.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()
}