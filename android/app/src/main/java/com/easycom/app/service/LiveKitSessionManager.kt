package com.easycom.app.service

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.easycom.app.data.CameraFacing
import com.easycom.app.data.FirebaseRepository
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil

data class LiveKitUiState(
    val connected: Boolean = false,
    val roomId: String = "",
    val micEnabled: Boolean = false,
    val cameraEnabled: Boolean = false,
    val remoteAudioActive: Boolean = false,
    val speakerOn: Boolean = true,
    val remoteVideoTrack: VideoTrack? = null,
    val error: String? = null
)

class LiveKitSessionManager(
    private val context: Context,
    private val repository: FirebaseRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var eventJob: Job? = null
    private var sessionStartMs: Long = 0L
    private var currentFamilyId: String = ""
    private var slaveSilentIncomingMute: Boolean = false

    private val _uiState = MutableStateFlow(LiveKitUiState())
    val uiState: StateFlow<LiveKitUiState> = _uiState.asStateFlow()

    val currentRoom: Room?
        get() = room

    suspend fun connectSlaveMonitor(
        familyId: String,
        slaveUid: String = "",
        url: String,
        token: String,
        enableCamera: Boolean,
        cameraFacing: CameraFacing,
        allowIncomingAudio: Boolean
    ) {
        disconnect()
        currentFamilyId = familyId
        sessionStartMs = System.currentTimeMillis()
        slaveSilentIncomingMute = !allowIncomingAudio

        setMasterSpeakerphone(allowIncomingAudio)

        val newRoom = LiveKit.create(context.applicationContext)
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
            newRoom.localParticipant.setMicrophoneEnabled(true)
            if (enableCamera) {
                val pos = if (cameraFacing == CameraFacing.FRONT) {
                    CameraPosition.FRONT
                } else {
                    CameraPosition.BACK
                }
                newRoom.localParticipant.setCameraEnabled(true)
                val videoTrack = newRoom.localParticipant
                    .getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
                videoTrack?.restartTrack(LocalVideoTrackOptions(position = pos))
            }
            _uiState.value = LiveKitUiState(
                connected = true,
                roomId = newRoom.name.orEmpty(),
                micEnabled = true,
                cameraEnabled = enableCamera,
                speakerOn = allowIncomingAudio
            )
            SilentMonitorCoordinator.reportStatus(context, familyId, slaveUid, "MIC_LIVE_OK")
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

    fun setSlaveAllowIncomingAudio(allow: Boolean) {
        slaveSilentIncomingMute = !allow
        setMasterSpeakerphone(allow)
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
        currentFamilyId = familyId
        sessionStartMs = System.currentTimeMillis()
        slaveSilentIncomingMute = false

        setMasterSpeakerphone(true)

        val newRoom = LiveKit.create(context.applicationContext)
        room = newRoom

        eventJob = scope.launch {
            newRoom.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed -> {
                        val track = event.track
                        if (track is RemoteAudioTrack) {
                            track.setVolume(1.0)
                            setMasterSpeakerphone(_uiState.value.speakerOn)
                            _uiState.value = _uiState.value.copy(remoteAudioActive = true)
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
            _uiState.value = LiveKitUiState(
                connected = true,
                roomId = newRoom.name.orEmpty(),
                micEnabled = enableMicInitially,
                cameraEnabled = false,
                remoteAudioActive = false,
                speakerOn = true
            )
        }.onFailure { err ->
            _uiState.value = LiveKitUiState(error = err.localizedMessage)
        }
    }

    fun setMasterSpeakerphone(enabled: Boolean) {
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            audioManager.mode = if (enabled) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = enabled
            }
        }
        _uiState.value = _uiState.value.copy(speakerOn = enabled)
    }

    suspend fun setLocalMicrophoneEnabled(enabled: Boolean) {
        runCatching {
            room?.localParticipant?.setMicrophoneEnabled(enabled)
            _uiState.value = _uiState.value.copy(micEnabled = enabled)
        }
    }

    fun disconnect() {
        val elapsedMs = if (sessionStartMs > 0L) System.currentTimeMillis() - sessionStartMs else 0L
        val familyId = currentFamilyId
        sessionStartMs = 0L

        eventJob?.cancel()
        eventJob = null

        runCatching {
            room?.disconnect()
            room?.release()
        }
        room = null
        setMasterSpeakerphone(false)
        _uiState.value = LiveKitUiState()

        if (elapsedMs > 2_000L && familyId.isNotBlank()) {
            val minutes = ceil(elapsedMs / 60_000.0).toInt().coerceAtLeast(1)
            scope.launch(Dispatchers.IO) {
                repository.reportLiveKitMinutes(familyId, minutes)
            }
        }
    }
}
