package com.unsupportedpastels.hermesandroid.notifications

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.unsupportedpastels.hermesandroid.MainActivity
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Inline reply bridge for session notifications.
 *
 * The socket is owned by the activity-scoped view model, so a notification
 * receiver cannot open a connection of its own. Instead the view model
 * registers a submitter while it is alive — which, with the persistent
 * anchor service, it stays while the app sits in the background. When the
 * process was recreated there is nothing to reply through, so the receiver
 * degrades to opening the session instead of pretending the reply was sent.
 */
internal object NotificationReplyRegistry {
    private val handledRequests = ConcurrentHashMap<String, Long>()

    @Volatile
    private var submitter: ((DurableSessionId, String) -> Unit)? = null

    fun register(submit: (DurableSessionId, String) -> Unit) {
        submitter = submit
    }

    fun unregister() {
        submitter = null
    }

    /**
     * Returns true when the reply was handed to a live submitter. A repeated
     * delivery for the same request counts as handled: the user's one reply
     * must never become two prompts.
     */
    fun submit(
        sessionId: DurableSessionId,
        text: String,
        requestId: String,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        handledRequests.entries.removeIf { (_, handledAt) -> now - handledAt > HANDLED_TTL_MS }
        if (handledRequests.putIfAbsent(requestId, now) != null) return true
        val live = submitter
        if (live == null) {
            handledRequests.remove(requestId)
            return false
        }
        live(sessionId, text)
        return true
    }

    /** Unique per posted notification so a stale action cannot replay. */
    fun newRequestId(): String = UUID.randomUUID().toString()

    private const val HANDLED_TTL_MS = 10 * 60 * 1_000L
}

/** Receives the notification's inline reply and hands it to the view model. */
class SessionReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionIdValue = intent.getStringExtra(EXTRA_SESSION_ID) ?: return
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(KEY_REPLY)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) return

        val sessionId = DurableSessionId(sessionIdValue)
        val delivered = NotificationReplyRegistry.submit(sessionId, text, requestId)
        SessionNotificationPoster.cancelSession(context, sessionId)
        if (delivered) return

        // Nothing to reply through: show the session and let the user send it
        // themselves rather than dropping the text silently.
        NotificationNavigationInbox.publish(sessionId)
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    companion object {
        internal const val ACTION_REPLY = "com.unsupportedpastels.hermesandroid.notifications.REPLY"
        internal const val EXTRA_SESSION_ID = "reply_session_id"
        internal const val EXTRA_REQUEST_ID = "reply_request_id"
        internal const val KEY_REPLY = "reply_text"

        /** Broadcast intent carrying the RemoteInput result for one notification. */
        internal fun intent(context: Context, sessionId: DurableSessionId, requestId: String): Intent =
            Intent(context, SessionReplyReceiver::class.java)
                .setAction(ACTION_REPLY)
                .putExtra(EXTRA_SESSION_ID, sessionId.value)
                .putExtra(EXTRA_REQUEST_ID, requestId)
    }
}
