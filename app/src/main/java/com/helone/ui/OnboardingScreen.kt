package com.helone.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.helone.ui.components.HeloneCard
import com.helone.ui.theme.heloneColors

/**
 * 3-step Tarmac & Brass intro and runtime permission setup flow.
 */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val colors = MaterialTheme.heloneColors
    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 4

    Scaffold(
        containerColor = colors.canvas
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step ${step + 1} of $totalSteps",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkSecondary
                )
                if (step < totalSteps - 1) {
                    TextButton(
                        onClick = onFinish,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = colors.inkSecondary
                        )
                    ) {
                        Text("Skip")
                    }
                }
            }

            LinearProgressIndicator(
                progress = { (step + 1) / totalSteps.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = colors.accent,
                trackColor = colors.well,
                strokeCap = StrokeCap.Round
            )

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(220))
                },
                label = "onboarding_step",
                modifier = Modifier.weight(1f)
            ) { currentStep ->
                when (currentStep) {
                    0 -> WelcomeStep()
                    1 -> HowItWorksStep()
                    2 -> EarbudTripleTapStep(onSkip = { step = 3 })
                    else -> PermissionsStep()
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (step > 0) {
                    FilledTonalButton(
                        onClick = { step -= 1 },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.well,
                            contentColor = colors.inkPrimary
                        )
                    ) {
                        Text("Back", fontWeight = FontWeight.Medium)
                    }
                }
                Button(
                    onClick = {
                        if (step < totalSteps - 1) {
                            step += 1
                        } else {
                            onFinish()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.accentInk
                    )
                ) {
                    Text(
                        text = if (step < totalSteps - 1) "Continue" else "Get Started",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    val colors = MaterialTheme.heloneColors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.accentSoft)
                .border(1.dp, colors.border, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = "Welcome to Helone",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary
        )
        Text(
            text = "Your hands-free helmet voice assistant built for fast, safe, offline riding.",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.inkSecondary
        )
        HeloneCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FeatureRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Offline TinyASR AI",
                    description = "Fast on-device speech recognition with zero cloud dependency."
                )
                FeatureRow(
                    icon = Icons.Rounded.MusicNote,
                    title = "Auto Hi-Fi A2DP Music",
                    description = "Switches seamlessly between hands-free SCO and stereo music."
                )
                FeatureRow(
                    icon = Icons.Rounded.Security,
                    title = "Private by Design",
                    description = "Audio and commands stay on your phone."
                )
            }
        }
    }
}

@Composable
private fun HowItWorksStep() {
    val colors = MaterialTheme.heloneColors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "How It Works",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary
        )
        HeloneCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FeatureRow(
                    icon = Icons.Rounded.Mic,
                    title = "Wake Word",
                    description = "Say your wake phrase anytime to place calls, start navigation, or control music without touching your phone."
                )
                FeatureRow(
                    icon = Icons.Rounded.MusicNote,
                    title = "Earbud Tap",
                    description = "Keep high-quality stereo music playing, then tap your earbud play/pause button whenever you want to speak a command."
                )
                FeatureRow(
                    icon = Icons.Rounded.Speed,
                    title = "Quick Actions",
                    description = "One-tap chips on the Ride screen let you test, switch modes, or open Maps."
                )
                FeatureRow(
                    icon = Icons.Rounded.ContactPhone,
                    title = "Contact Nicknames",
                    description = "Map \"mom\", \"dad\", or \"bestie\" to real contacts in Settings."
                )
                FeatureRow(
                    icon = Icons.Rounded.Widgets,
                    title = "Home-Screen Widgets",
                    description = "Add the Quick Settings tile or translucent widgets for 1-tap control."
                )
            }
        }
    }
}

@Composable
private fun EarbudTripleTapStep(
    onSkip: () -> Unit
) {
    val colors = MaterialTheme.heloneColors
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Earbud Triple-Tap Setup",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary
        )
        Text(
            text = "Optional: trigger Helone instantly with a triple-tap on your right earbud.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary
        )
        HeloneCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "1. Map right-earbud triple-tap to Voice Assistant in HeyMelody / OnePlus Buds.\n2. Select Helone as Default Digital Assistant.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkPrimary
                )
                Button(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.accentInk
                    )
                ) {
                    Text("Open Assistant Settings", fontWeight = FontWeight.SemiBold)
                }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Skip for now", color = colors.inkSecondary)
                }
            }
        }
    }
}

@Composable
private fun PermissionsStep() {
    val colors = MaterialTheme.heloneColors
    val context = LocalContext.current
    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO to "Microphone")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT to "Bluetooth Connect")
            }
            add(Manifest.permission.CALL_PHONE to "Phone Calls")
            add(Manifest.permission.READ_CONTACTS to "Contacts")
            add(Manifest.permission.ACCESS_FINE_LOCATION to "Location (Speed-Adaptive SCO)")
        }
    }

    var refreshTick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick += 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Permissions Setup",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary
        )
        Text(
            text = "Grant these permissions so Helone can listen over your earbuds, place calls, and adapt to ride speed.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary
        )
        HeloneCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                requiredPermissions.forEach { (permission, label) ->
                    val granted = remember(refreshTick, permission) {
                        ContextCompat.checkSelfPermission(context, permission) ==
                            PackageManager.PERMISSION_GRANTED
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (granted) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (granted) {
                                colors.statusOk
                            } else {
                                colors.inkTertiary
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (granted) colors.inkPrimary else colors.inkSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (!granted) {
                            Button(
                                onClick = { launcher.launch(arrayOf(permission)) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.accentInk
                                )
                            ) {
                                Text(
                                    text = "Grant",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
        FilledTonalButton(
            onClick = {
                launcher.launch(requiredPermissions.map { it.first }.toTypedArray())
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colors.well,
                contentColor = colors.inkPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text("Grant All Permissions", fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun FeatureRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val colors = MaterialTheme.heloneColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(24.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = colors.inkPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )
        }
    }
}
