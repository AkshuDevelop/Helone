package com.helone.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.helone.core.ActionResult
import com.helone.core.DeviceActionRunner
import com.helone.core.VoiceIntent

/**
 * Launches installed applications by package name from background/service contexts.
 * Relies on `SYSTEM_ALERT_WINDOW` permission to bypass Android 14/15 Background Activity Launch
 * restrictions during motorcycle rides.
 */
class AppLauncherAction(private val context: Context) {

    /**
     * Resolves the launcher intent for [packageName] and starts it in a new task.
     */
    fun launchApp(packageName: String, label: String): ActionResult {
        val displayName = label.ifBlank { packageName }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Couldn't open $displayName",
                message = "No launch intent found for $packageName"
            )

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )

        return try {
            context.startActivity(launchIntent)
            ActionResult(
                success = true,
                spokenFeedback = "Opening $displayName",
                message = "Opened $displayName ($packageName)"
            )
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "Activity not found for $packageName", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't open $displayName",
                message = "Activity not found for $displayName"
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException launching $packageName", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't open $displayName",
                message = "Permission denied launching $displayName"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch $packageName", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't open $displayName",
                message = "Failed to open $displayName: ${e.message ?: "unknown error"}"
            )
        }
    }

    private companion object {
        const val TAG = "AppLauncherAction"
    }
}

/**
 * Default [DeviceActionRunner] dispatching parsed [VoiceIntent] commands to [AppLauncherAction]
 * and [CallControlAction].
 */
class HeloneDeviceActionRunner(
    private val appLauncher: AppLauncherAction,
    private val callControl: CallControlAction,
    private val callContact: CallContactAction,
    private val mediaControl: MediaControlAction,
    private val systemControl: SystemControlAction? = null
) : DeviceActionRunner {

    override suspend fun execute(intent: VoiceIntent): ActionResult = when (intent) {
        is VoiceIntent.OpenApp -> appLauncher.launchApp(intent.packageName, intent.label)
        is VoiceIntent.CallContact -> callContact.callContact(intent.query)
        VoiceIntent.AnswerCall -> callControl.answerCall()
        VoiceIntent.DeclineCall -> callControl.declineCall()
        VoiceIntent.EndCall -> callControl.endCall()
        VoiceIntent.NextTrack -> mediaControl.nextTrack()
        VoiceIntent.PreviousTrack -> mediaControl.previousTrack()
        VoiceIntent.PlayPauseMedia -> mediaControl.playPause()
        VoiceIntent.PauseMedia -> mediaControl.pause()
        VoiceIntent.ResumeMedia -> mediaControl.resume()
        is VoiceIntent.SeekRelative -> mediaControl.seekRelative(intent.deltaSeconds)
        is VoiceIntent.PlayQuery -> mediaControl.playQuery(intent.query)
        VoiceIntent.StayListening -> ActionResult(success = true, spokenFeedback = "Stay listening", message = "Stay listening")
        VoiceIntent.MusicMode -> ActionResult(success = true, spokenFeedback = "Music mode", message = "Music mode")
        VoiceIntent.VolumeUp -> systemControl?.volumeUp() ?: systemUnavailable("Volume up")
        VoiceIntent.VolumeDown -> systemControl?.volumeDown() ?: systemUnavailable("Volume down")
        VoiceIntent.MuteMedia -> systemControl?.muteMedia() ?: systemUnavailable("Mute media")
        VoiceIntent.BatteryStatus -> systemControl?.batteryStatus() ?: systemUnavailable("Battery status")
        VoiceIntent.CurrentTime -> systemControl?.currentTime() ?: systemUnavailable("Current time")
        is VoiceIntent.NavigateTo -> systemControl?.navigateTo(intent.destination) ?: systemUnavailable("Navigation")
        VoiceIntent.OpenGemini -> systemControl?.openGemini() ?: systemUnavailable("Gemini")
        is VoiceIntent.ToggleFlashlight -> systemControl?.toggleFlashlight(intent.enabled) ?: systemUnavailable("Flashlight")
        is VoiceIntent.SetAlarm -> systemControl?.setAlarm(intent.hour, intent.minute, intent.label) ?: systemUnavailable("Set alarm")
        VoiceIntent.CallbackLastCaller -> systemControl?.callbackLastCaller() ?: systemUnavailable("Callback last caller")
        VoiceIntent.ReadLastNotification -> systemControl?.readLastNotification() ?: systemUnavailable("Read notification")
        is VoiceIntent.ReplyMessage -> systemControl?.replyMessage(intent.appHint, intent.text) ?: systemUnavailable("Reply message")
        VoiceIntent.Cancel -> ActionResult(
            success = true,
            spokenFeedback = "Cancelled",
            message = "Cancelled"
        )
        VoiceIntent.Unknown -> ActionResult(
            success = false,
            spokenFeedback = "Didn't catch that",
            message = "Unknown command"
        )
    }

    private fun systemUnavailable(feature: String) = ActionResult(
        success = false,
        spokenFeedback = "$feature is unavailable",
        message = "SystemControlAction not configured for $feature"
    )
}
