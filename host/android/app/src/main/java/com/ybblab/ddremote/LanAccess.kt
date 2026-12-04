// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.content.Context
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.util.UUID

/** The owner's permission belongs to one Wi-Fi network and is kept only for the current process. */
internal class LanAccess(private val context: Context) {
    data class State(val enabled: Boolean = false, val address: String? = null)

    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private var chosen: Network? = null
    private var server: RemoteHttpServer? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var binding: Pair<Inet4Address, IpPrefix>? = null

    init {
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        manager.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                if (network == chosen) update(properties)
            }
            override fun onLost(network: Network) {
                if (network == chosen) setEnabled(false)
            }
        }, handler)
    }

    @Suppress("DEPRECATION") // Include connected Wi-Fi when another transport is the system default.
    fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            chosen = null
            closeEndpoint()
            _state.value = State()
            return
        }
        if (chosen != null) return
        val candidates = manager.allNetworks.filter { network ->
            manager.getNetworkCapabilities(network)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            } == true && address(manager.getLinkProperties(network)) != null
        }
        val wifi = manager.activeNetwork?.takeIf { it in candidates } ?: candidates.singleOrNull() ?: return
        chosen = wifi
        update(manager.getLinkProperties(wifi))
    }

    fun attach(next: RemoteHttpServer) {
        if (!next.isRunning()) return
        server?.let { if (it !== next) closeEndpoint() }
        server = next
        update(chosen?.let { manager.getLinkProperties(it) })
    }

    fun detach(previous: RemoteHttpServer) {
        if (server !== previous) return
        closeEndpoint()
        server = null
        _state.value = State(enabled = chosen != null)
    }

    private fun update(properties: LinkProperties?) {
        val next = address(properties)
        if (binding != null && binding == next) return
        closeEndpoint()
        val network = chosen
        val current = server
        if (network != null && current != null && next != null &&
            current.openLan(next.first, next.second)) {
            binding = next
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(service: NsdServiceInfo) {}
                override fun onRegistrationFailed(service: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(service: NsdServiceInfo) {}
                override fun onUnregistrationFailed(service: NsdServiceInfo, errorCode: Int) {}
            }
            val service = NsdServiceInfo().apply {
                serviceName = "DD-Remote " + UUID.randomUUID().toString().take(6)
                serviceType = "_ddremote._tcp."
                setNetwork(network)
                port = RemoteHttpServer.PORT
            }
            if (runCatching { nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, context.mainExecutor, listener) }.isSuccess) {
                registration = listener
            }
        }
        _state.value = State(enabled = network != null, address = binding?.first?.hostAddress)
    }

    private fun closeEndpoint() {
        server?.closeLan()
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        binding = null
    }

    private fun address(properties: LinkProperties?): Pair<Inet4Address, IpPrefix>? {
        val link = properties?.linkAddresses?.firstOrNull {
            val ip = it.address
            ip is Inet4Address && ip.isSiteLocalAddress && !ip.isLoopbackAddress && it.prefixLength in 1..30
        } ?: return null
        return (link.address as Inet4Address) to IpPrefix(link.address, link.prefixLength)
    }
}
