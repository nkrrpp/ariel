package com.unsupportedpastels.hermesandroid.relay

// 릴레이 실패 타입만 따로 꺼냈다: 공유 리듀서(:shared:ariel-gateway)가 이 둘을 쓰지만
// 실제 소켓/전송 구현(RelayTransport)은 플랫폼 조립 코드와 함께 :app 에 남는다.
enum class RelayConnectionFailure {
    Offline,
    /** The host closed the channel: this device is pending, denied, or revoked. */
    NotAuthorized,
    ProtocolViolation,
    /** The router refused the socket: the pairing's routing token is missing, expired, or invalid. */
    RoutingRejected,
    /** The router accepted the socket but no Hermes host is attached right now. */
    NoHost,
}

class RelayConnectionException(
    val failure: RelayConnectionFailure,
) : Exception("Relay connection failed")

