package com.helone.actions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.helone.core.ActionResult

/**
 * Controls incoming and active phone calls via [TelecomManager] without registering an
 * `InCallService` or requesting `ROLE_DIALER`, keeping ODialer (`com.oplus.dialer`) as the
 * system default dialer.
 */
class CallControlAction(private val context: Context) {

    /**
     * Answers a currently ringing call via [TelecomManager.acceptRingingCall].
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun answerCall(): ActionResult {
        if (!hasAnswerCallsPermission()) {
            return ActionResult(
                success = false,
                spokenFeedback = "Couldn't answer",
                message = "ANSWER_PHONE_CALLS permission not granted"
            )
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Couldn't answer",
                message = "TelecomManager unavailable"
            )

        return try {
            telecomManager.acceptRingingCall()
            ActionResult(
                success = true,
                spokenFeedback = "Answered",
                message = "Call answered"
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException answering call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't answer",
                message = "Permission denied answering call"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to answer call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't answer",
                message = "Couldn't answer: ${e.message ?: "unknown error"}"
            )
        }
    }

    /**
     * Declines a ringing incoming call via [TelecomManager.endCall].
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun declineCall(): ActionResult {
        if (!hasAnswerCallsPermission()) {
            return ActionResult(
                success = false,
                spokenFeedback = "Couldn't decline call",
                message = "ANSWER_PHONE_CALLS permission not granted"
            )
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Couldn't decline call",
                message = "TelecomManager unavailable"
            )

        return try {
            val declined = telecomManager.endCall()
            if (declined) {
                ActionResult(
                    success = true,
                    spokenFeedback = "Call declined",
                    message = "Call declined"
                )
            } else {
                ActionResult(
                    success = false,
                    spokenFeedback = "Couldn't decline call",
                    message = "No ringing call to decline"
                )
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException declining call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't decline call",
                message = "Permission denied declining call"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decline call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't decline call",
                message = "Couldn't decline call: ${e.message ?: "unknown error"}"
            )
        }
    }

    /**
     * Ends an active call via [TelecomManager.endCall].
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun endCall(): ActionResult {
        if (!hasAnswerCallsPermission()) {
            return ActionResult(
                success = false,
                spokenFeedback = "Couldn't end call",
                message = "ANSWER_PHONE_CALLS permission not granted"
            )
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Couldn't end call",
                message = "TelecomManager unavailable"
            )

        return try {
            val ended = telecomManager.endCall()
            if (ended) {
                ActionResult(
                    success = true,
                    spokenFeedback = "Call ended",
                    message = "Call ended"
                )
            } else {
                ActionResult(
                    success = false,
                    spokenFeedback = "Couldn't end call",
                    message = "No active call to end"
                )
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException ending call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't end call",
                message = "Permission denied ending call"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to end call", e)
            ActionResult(
                success = false,
                spokenFeedback = "Couldn't end call",
                message = "Couldn't end call: ${e.message ?: "unknown error"}"
            )
        }
    }

    private fun hasAnswerCallsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val TAG = "CallControlAction"
    }
}
