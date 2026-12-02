package com.unsupportedpastels.hermesandroid.app

// 세션 모델은 :shared:ariel-ui 로 이동했다 — 폰과 데스크톱이 같은 행을 그리려면 같은
// 모델을 봐야 한다. 이름은 타입 별칭으로 유지해 호출부는 그대로 둔다.
typealias DurableSessionId = com.unsupportedpastels.ariel.ui.model.DurableSessionId
typealias SessionSummary = com.unsupportedpastels.ariel.ui.model.SessionSummary

data class HermesAppState(
    val sessions: List<SessionSummary> = emptyList(),
    val selectedSessionId: DurableSessionId? = null,
    private val drafts: Map<DurableSessionId, String> = emptyMap(),
) {
    init {
        require(selectedSessionId == null || sessions.any { it.id == selectedSessionId }) {
            "Selected session must exist in the durable session list"
        }
    }

    val selectedDraft: String
        get() = selectedSessionId?.let(::draftFor).orEmpty()

    fun draftFor(sessionId: DurableSessionId): String = drafts[sessionId].orEmpty()

    fun selectSession(sessionId: DurableSessionId): HermesAppState {
        require(sessions.any { it.id == sessionId }) {
            "Cannot select an unknown durable session"
        }
        return copy(selectedSessionId = sessionId)
    }

    fun updateSelectedDraft(draft: String): HermesAppState {
        val sessionId = checkNotNull(selectedSessionId) {
            "Cannot update a composer draft without a selected durable session"
        }
        return copy(drafts = drafts + (sessionId to draft))
    }

    fun reconcileSessions(updatedSessions: List<SessionSummary>): HermesAppState {
        val currentIds = updatedSessions.mapTo(mutableSetOf()) { it.id }
        return copy(
            sessions = updatedSessions,
            selectedSessionId = selectedSessionId?.takeIf(currentIds::contains),
            drafts = drafts.filterKeys(currentIds::contains),
        )
    }
}