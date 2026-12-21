package com.swayink.studio.core.collab

import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val DEFAULT_COLLAB_PORT = 27182
const val DEFAULT_DISCOVERY_PORT = 27183
const val MIN_COLLAB_PARTICIPANTS = 2
const val MAX_COLLAB_PARTICIPANTS = 8
const val DEFAULT_COLLAB_PARTICIPANTS = 4

val COLLAB_PEER_COLORS = listOf(
    0xFFE85A34.toInt(),
    0xFF3E7CB1.toInt(),
    0xFF5BB583.toInt(),
    0xFFB84DFF.toInt(),
    0xFFE0A443.toInt(),
    0xFFFF3366.toInt(),
    0xFF28C8FF.toInt(),
    0xFF8CD95C.toInt()
)

val CollabJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "kind"
}

@Serializable
enum class CollabRole {
    OFFLINE,
    HOST,
    GUEST
}

enum class CollabConnectionMode {
    INTERNET_RELAY,
    LOCAL_LAN
}

@Serializable
enum class CollabRejectReason {
    ROOM_FULL,
    INVALID_PIN,
    INVALID_REQUEST,
    ROOM_NOT_FOUND
}

@Serializable
data class CollabPeer(
    val peerId: String,
    val displayName: String,
    val colorArgb: Int,
    val isHost: Boolean = false
)

@Serializable
data class RemoteCursorState(
    val peerId: String,
    val displayName: String,
    val colorArgb: Int,
    val canvasX: Float,
    val canvasY: Float,
    val isDrawing: Boolean = false,
    val brushSize: Float = 14f,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class LanBeaconPayload(
    val roomName: String,
    val hostName: String,
    val tcpPort: Int,
    val hostAddresses: List<String>,
    val currentCount: Int,
    val maxParticipants: Int,
    val hasPin: Boolean = false
)

data class DiscoveredLanRoom(
    val key: String,
    val roomName: String,
    val hostName: String,
    val hostAddress: String,
    val tcpPort: Int,
    val currentCount: Int,
    val maxParticipants: Int,
    val hasPin: Boolean,
    val lastSeenMs: Long
)

@Serializable
sealed interface CollabPacket {

    @Serializable
    @SerialName("join_request")
    data class JoinRequest(
        val displayName: String,
        val pin: String = "",
        val clientId: String = ""
    ) : CollabPacket

    @Serializable
    @SerialName("join_accepted")
    data class JoinAccepted(
        val assignedPeerId: String,
        val assignedColorArgb: Int,
        val roomName: String,
        val maxParticipants: Int,
        val peers: List<CollabPeer>,
        val document: ProjectDocument,
        val initialRoomSeq: Long = 0L
    ) : CollabPacket

    @Serializable
    @SerialName("join_rejected")
    data class JoinRejected(
        val reason: CollabRejectReason
    ) : CollabPacket

    @Serializable
    @SerialName("peer_list")
    data class PeerListUpdate(
        val peers: List<CollabPeer>,
        val maxParticipants: Int
    ) : CollabPacket

    @Serializable
    @SerialName("cursor")
    data class CursorUpdate(
        val peerId: String,
        val canvasX: Float,
        val canvasY: Float,
        val isDrawing: Boolean,
        val brushSize: Float
    ) : CollabPacket

    @Serializable
    @SerialName("live_stroke")
    data class LiveStrokePacket(
        val peerId: String,
        val layerId: String,
        val stroke: Stroke? = null,
        val isFinished: Boolean = false
    ) : CollabPacket

    @Serializable
    @SerialName("live_stroke_delta")
    data class LiveStrokeDeltaPacket(
        val peerId: String,
        val layerId: String,
        val strokeId: String,
        val points: List<StrokePoint>,
        val canvasX: Float,
        val canvasY: Float,
        val brushSize: Float
    ) : CollabPacket

    @Serializable
    @SerialName("image_asset")
    data class ImageAssetPacket(
        val peerId: String,
        val assetFileName: String,
        val mimeType: String = "image/jpeg",
        val dataBase64: String
    ) : CollabPacket

    @Serializable
    @SerialName("asset_request")
    data class AssetRequestPacket(
        val peerId: String,
        val assetFileName: String
    ) : CollabPacket

    @Serializable
    @SerialName("stroke_committed")
    data class StrokeCommittedPacket(
        val peerId: String,
        val frameIndex: Int,
        val layerId: String,
        val stroke: Stroke
    ) : CollabPacket

    @Serializable
    @SerialName("undo_stroke")
    data class UndoStrokePacket(
        val peerId: String,
        val frameIndex: Int,
        val layerId: String,
        val strokeId: String
    ) : CollabPacket

    @Serializable
    @SerialName("document_sync")
    data class DocumentSyncPacket(
        val peerId: String,
        val document: ProjectDocument,
        val latestRoomSeq: Long = 0L
    ) : CollabPacket

    @Serializable
    @SerialName("client_op")
    data class ClientOpPacket(
        val peerId: String,
        val opSeq: Long,
        val inner: CollabPacket
    ) : CollabPacket

    @Serializable
    @SerialName("client_op_ack")
    data class ClientOpAckPacket(
        val peerId: String,
        val opSeq: Long
    ) : CollabPacket

    @Serializable
    @SerialName("room_event")
    data class RoomEventPacket(
        val roomSeq: Long,
        val inner: CollabPacket
    ) : CollabPacket

    @Serializable
    @SerialName("room_event_batch")
    data class RoomEventBatchPacket(
        val events: List<RoomEventPacket>,
        val latestRoomSeq: Long
    ) : CollabPacket

    @Serializable
    @SerialName("sync_range_req")
    data class SyncRangeRequest(
        val peerId: String,
        val clientId: String,
        val fromRoomSeq: Long
    ) : CollabPacket

    @Serializable
    @SerialName("room_seq_pulse")
    data class RoomSeqPulse(
        val latestRoomSeq: Long
    ) : CollabPacket

    @Serializable
    @SerialName("room_closing")
    data class RoomClosingPacket(
        val reason: String = ""
    ) : CollabPacket

    @Serializable
    @SerialName("ping")
    data class PingPacket(val ts: Long, val peerId: String = "") : CollabPacket

    @Serializable
    @SerialName("pong")
    data class PongPacket(val ts: Long) : CollabPacket

    @Serializable
    @SerialName("peer_leave")
    data class PeerLeavePacket(val peerId: String) : CollabPacket
}

internal fun stampBlankPeerId(
    packet: CollabPacket,
    fallbackPeerId: String,
    overwrite: Boolean = false
): CollabPacket {
    if (fallbackPeerId.isBlank()) return packet
    return when (packet) {
        is CollabPacket.CursorUpdate -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.LiveStrokePacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.LiveStrokeDeltaPacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.ImageAssetPacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.AssetRequestPacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.StrokeCommittedPacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.UndoStrokePacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        is CollabPacket.DocumentSyncPacket -> if (overwrite || packet.peerId.isBlank()) packet.copy(peerId = fallbackPeerId) else packet
        else -> packet
    }
}

internal fun extractPacketPeerId(packet: CollabPacket): String? = when (packet) {
    is CollabPacket.CursorUpdate -> packet.peerId
    is CollabPacket.LiveStrokePacket -> packet.peerId
    is CollabPacket.LiveStrokeDeltaPacket -> packet.peerId
    is CollabPacket.ImageAssetPacket -> packet.peerId
    is CollabPacket.AssetRequestPacket -> packet.peerId
    is CollabPacket.StrokeCommittedPacket -> packet.peerId
    is CollabPacket.UndoStrokePacket -> packet.peerId
    is CollabPacket.DocumentSyncPacket -> packet.peerId
    is CollabPacket.ClientOpPacket -> packet.peerId
    else -> null
}

data class CollabSessionSnapshot(
    val role: CollabRole = CollabRole.OFFLINE,
    val connectionMode: CollabConnectionMode = CollabConnectionMode.INTERNET_RELAY,
    val roomCode: String = "",
    val roomName: String = "",
    val localPeerId: String = "",
    val hostAddresses: List<String> = emptyList(),
    val tcpPort: Int = DEFAULT_COLLAB_PORT,
    val pin: String = "",
    val maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
    val peers: List<CollabPeer> = emptyList(),
    val remoteCursors: List<RemoteCursorState> = emptyList(),
    val remoteLiveStrokes: List<Pair<String, Stroke>> = emptyList(),
    val discoveredRooms: List<DiscoveredLanRoom> = emptyList(),
    val isConnecting: Boolean = false,
    val rejectReason: CollabRejectReason? = null,
    val connectionFailed: Boolean = false,
    val isPublic: Boolean = false
) {
    val isActive: Boolean get() = role != CollabRole.OFFLINE
}

data class CollabLiveVisualState(
    val remoteCursors: List<RemoteCursorState> = emptyList(),
    val remoteLiveStrokes: List<Pair<String, Stroke>> = emptyList()
)

object CollabAssetSanitizer {
    private val validFileNameRegex = Regex("^[a-zA-Z0-9._-]+$")

    fun isValidAssetFileName(name: String): Boolean {
        return name.isNotBlank() &&
            name.length <= 120 &&
            !name.contains("..") &&
            validFileNameRegex.matches(name)
    }
}
