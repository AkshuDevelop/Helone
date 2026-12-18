package com.helone.actions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import com.helone.core.ActionResult

/**
 * Places outgoing phone calls to resolved contacts using [Intent.ACTION_CALL] without
 * overriding ODialer as default dialer.
 */
class CallContactAction(
    private val context: Context,
    private val contactResolver: ContactResolver = ContactResolver(AndroidContactProvider(context))
) {

    @SuppressLint("MissingPermission")
    fun callContact(query: String): ActionResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return ActionResult(
                success = false,
                spokenFeedback = "Grant phone permission",
                message = "CALL_PHONE permission not granted"
            )
        }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return ActionResult(
                success = false,
                spokenFeedback = "Grant contacts permission",
                message = "READ_CONTACTS permission not granted"
            )
        }

        val match = contactResolver.resolve(query)
            ?: return ActionResult(
                success = false,
                spokenFeedback = "Couldn't find $query",
                message = "No contact matched '$query'"
            )

        val callIntent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:${Uri.encode(match.contact.number)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(callIntent)
            ActionResult(
                success = true,
                spokenFeedback = "Calling ${match.contact.displayName}",
                message = "Calling ${match.contact.displayName} (${match.contact.number})"
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException placing call", e)
            ActionResult(false, "Couldn't place call", "Permission denied placing call")
        } catch (e: Exception) {
            Log.e(TAG, "Failed placing call to ${match.contact.displayName}", e)
            ActionResult(false, "Couldn't place call", "Call failed: ${e.message ?: "unknown error"}")
        }
    }

    private companion object {
        const val TAG = "CallContactAction"
    }
}
