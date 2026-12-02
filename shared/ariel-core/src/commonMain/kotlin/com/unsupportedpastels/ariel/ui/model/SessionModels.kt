package com.unsupportedpastels.ariel.ui.model

import com.unsupportedpastels.ariel.core.files.RelayFoldersContract
import kotlinx.serialization.Serializable

// 앱과 데스크톱이 같은 세션 행 모델을 쓴다. 안드로이드 쪽은 이 타입을 typealias 로
// 그대로 참조하므로 호출부는 바뀌지 않는다.
@Serializable
@JvmInline
public value class DurableSessionId(public val value: String) {
    init {
        require(value.isNotBlank()) { "Durable session ID must not be blank" }
    }
}

@Serializable
@JvmInline
public value class ProjectId(public val value: String) {
    init {
        require(value.isNotBlank()) { "Project ID must not be blank" }
        require(value.length <= MAX_LENGTH) { "Project ID is too long" }
    }

    public companion object { public const val MAX_LENGTH: Int = 256 }
}

public data class SessionSummary(
    public val id: DurableSessionId,
    public val title: String,
    public val projectId: ProjectId? = null,
    public val workspacePath: String? = null,
    public val isLocalDraft: Boolean = false,
    public val preview: String? = null,
    public val lastActiveEpochSeconds: Double? = null,
    public val messageCount: Int? = null,
    public val model: String? = null,
    public val provider: String? = null,
    public val profile: String? = null,
    public val pinned: Boolean = false,
    public val archived: Boolean = false,
    /** /api/sessions/{id} write fence: the row's revision and runtime generation. */
    public val runtimeRevision: Long? = null,
    public val runtimeGeneration: Long? = null,
)

public fun validProjectWorkspacePath(path: String?): String? =
    RelayFoldersContract.validPath(path)
