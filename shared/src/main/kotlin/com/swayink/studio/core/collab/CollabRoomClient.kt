package com.swayink.studio.core.collab

import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

sealed interface CollabConnectOutcome {
    data class Accepted(val payload: CollabPacket.JoinAccepted) : CollabConnectOutcome
    data class Rejected(val reason: CollabRejectReason) : CollabConnectOutcome
    data class Failed(val error: Throwable) : CollabConnectOutcome
}

class CollabRoomClient(
    private val scope: CoroutineScope,
    private val hostAddress: String,
    private val port: Int,
    private val displayName: String,
    private val pin: String = "",
    private val clientId: String = "",
    private val onPeersChanged: (List<CollabPeer>, Int) -> Unit,
    private val onRemoteCursor: (RemoteCursorState) -> Unit,
    private val onRemoteLiveStroke: (peerId: String, layerId: String, stroke: Stroke?, isFinished: Boolean) -> Unit,
    private val onRemoteStrokeCommitted: (peerId: String, frameIndex: Int, layerId: String, stroke: Stroke) -> Unit,
    private val onRemoteUndoStroke: (peerId: String, frameIndex: Int, layerId: String, strokeId: String) -> Unit,
    private val onRemoteDocumentSync: (peerId: String, document: ProjectDocument) -> Unit,
    private val onDisconnected: (String) -> Unit,
    private val onRemoteLiveStrokeDelta: (peerId: String, layerId: String, strokeId: String, points: List<StrokePoint>, cursor: RemoteCursorState) -> Unit = { _, _, _, _, _ -> },
    private val onRemoteImageAsset: (peerId: String, assetFileName: String, dataBase64: String) -> Unit = { _, _, _ -> },
    private val onRemoteAssetRequest: (peerId: String, assetFileName: String) -> Unit = { _, _ -> }
) {

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var connected = false

    @Volatile
    var localPeerId: String = ""
        private set

    private var outbound: Channel<String>? = null
    private var ioJob: Job? = null
    private var knownPeers: List<CollabPeer> = emptyList()

    suspend fun connect(): CollabConnectOutcome = withContext(Dispatchers.IO) {
        try {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(hostAddress.trim(), port), 5000)
            s.soTimeout = 5000
            socket = s

            val writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))

            val joinReq = CollabPacket.JoinRequest(
                displayName = displayName.trim().ifBlank { "Artist" }.take(24),
                pin = pin.trim(),
                clientId = clientId
            )
            writer.write(CollabJson.encodeToString<CollabPacket>(joinReq))
            writer.write("\n")
            writer.flush()

            val firstLine = reader.readLine()
                ?: throw IllegalStateException("Server closed connection during handshake")
            val response = CollabJson.decodeFromString<CollabPacket>(firstLine)

            when (response) {
                is CollabPacket.JoinRejected -> {
                    runCatching { s.close() }
                    socket = null
                    return@withContext CollabConnectOutcome.Rejected(response.reason)
                }

                is CollabPacket.JoinAccepted -> {
                    s.soTimeout = 0
                    connected = true
                    localPeerId = response.assignedPeerId
                    knownPeers = response.peers

                    val channel = Channel<String>(Channel.UNLIMITED)
                    outbound = channel
                    ioJob = scope.launch(Dispatchers.IO) {
                        val writerJob = launch {
                            try {
                                for (line in channel) {
                                    writer.write(line)
                                    writer.write("\n")
                                    writer.flush()
                                }
                            } catch (_: Throwable) {
                            }
                        }
                        var disconnectReason = ""
                        try {
                            while (connected) {
                                val line = reader.readLine() ?: break
                                if (line.isBlank()) continue
                                val packet = runCatching {
                                    CollabJson.decodeFromString<CollabPacket>(line)
                                }.getOrNull() ?: continue
                                if (packet is CollabPacket.RoomClosingPacket) {
                                    disconnectReason = packet.reason
                                    break
                                }
                                handlePacket(packet)
                            }
                        } catch (t: Throwable) {
                            disconnectReason = t.message ?: ""
                        } finally {
                            connected = false
                            writerJob.cancel()
                            runCatching { s.close() }
                            socket = null
                            onDisconnected(disconnectReason)
                        }
                    }
                    return@withContext CollabConnectOutcome.Accepted(response)
                }

                else -> {
                    runCatching { s.close() }
                    socket = null
                    return@withContext CollabConnectOutcome.Rejected(CollabRejectReason.INVALID_REQUEST)
                }
            }
        } catch (t: Throwable) {
            runCatching { socket?.close() }
            socket = null
            return@withContext CollabConnectOutcome.Failed(t)
        }
    }

    fun send(packet: CollabPacket) {
        if (!connected) return
        val stamped = if (localPeerId.isNotEmpty()) stampBlankPeerId(packet, localPeerId) else packet
        val encoded = CollabJson.encodeToString<CollabPacket>(stamped)
        outbound?.trySend(encoded)
    }

    fun disconnect() {
        connected = false
        outbound?.close()
        outbound = null
        ioJob?.cancel()
        ioJob = null
        runCatching { socket?.close() }
        socket = null
    }

    private fun handlePacket(packet: CollabPacket) {
        when (packet) {
            is CollabPacket.PeerListUpdate -> {
                knownPeers = packet.peers
                onPeersChanged(packet.peers, packet.maxParticipants)
            }

            is CollabPacket.CursorUpdate -> {
                if (packet.peerId == localPeerId) return
                val peer = knownPeers.firstOrNull { it.peerId == packet.peerId }
                onRemoteCursor(
                    RemoteCursorState(
                        peerId = packet.peerId,
                        displayName = peer?.displayName ?: packet.peerId,
                        colorArgb = peer?.colorArgb ?: COLLAB_PEER_COLORS[0],
                        canvasX = packet.canvasX,
                        canvasY = packet.canvasY,
                        isDrawing = packet.isDrawing,
                        brushSize = packet.brushSize
                    )
                )
            }

            is CollabPacket.LiveStrokePacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteLiveStroke(packet.peerId, packet.layerId, packet.stroke, packet.isFinished)
            }

            is CollabPacket.LiveStrokeDeltaPacket -> {
                if (packet.peerId == localPeerId) return
                val peer = knownPeers.firstOrNull { it.peerId == packet.peerId }
                onRemoteLiveStrokeDelta(
                    packet.peerId,
                    packet.layerId,
                    packet.strokeId,
                    packet.points,
                    RemoteCursorState(
                        peerId = packet.peerId,
                        displayName = peer?.displayName ?: packet.peerId,
                        colorArgb = peer?.colorArgb ?: COLLAB_PEER_COLORS[0],
                        canvasX = packet.canvasX,
                        canvasY = packet.canvasY,
                        isDrawing = true,
                        brushSize = packet.brushSize
                    )
                )
            }

            is CollabPacket.ImageAssetPacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteImageAsset(packet.peerId, packet.assetFileName, packet.dataBase64)
            }

            is CollabPacket.AssetRequestPacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteAssetRequest(packet.peerId, packet.assetFileName)
            }

            is CollabPacket.StrokeCommittedPacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteStrokeCommitted(packet.peerId, packet.frameIndex, packet.layerId, packet.stroke)
            }

            is CollabPacket.UndoStrokePacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteUndoStroke(packet.peerId, packet.frameIndex, packet.layerId, packet.strokeId)
            }

            is CollabPacket.DocumentSyncPacket -> {
                if (packet.peerId == localPeerId) return
                onRemoteDocumentSync(packet.peerId, packet.document)
            }

            else -> Unit
        }
    }
}
