// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.controller

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import com.ybblab.ddremote.controller.ddcore.Ddcore
import org.json.JSONArray
import org.json.JSONObject
import java.net.NetworkInterface

/**
 * Android hides the network interfaces and their changes from native code, so the app reads them (it may) and
 * hands them to the core, as the host's built-in Tailscale does: name, index, MTU, up, and every address.
 */
class NetworkWatch(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = publish()
        override fun onLost(network: Network) = publish()
        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) = publish()
    }

    fun start() {
        publish()
        runCatching { connectivity?.registerDefaultNetworkCallback(callback) }
    }

    fun stop() {
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
    }

    fun publish() {
        val route = connectivity?.activeNetwork?.let { connectivity.getLinkProperties(it)?.interfaceName }.orEmpty()
        val entries = JSONArray()
        runCatching {
            for (nif in NetworkInterface.getNetworkInterfaces() ?: return@runCatching) {
                val addrs = JSONArray()
                nif.interfaceAddresses.forEach { a ->
                    val host = a.address.hostAddress?.substringBefore('%') ?: return@forEach
                    addrs.put("$host/${a.networkPrefixLength}")
                }
                entries.put(
                    JSONObject().put("name", nif.name).put("index", nif.index).put("mtu", nif.mtu.coerceAtLeast(576))
                        .put("up", nif.isUp).put("loopback", nif.isLoopback).put("addrs", addrs),
                )
            }
        }
        Ddcore.setNetwork(entries.toString(), route)
    }
}
