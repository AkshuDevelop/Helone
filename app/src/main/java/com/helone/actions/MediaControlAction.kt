package com.helone.actions

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import com.helone.core.ActionResult

/**
 * Controls music playback, relative seeking, and voice song/genre search across active
 * media apps (Mochy, BitChord, YouTube, etc.) via [MediaSessionManager] with [AudioManager]
 * media key fallback.
 */
class MediaControlAction(private val context: Context) {

    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val mediaSessionManager: MediaSessionManager? =
        context.getSystemService(MediaSessionManager::class.java)

    fun nextTrack(): ActionResult {
        val controller = findActiveExternalController()
        if (controller != null) {
            return try {
                controller.transportControls.skipToNext()
                ActionResult(true, "Next song", "Skipped to next track (${controller.packageName})")
            } catch (e: Exception) {
                Log.w(TAG, "skipToNext via MediaController failed, falling back to key event", e)
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next song", "Next track")
            }
        }
        return dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next song", "Next track")
    }

    fun previousTrack(): ActionResult {
        val controller = findActiveExternalController()
        if (controller != null) {
            return try {
                controller.transportControls.skipToPrevious()
                ActionResult(true, "Previous song", "Skipped to previous track (${controller.packageName})")
            } catch (e: Exception) {
                Log.w(TAG, "skipToPrevious via MediaController failed, falling back to key event", e)
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous song", "Previous track")
            }
        }
        return dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous song", "Previous track")
    }

    fun playPause(): ActionResult {
        val controller = findActiveExternalController()
        if (controller != null) {
            val state = controller.playbackState?.state
            return if (state == PlaybackState.STATE_PLAYING) {
                pause()
            } else {
                resume()
            }
        }
        return dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled playback", "Toggled playback")
    }

    fun pause(): ActionResult {
        val controller = findActiveExternalController()
        if (controller != null) {
            return try {
                controller.transportControls.pause()
                ActionResult(true, "Paused", "Paused (${controller.packageName})")
            } catch (e: Exception) {
                Log.w(TAG, "pause via MediaController failed, falling back to key event", e)
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused", "Paused")
            }
        }
        return dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused", "Paused")
    }

    fun resume(): ActionResult {
        val controller = findActiveExternalController()
        if (controller != null) {
            return try {
                controller.transportControls.play()
                ActionResult(true, "Playing", "Resumed (${controller.packageName})")
            } catch (e: Exception) {
                Log.w(TAG, "play via MediaController failed, falling back to key event", e)
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Playing", "Playing")
            }
        }
        return dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Playing", "Playing")
    }

    fun seekRelative(deltaSeconds: Int): ActionResult {
        val controller = findActiveExternalController()
            ?: return ActionResult(
                success = false,
                spokenFeedback = "No active player",
                message = "No active media session to seek (enable Notification Access)"
            )

        val playbackState = controller.playbackState
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Cannot seek",
                message = "Active media session has no playback state"
            )

        var currentPosMs = playbackState.position.coerceAtLeast(0L)
        if (playbackState.state == PlaybackState.STATE_PLAYING && playbackState.lastPositionUpdateTime > 0L) {
            val elapsedMs = (SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime)
                .coerceAtLeast(0L)
            currentPosMs += (elapsedMs * playbackState.playbackSpeed).toLong()
        }

        val targetPosMs = (currentPosMs + deltaSeconds * 1_000L).coerceAtLeast(0L)
        return try {
            controller.transportControls.seekTo(targetPosMs)
            val feedback = if (deltaSeconds < 0) {
                "Rewound ${-deltaSeconds} seconds"
            } else {
                "Forwarded $deltaSeconds seconds"
            }
            ActionResult(true, feedback, "$feedback (${controller.packageName})")
        } catch (e: Exception) {
            Log.e(TAG, "seekTo failed", e)
            ActionResult(false, "Cannot seek", "Seek failed: ${e.message ?: "unknown error"}")
        }
    }

    fun playQuery(query: String): ActionResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return ActionResult(false, "Say a song name", "Empty play query")
        }

        val activePkg = findActiveExternalController()?.packageName
        val candidateIntents = buildList {
            if (!activePkg.isNullOrBlank()) {
                add(buildMediaSearchIntent(cleanQuery, activePkg))
            }
            add(buildMediaSearchIntent(cleanQuery, null))
        }

        for (intent in candidateIntents) {
            try {
                context.startActivity(intent)
                return ActionResult(
                    success = true,
                    spokenFeedback = "Playing $cleanQuery",
                    message = "Requested playback for '$cleanQuery'"
                )
            } catch (_: ActivityNotFoundException) {
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException launching media search", e)
            } catch (e: Exception) {
                Log.w(TAG, "Failed launching media search", e)
            }
        }

        return ActionResult(
            success = false,
            spokenFeedback = "Couldn't play $cleanQuery",
            message = "No media app handled search for '$cleanQuery'"
        )
    }

    private fun buildMediaSearchIntent(query: String, targetPackage: String?): Intent {
        return Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.item/*")
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    private fun findActiveExternalController(): MediaController? {
        val manager = mediaSessionManager ?: return null
        val listenerComponent = ComponentName(context.packageName, NOTIFICATION_LISTENER_CLASS)
        val sessions = try {
            manager.getActiveSessions(listenerComponent)
        } catch (e: SecurityException) {
            Log.d(TAG, "Notification Access not granted for MediaSessionManager.getActiveSessions", e)
            return null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query active media sessions", e)
            return null
        }

        val external = sessions.filter { it.packageName != context.packageName }
        return external.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: external.firstOrNull()
    }

    private fun dispatchMediaKey(keyCode: Int, spoken: String, logMsg: String): ActionResult {
        val manager = audioManager
            ?: return ActionResult(false, "Audio unavailable", "AudioManager unavailable")

        return try {
            val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val upEvent = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            manager.dispatchMediaKeyEvent(downEvent)
            manager.dispatchMediaKeyEvent(upEvent)
            ActionResult(true, spoken, logMsg)
        } catch (e: Exception) {
            Log.e(TAG, "Failed dispatching media key $keyCode", e)
            ActionResult(false, "Media control failed", "Media key error: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "MediaControlAction"
        const val NOTIFICATION_LISTENER_CLASS = "com.helone.service.AgentNotificationListener"
    }
}
