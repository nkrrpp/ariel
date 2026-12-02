package com.unsupportedpastels.hermesandroid.ui

// 마크다운에 실린 원격 미디어 URL 은 https + 공인 호스트만 허용한다(SSRF·로컬 파일 노출 방지).
// 앱(RemoteMediaImage)과 공유 화면이 같은 규칙을 쓰도록 여기 한 사본만 둔다.
public fun validateRemoteMediaUrl(value: String): Boolean {
    if (!value.startsWith("https://", ignoreCase = true)) return false
    val rest = value.substring("https://".length)
    if (rest.isEmpty()) return false
    if ('#' in rest) return false
    val authority = rest.substringBefore('/').substringBefore('?')
    if (authority.isEmpty()) return false
    if ('@' in authority) return false
    val bracketed = authority.startsWith("[")
    val host = if (bracketed) authority.substringBefore(']').removePrefix("[") else authority.substringBefore(':')
    val port = if (bracketed) "" else authority.substringAfter(':', "")
    if (port.isNotEmpty() && port != "443") return false
    if (host.isBlank()) return false
    val lower = host.lowercase()
    if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) return false
    if (':' in host) return false
    if (lower.all { it.isDigit() || it == '.' }) return false
    return true
}

public fun validateGatewayVideoPath(value: String): Boolean =
    com.unsupportedpastels.ariel.core.artifacts.ManagedVideoPolicy.isManagedVideoPath(value)

public fun validateGatewayMediaPath(value: String): Boolean =
    com.unsupportedpastels.ariel.core.artifacts.ManagedImagePolicy.isManagedImagePath(value)

public fun formatPercent(value: Double): String {
    val rounded = kotlin.math.round(value * 10.0) / 10.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}
