package com.unsupportedpastels.mercury.core.connection

/** What the corner dot can say about the link to the host. */
enum class ConnectionDotState {
    /** Socket up and the token still works. */
    Connected,

    /** Socket down but the app is actively retrying: a transient, not an error. */
    Reconnecting,

    /** No socket and no sign-in problem: the host is unreachable. */
    Disconnected,

    /** The host answered, but this client has no usable credential. */
    SignInRequired,
}

/**
 * One dot for the whole app. The input strings are the transport enums' names in
 * lower case (`connected`, `recovering`, `sign_in_required`), so the policy stays
 * transport-free and identical on both clients.
 */
object ConnectionDotPolicy {
    fun classify(connection: String, authentication: String): ConnectionDotState = when {
        authentication == "sign_in_required" -> ConnectionDotState.SignInRequired
        connection == "connected" -> ConnectionDotState.Connected
        connection == "connecting" || connection == "recovering" -> ConnectionDotState.Reconnecting
        else -> ConnectionDotState.Disconnected
    }
}
