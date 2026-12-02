package com.unsupportedpastels.ariel.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 첫 실행 화면: 서버 주소·토큰·프로필을 받아 파일에 저장한다(환경변수는 대체재로 남는다). */
@Composable
internal fun DesktopSetupForm(initial: DesktopSettings, onSave: (DesktopSettings) -> Unit) {
    var server by remember(initial) { mutableStateOf(initial.server.orEmpty()) }
    var token by remember(initial) { mutableStateOf(initial.token.orEmpty()) }
    var profile by remember(initial) { mutableStateOf(initial.profile) }

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("ariel 연결 설정", style = MaterialTheme.typography.headlineSmall)
        Text(
            "서버 주소와 접속 토큰은 이 PC 에만 저장됩니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("서버 주소") },
            placeholder = { Text("https://your-host") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("접속 토큰") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        )
        OutlinedTextField(
            value = profile,
            onValueChange = { profile = it },
            label = { Text("프로필") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSave(
                        DesktopSettings(
                            server = server.trim().ifBlank { null },
                            token = token.trim().ifBlank { null },
                            profile = profile.trim().ifBlank { "default" },
                        ),
                    )
                },
                enabled = server.isNotBlank() && token.isNotBlank(),
            ) {
                Text("저장하고 연결")
            }
        }
    }
}
