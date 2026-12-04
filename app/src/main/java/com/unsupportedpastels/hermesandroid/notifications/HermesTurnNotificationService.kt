package com.unsupportedpastels.hermesandroid.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.unsupportedpastels.hermesandroid.MainActivity
import com.unsupportedpastels.hermesandroid.R
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.mercury.core.notifications.ConnectionAnchorTextPolicy
import com.unsupportedpastels.mercury.core.notifications.NotificationInputKind
import com.unsupportedpastels.mercury.core.notifications.NotificationTextPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

interface TurnNotificationController {
    fun turnStarted(sessionId: DurableSessionId, title: String, activeCount: Int)
    fun activeCountChanged(activeCount: Int)
    fun approvalRequired(sessionId: DurableSessionId, title: String, preview: String)
    fun clarificationRequired(sessionId: DurableSessionId, title: String, preview: String)
    fun unsupportedInputRequired(sessionId: DurableSessionId, title: String, preview: String)
    fun turnCompleted(sessionId: DurableSessionId, title: String, text: String, status: String?)
}

internal object NoOpTurnNotificationController : TurnNotificationController {
    override fun turnStarted(sessionId: DurableSessionId, title: String, activeCount: Int) = Unit
    override fun activeCountChanged(activeCount: Int) = Unit
    override fun approvalRequired(sessionId: DurableSessionId, title: String, preview: String) = Unit
    override fun clarificationRequired(sessionId: DurableSessionId, title: String, preview: String) = Unit
    override fun unsupportedInputRequired(sessionId: DurableSessionId, title: String, preview: String) = Unit
    override fun turnCompleted(sessionId: DurableSessionId, title: String, text: String, status: String?) = Unit
}

internal class AndroidTurnNotificationController(
    private val context: Context,
) : TurnNotificationController {
    override fun turnStarted(sessionId: DurableSessionId, title: String, activeCount: Int) =
        publishActiveCount(activeCount)

    override fun activeCountChanged(activeCount: Int) = publishActiveCount(activeCount)

    override fun approvalRequired(sessionId: DurableSessionId, title: String, preview: String) =
        SessionNotificationPoster.postInput(
            context, NotificationTextPolicy.inputHeading(NotificationInputKind.APPROVAL), sessionId, title, preview)

    override fun clarificationRequired(sessionId: DurableSessionId, title: String, preview: String) =
        SessionNotificationPoster.postInput(
            context, NotificationTextPolicy.inputHeading(NotificationInputKind.CLARIFICATION), sessionId, title, preview)

    override fun unsupportedInputRequired(sessionId: DurableSessionId, title: String, preview: String) =
        SessionNotificationPoster.postInput(
            context, NotificationTextPolicy.inputHeading(NotificationInputKind.SECURE_INPUT), sessionId, title, preview)

    override fun turnCompleted(sessionId: DurableSessionId, title: String, text: String, status: String?) =
        SessionNotificationPoster.postCompletion(context, sessionId, title, text, status)

    /**
     * Starts, updates, or stops the foreground service that anchors the ongoing
     * "Hermes is working" notification. Turns can begin while the app is a cached
     * background process (resume of a turn started elsewhere, `/loop` iterations),
     * where a service start is denied on API 31+. That denial must degrade to
     * "no ongoing notification" — never crash the event collector; the next
     * count publish from the foreground re-establishes the service.
     */
    private fun publishActiveCount(activeCount: Int) {
        // The service renders from this registry; the intent below only wakes it
        // when this process does not own a running service yet.
        ConnectionAnchorRegistry.publishActiveCount(activeCount)
        val intent = serviceIntent(HermesTurnNotificationService.ACTION_COUNT)
            .putExtra(HermesTurnNotificationService.EXTRA_COUNT, activeCount)
        try {
            if (activeCount > 0) {
                context.startForegroundService(intent)
            } else {
                // Stop path: if the foreground service is running, plain starts are
                // permitted; if it is not running there is nothing to stop.
                context.startService(intent)
            }
        } catch (_: IllegalStateException) {
            // Background start denied (includes ForegroundServiceStartNotAllowedException).
        }
    }

    private fun serviceIntent(action: String) =
        Intent(context, HermesTurnNotificationService::class.java).setAction(action)
}

/**
 * Posts per-session attention/completion notifications directly from the app
 * process. Posting a notification does not require a service, so these paths
 * work identically from foreground and background.
 */
internal object SessionNotificationPoster {
    /** Channels exist once per process; avoids a binder call on every post. */
    private var channelsEnsured = false

    fun postInput(
        context: Context,
        heading: String,
        sessionId: DurableSessionId,
        title: String,
        preview: String,
    ) {
        postSessionNotification(
            context = context,
            sessionId = sessionId,
            kind = INPUT_KIND,
            channel = CHANNEL_ATTENTION,
            heading = heading,
            title = title,
            body = NotificationTextPolicy.inputPreview(preview),
            highPriority = true,
        )
    }

    fun postCompletion(
        context: Context,
        sessionId: DurableSessionId,
        title: String,
        text: String,
        status: String?,
    ) {
        val heading = NotificationTextPolicy.completionHeading(
            NotificationTextPolicy.completionStatusFromWire(status),
        )
        // A completion supersedes the attention ping for the same session.
        notificationManager(context).cancel(notificationId(sessionId.value, INPUT_KIND))
        postSessionNotification(
            context = context,
            sessionId = sessionId,
            kind = COMPLETE_KIND,
            channel = CHANNEL_COMPLETE,
            heading = heading,
            title = title,
            body = finalResponsePreview(text),
            highPriority = false,
        )
    }

    /**
     * One builder for both kinds: reply, mute, and open are always the same
     * three actions, and the visibility/mute gate is decided in one place.
     */
    private fun postSessionNotification(
        context: Context,
        sessionId: DurableSessionId,
        kind: Int,
        channel: String,
        heading: String,
        title: String,
        body: String,
        highPriority: Boolean,
    ) {
        val manager = notificationManager(context)
        val allowed = shouldPostSessionNotification(
            sessionId,
            SessionNotificationVisibilityRegistry.states.value,
        ) && !SessionNotificationMute.isMuted(context, sessionId)
        if (!allowed) {
            manager.cancel(notificationId(sessionId.value, kind))
            return
        }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(heading)
            .setSubText(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(context, sessionId.value))
            .addAction(replyAction(context, sessionId, kind))
            .addAction(muteAction(context, sessionId))
            .addAction(
                0,
                context.getString(R.string.notification_action_open),
                openAppIntent(context, sessionId.value),
            )
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (highPriority) builder.setPriority(NotificationCompat.PRIORITY_HIGH)
        manager.notify(notificationId(sessionId.value, kind), builder.build())
    }

    fun cancelSession(context: Context, sessionId: DurableSessionId) {
        val manager = notificationManager(context)
        manager.cancel(notificationId(sessionId.value, INPUT_KIND))
        manager.cancel(notificationId(sessionId.value, COMPLETE_KIND))
    }

    /**
     * Watch alerts are deliberately outside the per-session mute and visibility
     * gates: a watch exists precisely to reach the user when they are not
     * looking at the session.
     */
    fun postWatchComplete(
        context: Context,
        watchNotificationId: Int,
        sessionId: DurableSessionId?,
        title: String,
        body: String,
    ) {
        postWatch(context, watchNotificationId, sessionId, CHANNEL_WATCH, title, body)
    }

    fun postWatchError(
        context: Context,
        watchNotificationId: Int,
        sessionId: DurableSessionId?,
        title: String,
        body: String,
    ) {
        postWatch(context, watchNotificationId, sessionId, CHANNEL_ERROR, title, body)
    }

    private fun postWatch(
        context: Context,
        notificationId: Int,
        sessionId: DurableSessionId?,
        channel: String,
        title: String,
        body: String,
    ) {
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(context, sessionId?.value))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        notificationManager(context).notify(notificationId, builder.build())
    }

    /**
     * The single ongoing slot shared by running turns and the idle connection
     * anchor. Text comes from the shared core policy so iOS can mirror it.
     */
    internal fun anchorNotification(context: Context, state: ConnectionAnchorState): Notification =
        NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(ConnectionAnchorTextPolicy.title(state.activeCount, state.connected))
            .setContentText(ConnectionAnchorTextPolicy.text(state.activeCount, state.connected, state.serverLabel))
            .setContentIntent(openAppIntent(context, null))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

    private fun notificationManager(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        ensureChannels(manager, context.applicationContext)
        return manager
    }

    /** Channel creation only; used by the service before it posts anything. */
    internal fun ensureChannels(context: Context) {
        ensureChannels(context.getSystemService(NotificationManager::class.java), context.applicationContext)
    }

    private fun ensureChannels(manager: NotificationManager, context: Context) {
        // Channel creation is a binder call; every post would otherwise repeat it.
        if (channelsEnsured) return
        channelsEnsured = true
        manager.createNotificationChannels(listOf(
            NotificationChannel(
                CHANNEL_ACTIVE,
                context.getString(R.string.notification_channel_active),
                NotificationManager.IMPORTANCE_LOW,
            ),
            NotificationChannel(
                CHANNEL_ATTENTION,
                context.getString(R.string.notification_channel_attention),
                NotificationManager.IMPORTANCE_HIGH,
            ),
            NotificationChannel(
                CHANNEL_COMPLETE,
                context.getString(R.string.notification_channel_complete),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
            NotificationChannel(
                CHANNEL_ERROR,
                context.getString(R.string.notification_channel_error),
                NotificationManager.IMPORTANCE_HIGH,
            ),
            NotificationChannel(
                CHANNEL_WATCH,
                context.getString(R.string.notification_channel_watch),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        ))
    }

    private fun notificationId(sessionId: String, kind: Int): Int = 31 * sessionId.hashCode() + kind

    /**
     * Inline reply action. Mutable on purpose: RemoteInput results are attached
     * to the broadcast by the system, which needs a mutable PendingIntent. The
     * intent is explicit, so no other app can deliver to this receiver.
     */
    private fun replyAction(context: Context, sessionId: DurableSessionId, kind: Int): NotificationCompat.Action {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId(sessionId.value, kind),
            SessionReplyReceiver.intent(context, sessionId, NotificationReplyRegistry.newRequestId()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val remoteInput = RemoteInput.Builder(SessionReplyReceiver.KEY_REPLY)
            .setLabel(context.getString(R.string.notification_action_reply))
            .build()
        return NotificationCompat.Action.Builder(0, context.getString(R.string.notification_action_reply), pendingIntent)
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()
    }

    /** Mute this session for the work day; a mute that silently expires beats one nobody turns off. */
    private fun muteAction(context: Context, sessionId: DurableSessionId): NotificationCompat.Action {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId(sessionId.value, MUTE_KIND),
            SessionMuteReceiver.intent(context, sessionId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            0,
            context.getString(R.string.notification_action_mute),
            pendingIntent,
        ).build()
    }

    private fun openAppIntent(context: Context, sessionId: String?): PendingIntent {
        if (sessionId == null) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return PendingIntent.getActivity(
            context,
            sessionId.hashCode(),
            notificationTapIntent(context, sessionId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val CHANNEL_ACTIVE = "hermes_active_tasks"
    private const val CHANNEL_ATTENTION = "hermes_task_attention"
    private const val CHANNEL_COMPLETE = "hermes_task_complete"
    private const val CHANNEL_ERROR = "ariel_error_alerts"
    private const val CHANNEL_WATCH = "ariel_watch_notices"
    private const val INPUT_KIND = 1
    private const val COMPLETE_KIND = 2
    private const val MUTE_KIND = 3
}

/**
 * Foreground-service anchor for the single ongoing notification: running
 * turns while the user is away, and the idle "connected / reconnecting"
 * status that keeps this process (and its live socket) alive in the
 * background. Per-session notifications are posted by
 * [SessionNotificationPoster] without going through this service.
 */
class HermesTurnNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var renderJob: Job? = null
    private var inForeground = false
    private var lastRendered: ConnectionAnchorState? = null

    override fun onCreate() {
        super.onCreate()
        SessionNotificationPoster.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAnchor()
            return START_NOT_STICKY
        }
        // A sticky restart arrives with a null intent and an empty registry;
        // recover the device-local switch so the anchor keeps holding the
        // process instead of silently disappearing after an OEM kill.
        if (intent == null) {
            ConnectionAnchorRegistry.publishEnabled(BackgroundConnectionPreference.get(this).current())
        }
        when (intent?.action) {
            ACTION_START, ACTION_COUNT -> ConnectionAnchorRegistry.publishActiveCount(
                intent?.getIntExtra(EXTRA_COUNT, 0) ?: 0,
            )
            ACTION_ANCHOR -> Unit
        }
        val state = ConnectionAnchorRegistry.states.value
        if (!state.enabled && state.activeCount == 0) {
            stopAnchor()
            return START_NOT_STICKY
        }
        render(state)
        observeStates()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        renderJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun observeStates() {
        if (renderJob != null) return
        renderJob = scope.launch {
            ConnectionAnchorRegistry.states.collect { state -> render(state) }
        }
    }

    private fun render(state: ConnectionAnchorState) {
        if (!state.enabled && state.activeCount == 0) {
            stopAnchor()
            return
        }
        // Registry emissions are cheap and frequent; only a visible text change
        // needs a new foreground notification.
        if (state == lastRendered && inForeground) return
        lastRendered = state
        startForeground(
            ONGOING_NOTIFICATION_ID,
            SessionNotificationPoster.anchorNotification(this, state),
        )
        inForeground = true
    }

    private fun stopAnchor() {
        renderJob?.cancel()
        renderJob = null
        lastRendered = null
        if (inForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    companion object {
        private const val ONGOING_NOTIFICATION_ID = 4100

        internal const val EXTRA_COUNT = "active_count"
        internal const val ACTION_START = "com.unsupportedpastels.hermesandroid.notifications.START"
        internal const val ACTION_COUNT = "com.unsupportedpastels.hermesandroid.notifications.COUNT"
        internal const val ACTION_ANCHOR = "com.unsupportedpastels.hermesandroid.notifications.ANCHOR"
        internal const val ACTION_STOP = "com.unsupportedpastels.hermesandroid.notifications.STOP"

        /**
         * Starts the anchor when the user has it enabled, or stops it when they
         * have not. Safe to call from every foreground transition.
         */
        internal fun syncAnchor(context: Context, enabled: Boolean) {
            ConnectionAnchorRegistry.publishEnabled(enabled)
            val intent = Intent(context, HermesTurnNotificationService::class.java)
                .setAction(if (enabled) ACTION_ANCHOR else ACTION_STOP)
            try {
                if (enabled) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: IllegalStateException) {
                // Background start denied; the next foreground transition retries.
            }
        }
    }
}

internal fun synchronizeVisibleSessionNotifications(context: Context) {
    val visibility = SessionNotificationVisibilityRegistry.states.value
    val sessionId = visibility.visibleSessionId ?: return
    if (!shouldPostSessionNotification(sessionId, visibility)) {
        SessionNotificationPoster.cancelSession(context, sessionId)
    }
}
