package com.unsupportedpastels.hermesandroid.voice

// 전송 계층이 쓰는 음성 모델. 원래 VoiceSettingsSection.kt(UI) 안에 있었지만
// 데스크톱 셸도 같은 클라이언트를 쓰므로 모델만 여기로 꺼냈다.

/** One row from `GET /api/audio/elevenlabs/voices`. */
data class ElevenLabsVoice(
    val voiceId: String,
    val name: String,
    val label: String,
)
