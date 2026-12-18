package com.helone.service

import android.Manifest
import android.app.Notification
import android.app.Person
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.ContextCompat
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens for incoming call notifications from ODialer (`com.oplus.dialer`) and standard
 * Android dialer / InCallUI packages, deduplicates updates, and forwards caller info to
 * [VoiceAgentForegroundService].
 */
class AgentNotificationListener : NotificationListenerService() {

    private val activeCallKeys = ConcurrentHashMap.newKeySet<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in DIALER_PACKAGES) return

        val notification = sbn.notification ?: return
        if (!isIncomingCallNotification(notification)) return

        if (!canForwardCallEvent()) {
            Log.d(TAG, "Ignoring incoming call notification: service not running and overlay/mic permissions missing")
            return
        }

        val key = sbn.key ?: "${sbn.packageName}:${sbn.id}"
        if (!activeCallKeys.add(key)) {
            return
        }

        val callerName = extractCallerName(notification)
        Log.i(TAG, "Incoming call detected from ${sbn.packageName}: $callerName")

        val intent = Intent(this, VoiceAgentForegroundService::class.java).apply {
            action = HeloneServiceActions.ACTION_INCOMING_CALL
            putExtra(HeloneServiceActions.EXTRA_CALLER_NAME, callerName)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (e: Exception) {
            activeCallKeys.remove(key)
            Log.e(TAG, "Failed to forward incoming call to VoiceAgentForegroundService", e)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val key = sbn.key ?: "${sbn.packageName}:${sbn.id}"
        if (!activeCallKeys.remove(key)) return

        if (HeloneStateStore.uiState.value.isServiceRunning) {
            val intent = Intent(this, VoiceAgentForegroundService::class.java).apply {
                action = HeloneServiceActions.ACTION_CALL_ENDED
            }
            try {
                startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to notify service of call notification removal", e)
            }
        }
    }

    private fun isIncomingCallNotification(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_CALL) {
            return true
        }
        if (notification.fullScreenIntent != null) {
            return true
        }

        val extras = notification.extras
        val template = extras?.getString(Notification.EXTRA_TEMPLATE)
        if (template == Notification.CallStyle::class.java.name) {
            return true
        }

        val hasAnswerOrDeclineAction = notification.actions?.any { action ->
            val title = action.title?.toString()?.lowercase(Locale.ROOT).orEmpty()
            CALL_ACTION_KEYWORDS.any { keyword -> title.contains(keyword) }
        } == true

        return hasAnswerOrDeclineAction
    }

    private fun extractCallerName(notification: Notification): String {
        val extras = notification.extras ?: return FALLBACK_CALLER_NAME

        val person: Person? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(Notification.EXTRA_CALL_PERSON)
        }
        val personName = person?.name?.toString()?.trim()
        if (!personName.isNullOrEmpty()) {
            return personName
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        if (!title.isNullOrEmpty()) {
            return title
        }

        return FALLBACK_CALLER_NAME
    }

    private fun canForwardCallEvent(): Boolean {
        if (HeloneStateStore.uiState.value.isServiceRunning) {
            return true
        }
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        return hasOverlay && hasMic
    }

    private companion object {
        const val TAG = "AgentNotificationListener"
        const val FALLBACK_CALLER_NAME = "unknown caller"

        val DIALER_PACKAGES = setOf(
            "com.oplus.dialer",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.incallui",
            "com.samsung.android.incallui"
        )

        val CALL_ACTION_KEYWORDS = listOf(
            "answer",
            "accept",
            "decline",
            "reject"
        )
    }
}
