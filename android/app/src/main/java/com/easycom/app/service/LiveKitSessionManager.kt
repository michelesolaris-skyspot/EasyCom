package com.easycom.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import com.easycom.app.data.CameraFacing
import com.easycom.app.data.FirebaseRepository
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.AudioOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.audio.NoAudioHandler
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoPreset169
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import livekit.org.webrtc.VideoFrame
import livekit.org.webrtc.VideoSink
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

data class LiveKitUiState(
    val connected: Boolean = false,
    val roomId: String = "",
    val micEnabled: Boolean = false,
    val cameraEnabled: Boolean = false,
    val remoteAudioActive: Boolean = false,
    val speakerOn: Boolean = true,
    val remoteVideoTrack: VideoTrack? = null,
    val masterCallVolumeZero: Boolean = false,
    val error: String? = null
)

class LiveKitSessionManager(
    private val context: Context,
    private val repository: FirebaseRepository
) {
    enum class SessionOwner {
        NONE,
        LOCATION_SERVICE,
        SILENT_SERVICE,
        BRIDGE_ACTIVITY,
        MASTER
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var eventJob: Job? = null
    private var sessionStartMs: Long = 0L
    private var currentFamilyId: String = ""
    private var slaveSilentIncomingMute: Boolean = false

    @Volatile
    var currentOwner: SessionOwner = SessionOwner.NONE
        private set

    private var sessionWakeLock: PowerManager.WakeLock? = null
    private var sessionWifiLock: WifiManager.WifiLock? = null
    private var masterAudioHandler: AudioSwitchHandler? = null

    private val _uiState = MutableStateFlow(LiveKitUiState())
    val uiState: StateFlow<LiveKitUiState> = _uiState.asStateFlow()

    val currentRoom: Room?
        get() = room

    @SuppressLint("WakelockTimeout")
    private fun acquireSessionLocks() {
        releaseSessionLocks()
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            sessionWakeLock = pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "EasyCom:SlaveAudioSession"
            )?.apply {
                setReferenceCounted(false)
                acquire(30 * 60_000L)
            }
        }
        runCatching {
            val wm = context.applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            sessionWifiLock = wm?.createWifiLock(wifiMode, "EasyCom:SlaveWifiSession")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseSessionLocks() {
        runCatching {
            if (sessionWakeLock?.isHeld == true) sessionWakeLock?.release()
        }
        sessionWakeLock = null
        runCatching {
            if (sessionWifiLock?.isHeld == true) sessionWifiLock?.release()
        }
        sessionWifiLock = null
    }

    private fun isCallVolumeZero(): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        return runCatching { am.getStreamVolume(AudioManager.STREAM_VOICE_CALL) <= 0 }.getOrDefault(false)
    }

    suspend fun connectSlaveMonitor(
        familyId: String,
        slaveUid: String = "",
        url: String,
        token: String,
        enableCamera: Boolean,
        cameraFacing: CameraFacing,
        allowIncomingAudio: Boolean,
        owner: SessionOwner = SessionOwner.SILENT_SERVICE,
        onHardwareSilence: (() -> Unit)? = null,
        onCameraBlocked: (() -> Unit)? = null
    ) {
        disconnect()
        currentOwner = owner
        currentFamilyId = familyId
        sessionStartMs = System.currentTimeMillis()
        slaveSilentIncomingMute = !allowIncomingAudio

        acquireSessionLocks()
        val audioManager = context.getSystemService(AudioManager::class.java)
        val inCall = runCatching {
            val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
            mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
        }.getOrDefault(false)

        if (!inCall) {
            runCatching { audioManager?.isMicrophoneMute = false }
            applySlaveAudioRouting(allowIncomingAudio)
        } else if (enableCamera) {
            SilentMonitorCoordinator.reportStatus(
                context,
                familyId,
                slaveUid,
                "Slave in chiamata — avvio Video..."
            )
        }

        val nonZeroSeen = AtomicBoolean(false)
        val silenceEscalated = AtomicBoolean(false)
        val consecutiveZeroFrames = AtomicInteger(0)

        val overrides = LiveKitOverrides(
            audioOptions = AudioOptions(
                audioHandler = NoAudioHandler(),
                javaAudioDeviceModuleCustomizer = { builder ->
                    builder.setAudioSource(MediaRecorder.AudioSource.MIC)
                    builder.setUseHardwareNoiseSuppressor(false)
                    builder.setUseHardwareAcousticEchoCanceler(allowIncomingAudio)
                    builder.setAudioRecordErrorCallback(
                        object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                            override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                                val msg = errorMessage.orEmpty().take(70)
                                SilentMonitorCoordinator.reportStatus(
                                    context,
                                    familyId,
                                    slaveUid,
                                    "ERR AudioRecord init: $msg"
                                )
                                _uiState.value = _uiState.value.copy(error = "AudioRecord init: $msg")
                            }

                            override fun onWebRtcAudioRecordStartError(
                                errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                                errorMessage: String?
                            ) {
                                val msg = errorMessage.orEmpty().take(60)
                                SilentMonitorCoordinator.reportStatus(
                                    context,
                                    familyId,
                                    slaveUid,
                                    "ERR AudioRecord start (${errorCode?.name ?: "?"}): $msg"
                                )
                                _uiState.value = _uiState.value.copy(error = "AudioRecord start: $msg")
                            }

                            override fun onWebRtcAudioRecordError(errorMessage: String?) {
                                val msg = errorMessage.orEmpty().take(70)
                                SilentMonitorCoordinator.reportStatus(
                                    context,
                                    familyId,
                                    slaveUid,
                                    "ERR AudioRecord: $msg"
                                )
                                _uiState.value = _uiState.value.copy(error = "AudioRecord: $msg")
                            }
                        }
                    )
                    builder.setSamplesReadyCallback(
                        JavaAudioDeviceModule.SamplesReadyCallback { samples ->
                            val data = samples?.data ?: return@SamplesReadyCallback
                            var hasSignal = false
                            var i = 0
                            while (i < data.size) {
                                if (data[i].toInt() != 0) {
                                    hasSignal = true
                                    break
                                }
                                i++
                            }
                            if (hasSignal) {
                                consecutiveZeroFrames.set(0)
                                if (nonZeroSeen.compareAndSet(false, true)) {
                                    SilentMonitorCoordinator.reportStatus(
                                        context,
                                        familyId,
                                        slaveUid,
                                        "MIC_LIVE_OK (audio attivo)"
                                    )
                                }
                            } else if (!nonZeroSeen.get()) {
                                if (consecutiveZeroFrames.incrementAndGet() >= 350 &&
                                    silenceEscalated.compareAndSet(false, true)
                                ) {
                                    val statusText = if (inCall) {
                                        "ATTENZIONE: Slave in chiamata — microfono occupato dal sistema"
                                    } else {
                                        "ATTENZIONE: audio 0 dB dal sistema, provo Bridge..."
                                    }
                                    SilentMonitorCoordinator.reportStatus(
                                        context,
                                        familyId,
                                        slaveUid,
                                        statusText
                                    )
                                    if (!inCall) {
                                        scope.launch {
                                            onHardwareSilence?.invoke()
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            )
        )

        val desiredPos = if (cameraFacing == CameraFacing.FRONT) {
            CameraPosition.FRONT
        } else {
            CameraPosition.BACK
        }
        val roomOptions = RoomOptions(
            audioTrackCaptureDefaults = LocalAudioTrackOptions(
                noiseSuppression = false,
                echoCancellation = allowIncomingAudio,
                autoGainControl = true,
                highPassFilter = false,
                typingNoiseDetection = false
            ),
            videoTrackCaptureDefaults = LocalVideoTrackOptions(
                position = desiredPos,
                captureParams = VideoPreset169.H540.capture
            )
        )

        val newRoom = LiveKit.create(
            appContext = context.applicationContext,
            options = roomOptions,
            overrides = overrides
        )
        room = newRoom

        eventJob = scope.launch {
            newRoom.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed -> {
                        val track = event.track
                        if (track is RemoteAudioTrack) {
                            track.setVolume(if (slaveSilentIncomingMute) 0.0 else 1.0)
                        }
                    }
                    is RoomEvent.Disconnected -> {
                        _uiState.value = LiveKitUiState()
                    }
                    else -> Unit
                }
            }
        }

        runCatching {
            newRoom.connect(url, token)

            // Pubblicazione Audio indipendente (non blocca la fotocamera se il microfono è occupato in chiamata)
            runCatching {
                newRoom.localParticipant.setMicrophoneEnabled(true)
                if (newRoom.localParticipant.audioTrackPublications.isEmpty()) {
                    delay(300L)
                    newRoom.localParticipant.setMicrophoneEnabled(true)
                }
            }
            val micOk = newRoom.localParticipant.audioTrackPublications.isNotEmpty()
            if (!micOk && !enableCamera) {
                val msg = if (inCall) {
                    "ATTENZIONE: Slave in chiamata — microfono occupato dal sistema"
                } else {
                    "ERR: traccia microfono non pubblicata"
                }
                SilentMonitorCoordinator.reportStatus(context, familyId, slaveUid, msg)
                _uiState.value = _uiState.value.copy(error = msg)
                return@runCatching
            }

            var cameraOk = false
            if (enableCamera) {
                runCatching {
                    newRoom.localParticipant.setCameraEnabled(true)
                    if (newRoom.localParticipant.videoTrackPublications.isEmpty()) {
                        delay(350L)
                        newRoom.localParticipant.setCameraEnabled(true)
                    }
                    val localVideo = newRoom.localParticipant
                        .getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
                    if (localVideo == null) {
                        SilentMonitorCoordinator.reportStatus(
                            context,
                            familyId,
                            slaveUid,
                            "ERR Camera: traccia video non pubblicata"
                        )
                        onCameraBlocked?.invoke()
                    } else {
                        cameraOk = true
                        val firstFrameSeen = AtomicBoolean(false)
                        val probeSink = object : VideoSink {
                            override fun onFrame(frame: VideoFrame?) {
                                if (frame != null && firstFrameSeen.compareAndSet(false, true)) {
                                    runCatching { localVideo.removeRenderer(this) }
                                    SilentMonitorCoordinator.reportStatus(
                                        context,
                                        familyId,
                                        slaveUid,
                                        "VIDEO_LIVE_OK (fotocamera attiva)"
                                    )
                                }
                            }
                        }
                        localVideo.addRenderer(probeSink)
                        scope.launch {
                            delay(4_000L)
                            if (room === newRoom && !firstFrameSeen.get()) {
                                runCatching { localVideo.removeRenderer(probeSink) }
                                SilentMonitorCoordinator.reportStatus(
                                    context,
                                    familyId,
                                    slaveUid,
                                    "ATTENZIONE: camera 0 frame a schermo spento, provo Bridge..."
                                )
                                onCameraBlocked?.invoke()
                            }
                        }
                    }
                }.onFailure { camErr ->
                    val errMsg = camErr.localizedMessage?.take(65) ?: "errore apertura Camera2"
                    SilentMonitorCoordinator.reportStatus(
                        context,
                        familyId,
                        slaveUid,
                        "ERR Camera: $errMsg"
                    )
                    onCameraBlocked?.invoke()
                }
            }

            _uiState.value = LiveKitUiState(
                connected = true,
                roomId = newRoom.name.orEmpty(),
                micEnabled = micOk,
                cameraEnabled = cameraOk,
                speakerOn = allowIncomingAudio
            )
            if (micOk && !enableCamera && !nonZeroSeen.get()) {
                SilentMonitorCoordinator.reportStatus(
                    context,
                    familyId,
                    slaveUid,
                    "MIC_LIVE_OK (in attesa campioni...)"
                )
            }
        }.onFailure { err ->
            _uiState.value = LiveKitUiState(error = err.localizedMessage)
            SilentMonitorCoordinator.reportStatus(
                context,
                familyId,
                slaveUid,
                "ERR LiveKit: ${err.localizedMessage ?: "connessione fallita"}"
            )
        }
    }

    private fun applySlaveAudioRouting(allowIncomingAudio: Boolean) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            if (allowIncomingAudio) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = am.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        am.setCommunicationDevice(speaker)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = false
                }
                am.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    fun setSlaveAllowIncomingAudio(allow: Boolean) {
        slaveSilentIncomingMute = !allow
        applySlaveAudioRouting(allow)
        _uiState.value = _uiState.value.copy(speakerOn = allow)
        val activeRoom = room ?: return
        activeRoom.remoteParticipants.values.forEach { participant ->
            participant.audioTrackPublications.forEach { (_, track) ->
                (track as? RemoteAudioTrack)?.setVolume(if (allow) 1.0 else 0.0)
            }
        }
    }

    suspend fun connectMasterMonitor(
        familyId: String,
        url: String,
        token: String,
        enableMicInitially: Boolean
    ) {
        disconnect()
        currentOwner = SessionOwner.MASTER
        currentFamilyId = familyId
        sessionStartMs = System.currentTimeMillis()
        slaveSilentIncomingMute = false

        val handler = AudioSwitchHandler(context.applicationContext).apply {
            preferredDeviceList = listOf(
                AudioDevice.BluetoothHeadset::class.java,
                AudioDevice.WiredHeadset::class.java,
                AudioDevice.Speakerphone::class.java,
                AudioDevice.Earpiece::class.java
            )
            audioMode = AudioManager.MODE_IN_COMMUNICATION
            forceHandleAudioRouting = true
        }
        masterAudioHandler = handler

        val overrides = LiveKitOverrides(
            audioOptions = AudioOptions(audioHandler = handler)
        )
        val newRoom = LiveKit.create(
            appContext = context.applicationContext,
            options = RoomOptions(adaptiveStream = false, dynacast = true),
            overrides = overrides
        )
        room = newRoom

        eventJob = scope.launch {
            newRoom.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed -> {
                        val track = event.track
                        if (track is RemoteAudioTrack) {
                            track.setVolume(1.0)
                            setMasterSpeakerphone(_uiState.value.speakerOn)
                            _uiState.value = _uiState.value.copy(
                                remoteAudioActive = true,
                                masterCallVolumeZero = isCallVolumeZero()
                            )
                        }
                        if (track is VideoTrack) {
                            _uiState.value = _uiState.value.copy(remoteVideoTrack = track)
                        }
                    }
                    is RoomEvent.TrackUnsubscribed -> {
                        if (event.track is RemoteAudioTrack) {
                            _uiState.value = _uiState.value.copy(remoteAudioActive = false)
                        }
                        if (event.track is VideoTrack) {
                            _uiState.value = _uiState.value.copy(remoteVideoTrack = null)
                        }
                    }
                    is RoomEvent.ParticipantDisconnected -> {
                        _uiState.value = _uiState.value.copy(
                            remoteAudioActive = false,
                            remoteVideoTrack = null
                        )
                    }
                    is RoomEvent.Disconnected -> {
                        _uiState.value = LiveKitUiState()
                    }
                    else -> Unit
                }
            }
        }

        runCatching {
            newRoom.connect(url, token)
            newRoom.localParticipant.setMicrophoneEnabled(enableMicInitially)
            setMasterSpeakerphone(true)

            var hasExistingAudio = false
            var existingVideo: VideoTrack? = null
            newRoom.remoteParticipants.values.forEach { participant ->
                participant.audioTrackPublications.forEach { (_, track) ->
                    (track as? RemoteAudioTrack)?.let { audioTrack ->
                        audioTrack.setVolume(1.0)
                        hasExistingAudio = true
                    }
                }
                participant.videoTrackPublications.forEach { (_, track) ->
                    if (existingVideo == null && track is VideoTrack) {
                        existingVideo = track
                    }
                }
            }

            _uiState.value = _uiState.value.copy(
                connected = true,
                roomId = newRoom.name.orEmpty(),
                micEnabled = enableMicInitially,
                cameraEnabled = false,
                remoteAudioActive = _uiState.value.remoteAudioActive || hasExistingAudio,
                remoteVideoTrack = _uiState.value.remoteVideoTrack ?: existingVideo,
                speakerOn = true,
                masterCallVolumeZero = isCallVolumeZero(),
                error = null
            )
        }.onFailure { err ->
            _uiState.value = LiveKitUiState(error = err.localizedMessage)
        }
    }

    fun setMasterSpeakerphone(enabled: Boolean) {
        masterAudioHandler?.let { handler ->
            runCatching {
                val target = handler.availableAudioDevices.firstOrNull {
                    if (enabled) it is AudioDevice.Speakerphone else it is AudioDevice.Earpiece
                }
                if (target != null) {
                    handler.selectDevice(target)
                }
            }
        }
        val audioManager = context.getSystemService(AudioManager::class.java)
        if (audioManager != null) {
            runCatching {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (enabled) {
                        val speaker = audioManager.availableCommunicationDevices
                            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        if (speaker != null) {
                            audioManager.setCommunicationDevice(speaker)
                        }
                    } else {
                        val earpiece = audioManager.availableCommunicationDevices
                            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        if (earpiece != null) {
                            audioManager.setCommunicationDevice(earpiece)
                        } else {
                            audioManager.clearCommunicationDevice()
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = enabled
                }
            }
        }
        _uiState.value = _uiState.value.copy(
            speakerOn = enabled,
            masterCallVolumeZero = isCallVolumeZero()
        )
    }

    suspend fun setLocalMicrophoneEnabled(enabled: Boolean) {
        runCatching {
            room?.localParticipant?.setMicrophoneEnabled(enabled)
            _uiState.value = _uiState.value.copy(micEnabled = enabled)
        }
    }

    fun disconnectIfOwnedBy(owner: SessionOwner) {
        if (currentOwner == owner) {
            disconnect()
        }
    }

    fun disconnect() {
        val elapsedMs = if (sessionStartMs > 0L) System.currentTimeMillis() - sessionStartMs else 0L
        val familyId = currentFamilyId
        sessionStartMs = 0L
        currentOwner = SessionOwner.NONE

        eventJob?.cancel()
        eventJob = null

        runCatching {
            room?.disconnect()
            room?.release()
        }
        room = null
        masterAudioHandler = null
        releaseSessionLocks()

        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            if (am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = false
                }
                am.mode = AudioManager.MODE_NORMAL
            }
        }
        _uiState.value = LiveKitUiState()

        if (elapsedMs > 2_000L && familyId.isNotBlank()) {
            val minutes = ceil(elapsedMs / 60_000.0).toInt().coerceAtLeast(1)
            scope.launch(Dispatchers.IO) {
                repository.reportLiveKitMinutes(familyId, minutes)
            }
        }
    }
}
