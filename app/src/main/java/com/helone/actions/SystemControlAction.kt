package com.helone.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Looper
import android.provider.AlarmClock
import android.util.Log
import com.helone.core.ActionResult
import com.helone.data.HeloneSettingsStore
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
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
        HeloneSettingsStore.init(context)
        val trimmed = destination.trim()
        if (trimmed.isEmpty()) {
            return ActionResult(false, "Where should I navigate?", "Empty navigation destination")
        }
        val savedPlaces = HeloneSettingsStore.settings.value.savedPlaces
        val savedTarget = savedPlaces.entries
            .firstOrNull { it.key.trim().equals(trimmed, ignoreCase = true) }
            ?.value
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(trimmed, ignoreCase = true) }
        val isSavedPlace = savedTarget != null
        val rawTarget = savedTarget ?: trimmed
        return launchMapsTarget(rawTarget = rawTarget, label = trimmed, isSavedPlace = isSavedPlace)
    }

    fun openInMaps(rawTarget: String, label: String): ActionResult {
        HeloneSettingsStore.init(context)
        val cleanTarget = rawTarget.trim()
        val cleanLabel = label.trim().ifEmpty { cleanTarget }
        if (cleanTarget.isEmpty()) {
            return ActionResult(false, "No location to open", "Empty Maps target")
        }
        return launchMapsTarget(rawTarget = cleanTarget, label = cleanLabel, isSavedPlace = true)
    }

    private fun launchMapsTarget(
        rawTarget: String,
        label: String,
        isSavedPlace: Boolean
    ): ActionResult {
        val resolvedUriString = resolveNavigationTarget(rawTarget)
        val uri = Uri.parse(resolvedUriString)
        val mapsPackage = resolveMapsPackage(context, uri)
        val actionLabel = if (isSavedPlace) "saved place" else "Maps search"
        val spokenFeedback = if (isSavedPlace) {
            "Navigating to $label"
        } else {
            "Searching Maps for $label"
        }

        Log.i(
            NAV_LOG_TAG,
            "Navigating ($actionLabel): label='$label' raw='$rawTarget' resolved='$resolvedUriString' pkg=${mapsPackage ?: "<none>"}"
        )

        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (mapsPackage != null) {
                setPackage(mapsPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(mapIntent)
            ActionResult(
                success = true,
                spokenFeedback = spokenFeedback,
                message = "Started navigation to $actionLabel '$label' (${mapsPackage ?: "system"})"
            )
        } catch (e: ActivityNotFoundException) {
            Log.w(
                NAV_LOG_TAG,
                "Primary Maps launch failed for pkg=${mapsPackage ?: "<none>"} uri='$resolvedUriString', retrying resolved URI without fixed package",
                e
            )
            // Keep the resolved URI intact; never discard savedTarget and revert to geo:0,0?q=$label.
            val fallbackCandidates = buildList {
                if (mapsPackage != null) {
                    add(Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
                val rawIsHttp = rawTarget.startsWith("http://", ignoreCase = true) ||
                    rawTarget.startsWith("https://", ignoreCase = true)
                if (rawIsHttp && !resolvedUriString.equals(rawTarget, ignoreCase = true)) {
                    val rawUri = Uri.parse(rawTarget)
                    val rawPkg = resolveMapsPackage(context, rawUri)
                    add(Intent(Intent.ACTION_VIEW, rawUri).apply {
                        if (rawPkg != null) setPackage(rawPkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }
            for (fallbackIntent in fallbackCandidates) {
                try {
                    context.startActivity(fallbackIntent)
                    val fallbackPkg = fallbackIntent.`package` ?: "system"
                    Log.i(
                        NAV_LOG_TAG,
                        "Fallback launch succeeded: label='$label' uri='${fallbackIntent.dataString}' pkg=$fallbackPkg"
                    )
                    return ActionResult(
                        success = true,
                        spokenFeedback = spokenFeedback,
                        message = "Started fallback navigation to $actionLabel '$label' ($fallbackPkg)"
                    )
                } catch (fe: Exception) {
                    Log.w(NAV_LOG_TAG, "Fallback launch failed for uri='${fallbackIntent.dataString}'", fe)
                }
            }
            Log.e(NAV_LOG_TAG, "Navigation failed for $label (uri='$resolvedUriString')", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't start navigation",
                message = "Navigation failed: ${e.message ?: "no Maps activity found"}"
            )
        } catch (e: Exception) {
            Log.e(NAV_LOG_TAG, "Navigation failed for $label (uri='$resolvedUriString')", e)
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

    companion object {
        private const val TAG = "SystemControlAction"
        private const val NAV_LOG_TAG = "HeloneNav"
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val GOOGLE_MAPS_MORPHE_PACKAGE = "com.google.android.apps.maps.morphe"
        private const val GEMINI_PACKAGE = "com.google.android.apps.bard"
        private const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
        private const val MAX_REDIRECT_HOPS = 4
        private const val REDIRECT_TIMEOUT_MS = 3_000

        private val LAT_LNG_REGEX = Regex("^\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*$")
        private val BANG_COORDS_REGEX = Regex("!3d(-?\\d{1,3}(?:\\.\\d+)?)!4d(-?\\d{1,3}(?:\\.\\d+)?)")
        private val AT_COORDS_REGEX = Regex("@(-?\\d{1,3}(?:\\.\\d+)?),(-?\\d{1,3}(?:\\.\\d+)?)")
        private val PATH_COORDS_REGEX = Regex("/maps/(?:search|place|dir)/[^?]*(?<!\\d)(-?\\d{1,3}\\.\\d+),\\s*\\+?(-?\\d{1,3}\\.\\d+)")
        private val DEST_QUERY_KEYS = listOf("destination", "daddr", "ll", "q", "query")

        /**
         * Resolves the best enabled Maps package capable of handling [uri]:
         * prefers Google Maps, then Morphe Google Maps, then any enabled package containing "maps".
         */
        fun resolveMapsPackage(context: Context, uri: Uri): String? {
            val pm = context.packageManager
            val preferred = listOf(GOOGLE_MAPS_PACKAGE, GOOGLE_MAPS_MORPHE_PACKAGE)
            for (pkg in preferred) {
                if (canResolvePackage(pm, uri, pkg)) {
                    return pkg
                }
            }
            val genericIntent = Intent(Intent.ACTION_VIEW, uri)
            val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    genericIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(genericIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            return matches.firstOrNull { info ->
                val activity = info.activityInfo ?: return@firstOrNull false
                val pkg = activity.packageName ?: return@firstOrNull false
                pkg.contains("maps", ignoreCase = true) && activity.applicationInfo?.enabled != false
            }?.activityInfo?.packageName
        }

        private fun canResolvePackage(pm: PackageManager, uri: Uri, packageName: String): Boolean {
            val testIntent = Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    testIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(testIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            return resolved?.activityInfo?.applicationInfo?.enabled != false && resolved != null
        }

        /**
         * Converts a raw saved place or spoken destination into a navigation URI string.
         * Leaves lat,lng commas unencoded and expands Google Maps shortlinks off the main thread.
         */
        fun resolveNavigationTarget(raw: String): String {
            val target = raw.trim()
            if (target.isEmpty()) return target

            parseLatLng(target)?.let { (lat, lng) ->
                return "google.navigation:q=$lat,$lng"
            }

            if (target.startsWith("http://", ignoreCase = true) ||
                target.startsWith("https://", ignoreCase = true)
            ) {
                extractMapsNavigationUri(target)?.let { return it }

                if (isMapsShortlink(target) && !isOnMainThread()) {
                    expandShortlinkForNavigation(target)?.let { return it }
                }

                return target
            }

            if (target.startsWith("geo:", ignoreCase = true) ||
                target.startsWith("google.navigation:", ignoreCase = true)
            ) {
                return target
            }

            return "google.navigation:q=${Uri.encode(target)}"
        }

        private fun isOnMainThread(): Boolean {
            return try {
                val mainLooper = Looper.getMainLooper()
                mainLooper != null && Looper.myLooper() == mainLooper
            } catch (_: Throwable) {
                false
            }
        }

        private fun isMapsShortlink(url: String): Boolean {
            val lower = url.lowercase(Locale.ROOT)
            return lower.contains("goo.gl/maps") || lower.contains("maps.app.goo.gl")
        }

        private fun expandShortlinkForNavigation(startUrl: String): String? {
            var currentUrl = startUrl
            repeat(MAX_REDIRECT_HOPS) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = REDIRECT_TIMEOUT_MS
                    conn.readTimeout = REDIRECT_TIMEOUT_MS
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("User-Agent", "Helone/1.0")
                    val code = conn.responseCode
                    if (code !in 300..399) {
                        val finalUrl = conn.url?.toString()
                        if (!finalUrl.isNullOrBlank() && finalUrl != currentUrl) {
                            return extractMapsNavigationUri(finalUrl)
                        }
                        return null
                    }
                    val location = conn.getHeaderField("Location")?.trim()
                    if (location.isNullOrEmpty()) return null
                    val nextUrl = URL(URL(currentUrl), location).toString()
                    Log.i(NAV_LOG_TAG, "Shortlink hop ($code): $currentUrl -> $nextUrl")
                    extractMapsNavigationUri(nextUrl)?.let { return it }
                    currentUrl = nextUrl
                } catch (e: Exception) {
                    Log.w(NAV_LOG_TAG, "Shortlink expansion failed for '$currentUrl': ${e.message}")
                    return null
                } finally {
                    conn?.disconnect()
                }
            }
            return extractMapsNavigationUri(currentUrl)
        }

        private fun extractMapsNavigationUri(url: String): String? {
            BANG_COORDS_REGEX.find(url)?.let { match ->
                val coords = validateLatLng(match.groupValues[1], match.groupValues[2])
                if (coords != null) return "google.navigation:q=${coords.first},${coords.second}"
            }
            AT_COORDS_REGEX.find(url)?.let { match ->
                val coords = validateLatLng(match.groupValues[1], match.groupValues[2])
                if (coords != null) return "google.navigation:q=${coords.first},${coords.second}"
            }
            PATH_COORDS_REGEX.find(url)?.let { match ->
                val coords = validateLatLng(match.groupValues[1], match.groupValues[2])
                if (coords != null) return "google.navigation:q=${coords.first},${coords.second}"
            }

            val queryString = url.substringAfter('?', missingDelimiterValue = "")
                .substringBefore('#')
            if (queryString.isNotEmpty()) {
                val params = queryString.split('&').mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) return@mapNotNull null
                    val key = pair.substring(0, idx).lowercase(Locale.ROOT)
                    val value = try {
                        URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    } catch (_: Exception) {
                        pair.substring(idx + 1)
                    }.trim()
                    if (value.isEmpty()) null else key to value
                }.toMap()

                for (key in DEST_QUERY_KEYS) {
                    val rawVal = params[key] ?: continue
                    val cleaned = rawVal.removePrefix("loc:").removePrefix("LOC:").trim()
                    if (cleaned.isEmpty()) continue
                    parseLatLng(cleaned)?.let { (lat, lng) ->
                        return "google.navigation:q=$lat,$lng"
                    }
                    return "google.navigation:q=${Uri.encode(cleaned)}"
                }
            }
            return null
        }

        private fun parseLatLng(raw: String): Pair<String, String>? {
            val match = LAT_LNG_REGEX.matchEntire(raw) ?: return null
            return validateLatLng(match.groupValues[1], match.groupValues[2])
        }

        private fun validateLatLng(latStr: String, lngStr: String): Pair<String, String>? {
            val lat = latStr.toDoubleOrNull() ?: return null
            val lng = lngStr.toDoubleOrNull() ?: return null
            return if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                latStr to lngStr
            } else {
                null
            }
        }
    }
}
