package com.example.pocketlibrary

import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.util.Log
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService

class MainActivity : ComponentActivity() {

    private var cm: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Services.init(applicationContext)

        // Auto-sync when network becomes available
        cm = getSystemService<ConnectivityManager>()

        // Auto-sync when network becomes available (safe if offline)
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                lifecycleScope.launch {
                    try {
                        Services.repository.syncNow()
                    } catch (t: Throwable) {
                        Log.w("PocketSync", "Auto-sync onAvailable failed", t)
                    }
                }
            }
        }
        try {
            cm?.registerDefaultNetworkCallback(networkCallback!!)
        } catch (t: Throwable) {
            Log.w("PocketSync", "registerDefaultNetworkCallback failed; continuing offline", t)
        }
        setContent { App() }
    }

    override fun onStart() {
        super.onStart()

        val hasNetwork = try {
            val active = cm?.activeNetwork
            val caps = active?.let { cm?.getNetworkCapabilities(it) }
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (_: Throwable) {
            false
        }

        if (hasNetwork) {
            lifecycleScope.launch {
                try {
                    Services.repository.syncNow()
                } catch (t: Throwable) {
                    Log.w("PocketSync", "Auto-sync onStart failed", t)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkCallback?.let { cb ->
            try { cm?.unregisterNetworkCallback(cb) } catch (_: Throwable) {}
        }
        networkCallback = null
        cm = null
    }
}