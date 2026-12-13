package com.iliya.vpn

import com.wireguard.android.backend.Tunnel

class WgTunnel(
    private val tunnelName: String = "iliya",
    private val stateListener: (Tunnel.State) -> Unit = {}
) : Tunnel {
    override fun getName(): String = tunnelName

    override fun onStateChange(newState: Tunnel.State) {
        stateListener(newState)
    }
}
