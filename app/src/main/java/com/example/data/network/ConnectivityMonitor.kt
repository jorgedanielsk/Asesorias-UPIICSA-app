package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ConnectivityMonitor {
    val isOnline: StateFlow<Boolean>
    fun checkIsCurrentlyOnline(): Boolean
}

class AndroidConnectivityMonitor private constructor(
    context: Context
) : ConnectivityMonitor {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val activeNetworkIds = mutableSetOf<String>()

    private val _isOnline = MutableStateFlow(computeOnlineFromSystem())
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val caps = connectivityManager.getNetworkCapabilities(network)
            if (caps == null || hasUsableInternet(caps)) {
                synchronized(activeNetworkIds) {
                    activeNetworkIds.add(network.toString())
                }
                _isOnline.value = true
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val usable = hasUsableInternet(networkCapabilities)
            synchronized(activeNetworkIds) {
                if (usable) {
                    activeNetworkIds.add(network.toString())
                } else {
                    activeNetworkIds.remove(network.toString())
                }
            }
            _isOnline.value = computeOnlineFromSystem()
        }

        override fun onLost(network: Network) {
            synchronized(activeNetworkIds) {
                activeNetworkIds.remove(network.toString())
            }
            _isOnline.value = computeOnlineFromSystem()
        }

        override fun onUnavailable() {
            synchronized(activeNetworkIds) {
                activeNetworkIds.clear()
            }
            _isOnline.value = computeOnlineFromSystem()
        }
    }

    init {
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
            _isOnline.value = computeOnlineFromSystem()
        }
    }

    override fun checkIsCurrentlyOnline(): Boolean {
        val current = computeOnlineFromSystem()
        if (_isOnline.value != current) {
            _isOnline.value = current
        }
        return current
    }

    private fun computeOnlineFromSystem(): Boolean {
        return try {
            val active = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(active) ?: return false
            hasUsableInternet(capabilities)
        } catch (_: Exception) {
            synchronized(activeNetworkIds) { activeNetworkIds.isNotEmpty() }
        }
    }

    private fun hasUsableInternet(capabilities: NetworkCapabilities): Boolean {
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
    }

    companion object {
        @Volatile
        private var instance: AndroidConnectivityMonitor? = null

        fun getInstance(context: Context): AndroidConnectivityMonitor {
            return instance ?: synchronized(this) {
                instance ?: AndroidConnectivityMonitor(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
