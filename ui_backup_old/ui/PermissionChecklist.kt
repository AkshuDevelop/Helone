package com.helone.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

private sealed interface PermissionAction {
    data class Runtime(val key: String, val permissions: List<String>) : PermissionAction
    data class SpecialSettings(
        val primaryIntent: (Context) -> Intent,
        val fallbackIntent: ((Context) -> Intent)? = null
    ) : PermissionAction
}

private data class ChecklistEntry(
    val title: String,
    val subtitle: String,
    val isGranted: Boolean,
    val isCriticalRuntime: Boolean,
    val action: PermissionAction
)

/**
 * Collapsible checklist for runtime permissions and Realme special access settings.
 */
@Composable
fun PermissionChecklist(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }

    var refreshTick by remember { mutableStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var attemptedRuntimeKeys by remember { mutableStateOf(emptySet<String>()) }

    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner == null) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
    }

    val entries = remember(context, refreshTick) {
        buildChecklistEntries(context)
    }
    val grantedCount = entries.count { it.isGranted }
    val totalCount = entries.size
    val allGranted = grantedCount == totalCount

    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (allGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (allGranted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Permissions & Realme Setup",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (allGranted) {
                            "All $totalCount checks ready"
                        } else {
                            "$grantedCount/$totalCount granted — tap to configure"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    entries.forEach { entry ->
                        PermissionChecklistRow(
                            entry = entry,
                            onActionClick = {
                                handlePermissionAction(
                                    context = context,
                                    activity = activity,
                                    action = entry.action,
                                    attemptedRuntimeKeys = attemptedRuntimeKeys,
                                    onMarkAttempted = { key ->
                                        attemptedRuntimeKeys = attemptedRuntimeKeys + key
                                    },
                                    onLaunchRuntime = { missing ->
                                        multiPermissionLauncher.launch(missing.toTypedArray())
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    entry: ChecklistEntry,
    onActionClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val statusIcon = when {
            entry.isGranted -> Icons.Rounded.CheckCircle
            entry.isCriticalRuntime -> Icons.Rounded.ErrorOutline
            else -> Icons.Rounded.Warning
        }
        val statusTint = when {
            entry.isGranted -> MaterialTheme.colorScheme.primary
            entry.isCriticalRuntime -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.tertiary
        }

        Icon(
            imageVector = statusIcon,
            contentDescription = if (entry.isGranted) "Granted" else "Missing",
            tint = statusTint,
            modifier = Modifier.size(20.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (entry.isGranted) {
            Text(
                text = "Granted",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            FilledTonalButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (entry.action is PermissionAction.Runtime) "Grant" else "Open",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

private fun buildChecklistEntries(context: Context): List<ChecklistEntry> {
    val micGranted = hasPermissions(context, listOf(Manifest.permission.RECORD_AUDIO))
    val bluetoothGranted = hasPermissions(context, listOf(Manifest.permission.BLUETOOTH_CONNECT))

    val phonePermissions = listOf(
        Manifest.permission.ANSWER_PHONE_CALLS,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_CONTACTS
    )
    val phoneGranted = hasPermissions(context, phonePermissions)

    val notificationPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyList()
    }
    val notificationsGranted = notificationPermissions.isEmpty() ||
        hasPermissions(context, notificationPermissions)

    val overlayGranted = Settings.canDrawOverlays(context)
    val listenerGranted = NotificationManagerCompat
        .getEnabledListenerPackages(context)
        .contains(context.packageName)
    val batteryIgnored = context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true

    return listOf(
        ChecklistEntry(
            title = "Microphone",
            subtitle = "Wake word detection and voice commands",
            isGranted = micGranted,
            isCriticalRuntime = true,
            action = PermissionAction.Runtime("mic", listOf(Manifest.permission.RECORD_AUDIO))
        ),
        ChecklistEntry(
            title = "Bluetooth",
            subtitle = "Connects OnePlus Nord Buds 3 SCO audio",
            isGranted = bluetoothGranted,
            isCriticalRuntime = true,
            action = PermissionAction.Runtime("bt", listOf(Manifest.permission.BLUETOOTH_CONNECT))
        ),
        ChecklistEntry(
            title = "Phone & Contacts",
            subtitle = "Answer/decline calls and announce caller names",
            isGranted = phoneGranted,
            isCriticalRuntime = true,
            action = PermissionAction.Runtime("phone", phonePermissions)
        ),
        ChecklistEntry(
            title = "Notifications",
            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "Keeps active ride status notification visible"
            } else {
                "Automatically granted on Android 12"
            },
            isGranted = notificationsGranted,
            isCriticalRuntime = true,
            action = PermissionAction.Runtime("notifications", notificationPermissions)
        ),
        ChecklistEntry(
            title = "Display Over Other Apps",
            subtitle = "Lets voice commands open apps from background",
            isGranted = overlayGranted,
            isCriticalRuntime = false,
            action = PermissionAction.SpecialSettings(
                primaryIntent = { ctx ->
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${ctx.packageName}")
                    )
                },
                fallbackIntent = { Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }
            )
        ),
        ChecklistEntry(
            title = "Notification Access",
            subtitle = "Reads ODialer incoming call notifications",
            isGranted = listenerGranted,
            isCriticalRuntime = false,
            action = PermissionAction.SpecialSettings(
                primaryIntent = { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
        ),
        ChecklistEntry(
            title = "Battery Optimization",
            subtitle = "Unrestricted background execution on Realme OS",
            isGranted = batteryIgnored,
            isCriticalRuntime = false,
            action = PermissionAction.SpecialSettings(
                primaryIntent = { ctx ->
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${ctx.packageName}")
                    )
                },
                fallbackIntent = { Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
            )
        )
    )
}

private fun hasPermissions(context: Context, permissions: List<String>): Boolean =
    permissions.all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

private fun handlePermissionAction(
    context: Context,
    activity: Activity?,
    action: PermissionAction,
    attemptedRuntimeKeys: Set<String>,
    onMarkAttempted: (String) -> Unit,
    onLaunchRuntime: (List<String>) -> Unit
) {
    when (action) {
        is PermissionAction.Runtime -> {
            val missing = action.permissions.filter { permission ->
                ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) return

            val permanentlyDenied = activity != null &&
                action.key in attemptedRuntimeKeys &&
                missing.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

            if (permanentlyDenied) {
                launchSettingsIntent(
                    context = context,
                    primary = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                )
            } else {
                onMarkAttempted(action.key)
                onLaunchRuntime(missing)
            }
        }
        is PermissionAction.SpecialSettings -> {
            launchSettingsIntent(
                context = context,
                primary = action.primaryIntent(context),
                fallback = action.fallbackIntent?.invoke(context)
            )
        }
    }
}

private fun launchSettingsIntent(
    context: Context,
    primary: Intent,
    fallback: Intent? = null
) {
    val preparedPrimary = primary.apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(preparedPrimary)
    } catch (_: ActivityNotFoundException) {
        if (fallback != null) {
            val preparedFallback = fallback.apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(preparedFallback)
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
