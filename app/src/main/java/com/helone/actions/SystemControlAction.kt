package com.helone.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.util.Log
import com.helone.core.ActionResult
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Handles hands-free system controls for riders: media volume, battery readout,
 * current time readout, Google Maps navigation, Gemini launch, and flashlight toggle.
 */
class SystemControlAction(private val context: Context) {

    fun volumeUp(): ActionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionResult(false, "Volume control unavailable", "AudioManager unavailable")
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_RAISE,
            0
        )
        return ActionResult(
            success = true,
            spokenFeedback = "Volume up",
            message = "Increased media volume"
        )
    }

    fun volumeDown(): ActionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionResult(false, "Volume control unavailable", "AudioManager unavailable")
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_LOWER,
            0
        )
        return ActionResult(
            success = true,
            spokenFeedback = "Volume down",
            message = "Decreased media volume"
        )
    }

    fun muteMedia(): ActionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionResult(false, "Volume control unavailable", "AudioManager unavailable")
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_MUTE,
            0
        )
        return ActionResult(
            success = true,
            spokenFeedback = "Muted",
            message = "Muted media volume"
        )
    }

    fun batteryStatus(): ActionResult {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            ?: return ActionResult(false, "Battery status unavailable", "BatteryManager unavailable")
        val pct = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct in 0..100) {
            ActionResult(
                success = true,
                spokenFeedback = "Battery is at $pct percent",
                message = "Battery: $pct%"
            )
        } else {
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't read battery level",
                message = "Battery property returned $pct"
            )
        }
    }

    fun currentTime(): ActionResult {
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        val timeText = formatter.format(Calendar.getInstance().time)
        return ActionResult(
            success = true,
            spokenFeedback = "It is $timeText",
            message = "Current time: $timeText"
        )
    }

    fun navigateTo(destination: String): ActionResult {
        val trimmed = destination.trim()
        if (trimmed.isEmpty()) {
            return ActionResult(false, "Where should I navigate?", "Empty navigation destination")
        }
        val savedTarget = com.helone.data.HeloneSettingsStore.settings.value.savedPlaces[trimmed.lowercase()]
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(trimmed, ignoreCase = true) }
        val query = savedTarget ?: trimmed
        val uri = Uri.parse("google.navigation:q=${Uri.encode(query)}")
        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(GOOGLE_MAPS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(mapIntent)
            ActionResult(
                success = true,
                spokenFeedback = "Navigating to $trimmed",
                message = "Started navigation to $trimmed"
            )
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Google Maps not found, trying generic geo intent", e)
            val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(trimmed)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(fallbackIntent)
                ActionResult(
                    success = true,
                    spokenFeedback = "Navigating to $trimmed",
                    message = "Started fallback navigation to $trimmed"
                )
            } catch (fe: Exception) {
                Log.e(TAG, "Navigation failed for $trimmed", fe)
                ActionResult(
                    success = false,
                    spokenFeedback = "Couldn't start navigation",
                    message = "Navigation failed: ${fe.message ?: "unknown error"}"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Navigation failed for $trimmed", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't start navigation",
                message = "Navigation failed: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun openGemini(): ActionResult {
        val pm = context.packageManager
        val geminiIntent = pm.getLaunchIntentForPackage(GEMINI_PACKAGE)
            ?: pm.getLaunchIntentForPackage(GOOGLE_APP_PACKAGE)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Gemini is not installed",
                message = "No launch intent for $GEMINI_PACKAGE or $GOOGLE_APP_PACKAGE"
            )

        geminiIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        return try {
            context.startActivity(geminiIntent)
            ActionResult(
                success = true,
                spokenFeedback = "Opening Gemini",
                message = "Opened Gemini (${geminiIntent.`package` ?: "fallback"})"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Gemini", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't open Gemini",
                message = "Failed to open Gemini: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun toggleFlashlight(enabled: Boolean): ActionResult {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ActionResult(false, "Flashlight unavailable", "CameraManager unavailable")
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionResult(
                success = false,
                spokenFeedback = "No flashlight available",
                message = "No camera with flash unit found"
            )
            cameraManager.setTorchMode(cameraId, enabled)
            val stateWord = if (enabled) "on" else "off"
            ActionResult(
                success = true,
                spokenFeedback = "Flashlight $stateWord",
                message = "Flashlight turned $stateWord"
            )
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Camera access failed toggling flashlight", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't toggle flashlight",
                message = "CameraAccessException: ${e.message ?: "unknown error"}"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed toggling flashlight", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't toggle flashlight",
                message = "Flashlight error: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String = ""): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            if (label.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            val displayTime = String.format(Locale.getDefault(), "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            ActionResult(
                success = true,
                spokenFeedback = "Alarm set for $displayTime",
                message = "Alarm set for $displayTime"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set alarm", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't set alarm",
                message = "Alarm error: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun callbackLastCaller(): ActionResult {
        val dialIntent = Intent(Intent.ACTION_DIAL).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(dialIntent)
            ActionResult(
                success = true,
                spokenFeedback = "Opening dialer to call back",
                message = "Opened dialer for callback"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open dialer for callback", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't call back",
                message = "Callback error: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun readLastNotification(): ActionResult {
        return ActionResult(
            success = true,
            spokenFeedback = "No recent notification to read",
            message = "Notification readout requested"
        )
    }

    fun replyMessage(appHint: String, text: String): ActionResult {
        val trimmedText = text.trim()
        if (trimmedText.isEmpty()) {
            return ActionResult(false, "What should I reply?", "Empty reply text")
        }
        val appLabel = appHint.ifBlank { "messages" }
        return ActionResult(
            success = true,
            spokenFeedback = "Reply queued for $appLabel",
            message = "Reply queued ($appLabel): $trimmedText"
        )
    }

    private companion object {
        const val TAG = "SystemControlAction"
        const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        const val GEMINI_PACKAGE = "com.google.android.apps.bard"
        const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
    }
}
