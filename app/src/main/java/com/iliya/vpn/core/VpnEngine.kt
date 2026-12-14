package com.iliya.vpn.core

/**
 * Lifecycle contract for protocol engines. Implementations must validate
 * profiles before starting and report connection state from the native engine;
 * callers must never infer connectivity from a successful start request.
 */
interface VpnEngine {
    val kind: EngineKind

    fun validate(profile: String): EngineValidation

    fun start(profile: String, callback: EngineCallback)

    fun stop()
}

data class EngineValidation(
    val accepted: Boolean,
    val message: String
)

interface EngineCallback {
    fun onStateChanged(state: EngineState, detail: String? = null)
}

enum class EngineState {
    IDLE,
    STARTING,
    CONNECTED,
    STOPPING,
    STOPPED,
    FAILED
}
