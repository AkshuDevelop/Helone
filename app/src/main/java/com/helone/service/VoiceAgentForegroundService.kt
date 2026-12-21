package com.helone.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.session.MediaSession
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.helone.actions.AppLauncherAction
import com.helone.actions.CallContactAction
import com.helone.actions.CallControlAction
import com.helone.actions.HeloneDeviceActionRunner
import com.helone.actions.MediaControlAction
import com.helone.audio.BluetoothAudioRouter
import com.helone.audio.HelmetAudioPreprocessor
import com.helone.audio.VoiceFeedbackTts
import com.helone.core.AgentState
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore
import com.helone.core.RideMode
import com.helone.core.VoiceIntent
import com.helone.data.HeloneSettingsStore
import com.helone.nlu.CommandParser
import com.helone.nlu.FuzzyAliasMatcher
import com.helone.nlu.PackageManagerAppProvider
import com.helone.pipeline.TriggerHistoryStore
import com.helone.speech.SherpaKwsEngine
import com.helone.speech.SherpaSttEngine
import com.helone.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground ride assistant orchestrating half-duplex audio routing, Sherpa-ONNX KWS/STT,
 * deterministic NLU parsing, TTS voice feedback, earbud media button interception, and
 * incoming call voice control.
 */
class VoiceAgentForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val commandMutex = Mutex()
    private val initMutex = Mutex()

    private val isForegroundStarted = AtomicBoolean(false)
    @Volatile
    private var activeForegroundTypes = 0
    private val isStopping = AtomicBoolean(false)
    private val incomingCallActive = AtomicBoolean(false)
    private val inIncomingCallCapture = AtomicBoolean(false)
    @Volatile
    private var manualLockUntilMs: Long = 0L
    @Volatile
    private var lastSpeechOrMotionMs: Long = System.currentTimeMillis()
    private var adaptiveMonitorJob: Job? = null

    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var audioRouter: BluetoothAudioRouter
    private lateinit var voiceFeedback: VoiceFeedbackTts
    private lateinit var preprocessor: HelmetAudioPreprocessor
    private lateinit var kwsEngine: SherpaKwsEngine
    private lateinit var sttEngine: SherpaSttEngine
    private lateinit var commandParser: CommandParser
    private lateinit var actionRunner: HeloneDeviceActionRunner

    private var mediaSession: MediaSession? = null
    private var wakeCollectorJob: Job? = null
    private var audioStateJob: Job? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            syncAudioStatus()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            syncAudioStatus()
        }
    }

    override fun onCreate() {
        super.onCreate()
        HeloneSettingsStore.init(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)

        createNotificationChannel()

        audioRouter = BluetoothAudioRouter(this)
        voiceFeedback = VoiceFeedbackTts(this)
        preprocessor = HelmetAudioPreprocessor()
        kwsEngine = SherpaKwsEngine(this, preprocessor)
        sttEngine = SherpaSttEngine(this, preprocessor)
        commandParser = CommandParser(FuzzyAliasMatcher(PackageManagerAppProvider(this)))
        actionRunner = HeloneDeviceActionRunner(
            appLauncher = AppLauncherAction(this),
            callControl = CallControlAction(this),
            callContact = CallContactAction(this),
            mediaControl = MediaControlAction(this),
            systemControl = com.helone.actions.SystemControlAction(this)
        )

        audioManager.registerAudioDeviceCallback(
            audioDeviceCallback,
            Handler(Looper.getMainLooper())
        )
        observeAudioRouterState()
        observeWakeEvents()
        setupMediaSession()
        syncAudioStatus()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            HeloneServiceActions.ACTION_STOP_RIDE -> {
                stopRideService()
                return START_NOT_STICKY
            }

            HeloneServiceActions.ACTION_START_RIDE -> {
                isStopping.set(false)
                ensureForeground()
                val mode = parseRideMode(intent.getStringExtra(HeloneServiceActions.EXTRA_RIDE_MODE))
                HeloneStateStore.update {
                    it.copy(
                        isServiceRunning = true,
                        rideMode = mode
                    )
                }
                HeloneStateStore.appendLog("Ride service started (${mode.name})")
                updateForegroundNotification()
                serviceScope.launch {
                    commandMutex.withLock {
                        if (!isStopping.get()) {
                            ensureModelsInitialized()
                            applyRideModeLocked(mode)
                            startAdaptiveScoMonitor()
                        }
                    }
                }
            }

            HeloneServiceActions.ACTION_SET_MODE -> {
                isStopping.set(false)
                ensureForeground()
                val mode = parseRideMode(intent.getStringExtra(HeloneServiceActions.EXTRA_RIDE_MODE))
                HeloneStateStore.update { it.copy(rideMode = mode) }
                HeloneStateStore.appendLog("Ride mode switched to ${mode.name}")
                updateForegroundNotification()
                serviceScope.launch {
                    commandMutex.withLock {
                        if (!isStopping.get()) {
                            ensureModelsInitialized()
                            applyRideModeLocked(mode)
                            startAdaptiveScoMonitor()
                        }
                    }
                }
            }

            HeloneServiceActions.ACTION_EARBUD_TRIGGER -> {
                isStopping.set(false)
                ensureForeground()
                HeloneStateStore.update { it.copy(isServiceRunning = true) }
                launchEarbudTrigger()
            }

            HeloneServiceActions.ACTION_INCOMING_CALL -> {
                if (!HeloneStateStore.uiState.value.isServiceRunning || isStopping.get()) {
                    Log.d(TAG, "Ignoring ACTION_INCOMING_CALL because Ride Mode is stopped")
                    if (!HeloneStateStore.uiState.value.isServiceRunning) {
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }
                val callerName = intent.getStringExtra(HeloneServiceActions.EXTRA_CALLER_NAME)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "unknown caller"
                launchIncomingCall(callerName)
            }

            HeloneServiceActions.ACTION_CALL_ENDED -> {
                incomingCallActive.set(false)
                if (inIncomingCallCapture.get()) {
                    sttEngine.cancelCapture()
                }
                HeloneStateStore.appendLog("Incoming call notification cleared")
            }

            HeloneServiceActions.ACTION_TEST_LISTEN -> {
                isStopping.set(false)
                ensureForeground()
                HeloneStateStore.update { it.copy(isServiceRunning = true) }
                launchTestListen()
            }

            else -> {
                ensureForeground()
                HeloneStateStore.update { it.copy(isServiceRunning = true) }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isStopping.set(true)
        incomingCallActive.set(false)

        wakeCollectorJob?.cancel()
        audioStateJob?.cancel()
        serviceScope.cancel()

        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: IllegalArgumentException) {
        }

        mediaSession?.apply {
            isActive = false
            release()
        }
        mediaSession = null

        sttEngine.cancelCapture()
        sttEngine.release()
        kwsEngine.release()
        voiceFeedback.stop()
        voiceFeedback.release()
        audioRouter.release()

        isForegroundStarted.set(false)
        activeForegroundTypes = 0
        HeloneStateStore.update {
            it.copy(
                isServiceRunning = false,
                agentState = AgentState.IDLE,
                scoActive = false,
                activeInputDevice = "Phone Mic"
            )
        }
        HeloneStateStore.appendLog("Ride service stopped")
        super.onDestroy()
    }

    private fun observeAudioRouterState() {
        audioStateJob = serviceScope.launch {
            combine(
                audioRouter.isBluetoothScoActive,
                audioRouter.activeInputDeviceName
            ) { scoActive, inputDevice ->
                scoActive to inputDevice
            }.collect { (scoActive, inputDevice) ->
                val btConnected = audioRouter.isBluetoothHeadsetConnected()
                HeloneStateStore.update {
                    it.copy(
                        btHeadsetConnected = btConnected,
                        scoActive = scoActive,
                        activeInputDevice = inputDevice
                    )
                }
            }
        }
    }

    private fun observeWakeEvents() {
        wakeCollectorJob = serviceScope.launch {
            kwsEngine.wakeEvents().collect { phrase ->
                if (isStopping.get()) return@collect
                if (HeloneStateStore.uiState.value.rideMode != RideMode.WAKE_WORD_SCO) return@collect
                if (!commandMutex.tryLock()) return@collect

                try {
                    if (isStopping.get() ||
                        HeloneStateStore.uiState.value.rideMode != RideMode.WAKE_WORD_SCO
                    ) {
                        return@collect
                    }
                    HeloneStateStore.appendLog("Wake word detected: $phrase")
                    TriggerHistoryStore.record(
                        stage1Phrase = phrase,
                        stage1Score = 1.0f,
                        stage2Transcript = "",
                        stage2Score = 1.0f,
                        noiseRms = 0f,
                        accepted = true,
                        reason = "Stage 1 wake accepted"
                    )
                    kwsEngine.stop()
                    playWakeChime()
                    executeVoiceCommandCaptureLocked(
                        acquireSco = { audioRouter.acquireCommunicationSco() },
                        maxDurationMs = COMMAND_MAX_DURATION_MS,
                        silenceTimeoutMs = SILENCE_TIMEOUT_MS
                    )
                } finally {
                    try {
                        restoreModeLocked()
                    } finally {
                        commandMutex.unlock()
                    }
                }
            }
        }
    }

    private fun launchEarbudTrigger() {
        serviceScope.launch {
            commandMutex.withLock {
                if (isStopping.get()) return@withLock
                ensureModelsInitialized()
                HeloneStateStore.appendLog("Earbud trigger received")
                try {
                    executeVoiceCommandCaptureLocked(
                        acquireSco = { audioRouter.acquireCommunicationSco() },
                        maxDurationMs = COMMAND_MAX_DURATION_MS,
                        silenceTimeoutMs = SILENCE_TIMEOUT_MS
                    )
                } finally {
                    restoreModeLocked()
                }
            }
        }
    }

    private fun launchIncomingCall(callerName: String) {
        incomingCallActive.set(true)
        if (!inIncomingCallCapture.get()) {
            sttEngine.cancelCapture()
        }
        serviceScope.launch {
            commandMutex.withLock {
                if (isStopping.get()) return@withLock
                ensureModelsInitialized()
                kwsEngine.stop()
                HeloneStateStore.appendLog("Incoming call prompt: $callerName")

                try {
                    audioRouter.acquireCommunicationSco()
                    speakHalfDuplex("Call from $callerName")

                    if (isStopping.get() || !incomingCallActive.get()) {
                        return@withLock
                    }

                    setAgentState(AgentState.CAPTURING_CMD)
                    inIncomingCallCapture.set(true)
                    val sttResult = try {
                        sttEngine.captureAndRecognize(
                            maxDurationMs = INCOMING_CALL_CAPTURE_MS,
                            silenceTimeoutMs = SILENCE_TIMEOUT_MS
                        ) { partial ->
                            HeloneStateStore.update { it.copy(lastTranscript = partial) }
                        }
                    } finally {
                        inIncomingCallCapture.set(false)
                    }

                    HeloneStateStore.update { it.copy(lastTranscript = sttResult.text) }
                    setAgentState(AgentState.PROCESSING)

                    if (!incomingCallActive.get() && sttResult.text.isBlank()) {
                        HeloneStateStore.update { it.copy(lastAction = "Call ended before response") }
                        return@withLock
                    }

                    if (sttResult.text.isBlank()) {
                        val unknownResult = actionRunner.execute(VoiceIntent.Unknown)
                        HeloneStateStore.update { it.copy(lastAction = unknownResult.message) }
                        unknownResult.spokenFeedback?.let { speakHalfDuplex(it) }
                    } else {
                        val parsed = commandParser.parse(
                            sttResult.text,
                            HeloneSettingsStore.settings.value.customCommandAliases
                        )
                        val callIntent = when (parsed) {
                            VoiceIntent.AnswerCall,
                            VoiceIntent.DeclineCall,
                            VoiceIntent.Cancel -> parsed
                            else -> VoiceIntent.Unknown
                        }
                        val result = actionRunner.execute(callIntent)
                        HeloneStateStore.update { it.copy(lastAction = result.message) }
                        HeloneStateStore.appendLog("Call voice cmd '${sttResult.text}' -> ${result.message}")
                        result.spokenFeedback?.let { speakHalfDuplex(it) }
                    }
                } finally {
                    incomingCallActive.set(false)
                    inIncomingCallCapture.set(false)
                    restoreModeLocked()
                }
            }
        }
    }

    private fun launchTestListen() {
        serviceScope.launch {
            commandMutex.withLock {
                if (isStopping.get()) return@withLock
                ensureModelsInitialized()
                HeloneStateStore.appendLog("Desk test listen started")
                try {
                    executeVoiceCommandCaptureLocked(
                        acquireSco = {
                            if (audioRouter.isBluetoothHeadsetConnected()) {
                                audioRouter.acquireCommunicationSco()
                            } else {
                                audioRouter.releaseCommunicationSco()
                            }
                        },
                        maxDurationMs = COMMAND_MAX_DURATION_MS,
                        silenceTimeoutMs = SILENCE_TIMEOUT_MS
                    )
                } finally {
                    restoreModeLocked()
                }
            }
        }
    }

    private suspend fun executeVoiceCommandCaptureLocked(
        acquireSco: suspend () -> Unit,
        maxDurationMs: Long,
        silenceTimeoutMs: Long
    ) {
        kwsEngine.stop()
        acquireSco()
        setAgentState(AgentState.CAPTURING_CMD)

        val sttResult = sttEngine.captureAndRecognize(
            maxDurationMs = maxDurationMs,
            silenceTimeoutMs = silenceTimeoutMs
        ) { partial ->
            HeloneStateStore.update { it.copy(lastTranscript = partial) }
        }

        HeloneStateStore.update { it.copy(lastTranscript = sttResult.text) }
        setAgentState(AgentState.PROCESSING)

        if (sttResult.text.isBlank()) {
            val message = "Didn't catch that"
            HeloneStateStore.update { it.copy(lastAction = message) }
            HeloneStateStore.appendLog("STT empty (timedOut=${sttResult.timedOut})")
            speakHalfDuplex(message)
            return
        }

        val intent = commandParser.parse(
            sttResult.text,
            HeloneSettingsStore.settings.value.customCommandAliases
        )
        if (intent is VoiceIntent.StayListening) {
            manualLockUntilMs = System.currentTimeMillis() + 600_000L
            lastSpeechOrMotionMs = System.currentTimeMillis()
            HeloneStateStore.update { it.copy(lastAction = "Stay listening (10 min)", adaptiveStatus = "Locked Wake SCO") }
            speakHalfDuplex("Stay listening")
            return
        }
        if (intent is VoiceIntent.MusicMode) {
            manualLockUntilMs = 0L
            audioRouter.releaseCommunicationSco()
            HeloneStateStore.update { it.copy(lastAction = "Music mode", adaptiveStatus = "Hi-Fi A2DP") }
            speakHalfDuplex("Music mode")
            return
        }
        if (intent is VoiceIntent.CallContact) {
            speakHalfDuplex("Call ${intent.query}, yes?")
            setAgentState(AgentState.CAPTURING_CMD)
            val confirm = sttEngine.captureAndRecognize(
                maxDurationMs = 6_000L,
                silenceTimeoutMs = 1_200L
            )
            val reply = confirm.text.lowercase()
            if (!reply.contains("yes") && !reply.contains("yeah") && !reply.contains("sure") && !reply.contains("ok")) {
                HeloneStateStore.update { it.copy(lastAction = "Call cancelled") }
                speakHalfDuplex("Cancelled")
                return
            }
        }
        val result = if (intent is VoiceIntent.NavigateTo) {
            withContext(Dispatchers.IO) {
                actionRunner.execute(intent)
            }
        } else {
            actionRunner.execute(intent)
        }
        HeloneStateStore.update { it.copy(lastAction = result.message) }
        HeloneStateStore.appendLog("Cmd '${sttResult.text}' -> ${result.message}")
        result.spokenFeedback?.let { speakHalfDuplex(it) }
    }

    private suspend fun playWakeChime() {
        var toneGenerator: ToneGenerator? = null
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, WAKE_CHIME_VOLUME)
            toneGenerator.startTone(ToneGenerator.TONE_PROP_ACK, WAKE_CHIME_DURATION_MS)
            delay(WAKE_CHIME_DURATION_MS.toLong() + 40L)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to play wake chime", t)
        } finally {
            try {
                toneGenerator?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun speakHalfDuplex(text: String) {
        if (text.isBlank() || isStopping.get()) return
        kwsEngine.stop()
        setAgentState(AgentState.SPEAKING_TTS)
        voiceFeedback.speak(text) {
            HeloneStateStore.update { it.copy(agentState = AgentState.COOLDOWN) }
        }
        setAgentState(AgentState.IDLE)
    }

    private suspend fun ensureModelsInitialized() {
        initMutex.withLock {
            if (kwsEngine.isInitialized && sttEngine.isInitialized) {
                return
            }

            HeloneStateStore.update { it.copy(modelStatus = "Initializing offline models...") }
            val kwsResult = if (kwsEngine.isInitialized) Result.success(Unit) else kwsEngine.initialize()
            val sttResult = if (sttEngine.isInitialized) Result.success(Unit) else sttEngine.initialize()

            val statusText = when {
                kwsResult.isSuccess && sttResult.isSuccess -> "Models ready (KWS + STT)"
                sttResult.isSuccess -> "STT ready; KWS unavailable: ${kwsResult.exceptionOrNull()?.message ?: "error"}"
                kwsResult.isSuccess -> "KWS ready; STT unavailable: ${sttResult.exceptionOrNull()?.message ?: "error"}"
                else -> "Models unavailable (missing assets)"
            }
            HeloneStateStore.update { it.copy(modelStatus = statusText) }
            HeloneStateStore.appendLog(statusText)
        }
    }

    private suspend fun applyRideModeLocked(mode: RideMode) {
        if (isStopping.get()) return
        when (mode) {
            RideMode.WAKE_WORD_SCO -> {
                if (!hasRecordAudioPermission()) {
                    kwsEngine.stop()
                    setAgentState(AgentState.IDLE)
                    HeloneStateStore.appendLog("RECORD_AUDIO missing; cannot start KWS")
                    return
                }
                audioRouter.acquireCommunicationSco()
                if (kwsEngine.isInitialized) {
                    kwsEngine.start()
                    setAgentState(AgentState.LISTENING_WAKE)
                } else {
                    setAgentState(AgentState.IDLE)
                }
            }

            RideMode.EARBUD_TAP_HIFI -> {
                kwsEngine.stop()
                audioRouter.releaseCommunicationSco()
                setAgentState(AgentState.IDLE)
            }
        }
        syncAudioStatus()
    }

    private suspend fun restoreModeLocked() {
        if (isStopping.get()) {
            kwsEngine.stop()
            audioRouter.releaseCommunicationSco()
            setAgentState(AgentState.IDLE)
            return
        }
        applyRideModeLocked(HeloneStateStore.uiState.value.rideMode)
    }

    private fun setupMediaSession() {
        val session = MediaSession(this, MEDIA_SESSION_TAG)
        val tapTimestamps = ArrayDeque<Long>()
        session.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }

                val keyCode = keyEvent?.keyCode ?: return false
                if (keyEvent.action == KeyEvent.ACTION_DOWN) {
                    HeloneStateStore.appendLog("MediaKey: keyCode=$keyCode")
                }
                if (keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == KeyEvent.KEYCODE_SEARCH) {
                    if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        launchEarbudTrigger()
                    }
                    return true
                }

                if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK &&
                    keyEvent.action == KeyEvent.ACTION_DOWN &&
                    keyEvent.repeatCount == 0
                ) {
                    val now = System.currentTimeMillis()
                    tapTimestamps.addLast(now)
                    while (tapTimestamps.isNotEmpty() && now - tapTimestamps.first() > 900L) {
                        tapTimestamps.removeFirst()
                    }
                    if (tapTimestamps.size >= 3) {
                        tapTimestamps.clear()
                        launchEarbudTrigger()
                        return true
                    }
                }

                // Leave PLAY_PAUSE, NEXT, PREVIOUS, etc. untouched for BitChord / Mochy.
                return false
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun stopRideService() {
        isStopping.set(true)
        incomingCallActive.set(false)
        sttEngine.cancelCapture()
        voiceFeedback.stop()
        if (!isForegroundStarted.get()) {
            ensureForeground()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val desiredTypes = if (hasRecordAudioPermission()) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            if (isForegroundStarted.compareAndSet(false, true) || activeForegroundTypes != desiredTypes) {
                try {
                    startForeground(NOTIFICATION_ID, notification, desiredTypes)
                    activeForegroundTypes = desiredTypes
                } catch (e: SecurityException) {
                    Log.e(TAG, "Failed to start foreground with microphone type, retrying mediaPlayback", e)
                    val fallbackTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    startForeground(NOTIFICATION_ID, notification, fallbackTypes)
                    activeForegroundTypes = fallbackTypes
                }
            } else {
                notificationManager.notify(NOTIFICATION_ID, notification)
            }
        } else if (isForegroundStarted.compareAndSet(false, true)) {
            startForeground(NOTIFICATION_ID, notification)
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun updateForegroundNotification() {
        if (isForegroundStarted.get() && !isStopping.get()) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun buildNotification(): Notification {
        val uiState = HeloneStateStore.uiState.value
        val modeLabel = when (uiState.rideMode) {
            RideMode.WAKE_WORD_SCO -> "Wake Word (SCO)"
            RideMode.EARBUD_TAP_HIFI -> "Earbud Tap (Hi-Fi)"
        }
        val stateLabel = when (uiState.agentState) {
            AgentState.IDLE -> "Ready"
            AgentState.LISTENING_WAKE -> "Listening for wake word"
            AgentState.CAPTURING_CMD -> "Listening for command"
            AgentState.PROCESSING -> "Processing command"
            AgentState.SPEAKING_TTS -> "Speaking"
            AgentState.COOLDOWN -> "Cooldown"
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Helone Ride Assistant")
            .setContentText("$modeLabel • $stateLabel")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    private fun startAdaptiveScoMonitor() {
        adaptiveMonitorJob?.cancel()
        adaptiveMonitorJob = serviceScope.launch {
            val locationManager = getSystemService(android.location.LocationManager::class.java)
            while (!isStopping.get()) {
                val nowMs = System.currentTimeMillis()
                val hasLocPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                    this@VoiceAgentForegroundService,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        this@VoiceAgentForegroundService,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

                val speedKmh: Float? = if (hasLocPerm && locationManager != null) {
                    try {
                        val loc = locationManager.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                            ?: locationManager.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                        if (loc != null && loc.hasSpeed()) loc.speed * 3.6f else null
                    } catch (_: SecurityException) {
                        null
                    }
                } else {
                    null
                }

                if (speedKmh != null && speedKmh >= 1.5f) {
                    lastSpeechOrMotionMs = nowMs
                }

                val ui = HeloneStateStore.uiState.value
                val settings = com.helone.data.HeloneSettingsStore.settings.value
                val decision = AdaptiveScoStateMachine.evaluate(
                    AdaptiveScoInput(
                        isMusicActive = audioManager.isMusicActive,
                        speedKmh = speedKmh,
                        hasLocationPermission = hasLocPerm,
                        isBluetoothConnected = ui.btHeadsetConnected,
                        isCallActiveOrRinging = incomingCallActive.get(),
                        manualLockUntilMs = manualLockUntilMs,
                        lastSpeechOrMotionMs = lastSpeechOrMotionMs,
                        nowMs = nowMs,
                        speedThresholdKmh = settings.adaptiveSpeedThresholdKmh,
                        parkedIdleTimeoutMs = settings.adaptiveParkedIdleMinutes * 60_000L
                    )
                )

                HeloneStateStore.update { it.copy(adaptiveStatus = decision.statusLabel) }

                if (ui.agentState != AgentState.CAPTURING_CMD && ui.agentState != AgentState.SPEAKING_TTS) {
                    if (decision.useBtSco && !ui.scoActive && ui.btHeadsetConnected) {
                        audioRouter.acquireCommunicationSco()
                    } else if (!decision.useBtSco && ui.scoActive) {
                        audioRouter.releaseCommunicationSco()
                    }
                }
                delay(2_500L)
            }
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Helone Ride Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps offline voice assistant active during motorcycle rides"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun setAgentState(state: AgentState) {
        HeloneStateStore.update { it.copy(agentState = state) }
        updateForegroundNotification()
    }

    private fun syncAudioStatus() {
        val btConnected = audioRouter.isBluetoothHeadsetConnected()
        HeloneStateStore.update {
            it.copy(
                btHeadsetConnected = btConnected,
                scoActive = audioRouter.isBluetoothScoActive.value,
                activeInputDevice = audioRouter.activeInputDeviceName.value
            )
        }
    }

    private fun parseRideMode(rawMode: String?): RideMode {
        if (rawMode.isNullOrBlank()) {
            return HeloneStateStore.uiState.value.rideMode
        }
        return runCatching { RideMode.valueOf(rawMode) }
            .getOrElse { HeloneStateStore.uiState.value.rideMode }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val TAG = "VoiceAgentFgService"
        const val NOTIFICATION_CHANNEL_ID = "helone_ride_channel"
        const val NOTIFICATION_ID = 1001
        const val MEDIA_SESSION_TAG = "HeloneMediaSession"
        const val COMMAND_MAX_DURATION_MS = 5_000L
        const val INCOMING_CALL_CAPTURE_MS = 6_000L
        const val SILENCE_TIMEOUT_MS = 1_200L
        const val WAKE_CHIME_VOLUME = 85
        const val WAKE_CHIME_DURATION_MS = 120
    }
}
