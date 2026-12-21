package com.swayink.studio.core.collab

import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.newStudioId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class CollabRoomHost(
    private val scope: CoroutineScope,
    val roomName: String,
    hostDisplayName: String,
    initialMaxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
    private val configuredPort: Int = DEFAULT_COLLAB_PORT,
    val pin: String = "",
    private val enableLanBroadcast: Boolean = true,
    private val discoveryPort: Int = DEFAULT_DISCOVERY_PORT,
    private val documentProvider: () -> ProjectDocument,
    private val onPeersChanged: (List<CollabPeer>, Int) -> Unit,
    private val onRemoteCursor: (RemoteCursorState) -> Unit,
    private val onRemoteLiveStroke: (peerId: String, layerId: String, stroke: Stroke?, isFinished: Boolean) -> Unit,
    private val onRemoteStrokeCommitted: (peerId: String, frameIndex: Int, layerId: String, stroke: Stroke) -> Unit,
    private val onRemoteUndoStroke: (peerId: String, frameIndex: Int, layerId: String, strokeId: String) -> Unit,
    private val onRemoteDocumentSync: (peerId: String, document: ProjectDocument) -> Unit,
    private val onRemoteLiveStrokeDelta: (peerId: String, layerId: String, strokeId: String, points: List<StrokePoint>, cursor: RemoteCursorState) -> Unit = { _, _, _, _, _ -> },
    private val onRemoteImageAsset: (peerId: String, assetFileName: String, dataBase64: String) -> Unit = { _, _, _ -> },
    private val onRemoteAssetRequest: (peerId: String, assetFileName: String) -> Unit = { _, _ -> }
) {

    private class GuestConnection(
        val peer: CollabPeer,
        val socket: Socket,
        val outbound: Channel<String> = Channel(Channel.UNLIMITED)
    )

    val hostPeerId: String = "host"
    private val safeHostName = hostDisplayName.ifBlank { "Host" }.take(24)
    private val hostPeer = CollabPeer(
        peerId = hostPeerId,
        displayName = safeHostName,
        colorArgb = COLLAB_PEER_COLORS[0],
        isHost = true
    )

    private val colorSlotCounter = AtomicInteger(1)
    private val maxLimit = AtomicInteger(
        initialMaxParticipants.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
    )
    private val joinLock = Any()
    private val peersMap = ConcurrentHashMap<String, CollabPeer>()
    private val guests = ConcurrentHashMap<String, GuestConnection>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false

    private var acceptJob: Job? = null
    private var beaconJob: Job? = null

    val actualPort: Int
        get() = serverSocket?.localPort ?: configuredPort

    val maxParticipants: Int
        get() = maxLimit.get()

    fun currentPeers(): List<CollabPeer> {
        val list = peersMap.values.toList()
        return list.sortedWith(compareByDescending<CollabPeer> { it.isHost }.thenBy { it.peerId })
    }

    fun start(): Int {
        if (running) return actualPort
        peersMap.clear()
        peersMap[hostPeerId] = hostPeer
        val ss = ServerSocket(configuredPort).apply {
            reuseAddress = true
        }
        serverSocket = ss
        running = true
        onPeersChanged(currentPeers(), maxLimit.get())

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && running) {
                val clientSocket = runCatching { ss.accept() }.getOrNull() ?: break
                launch {
                    handleIncomingSocket(clientSocket)
                }
            }
        }

        if (enableLanBroadcast) {
            beaconJob = scope.launch(Dispatchers.IO) {
                var udp: DatagramSocket? = null
                runCatching {
                    udp = DatagramSocket().apply { broadcast = true }
                    while (isActive && running) {
                        val payload = LanBeaconPayload(
                            roomName = roomName,
                            hostName = safeHostName,
                            tcpPort = ss.localPort,
                            hostAddresses = NetworkAddressHelper.findLocalIpv4Addresses(),
                            currentCount = peersMap.size,
                            maxParticipants = maxLimit.get(),
                            hasPin = pin.isNotBlank()
                        )
                        val bytes = CollabJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
                        val packet = DatagramPacket(
                            bytes,
                            bytes.size,
                            InetAddress.getByName("255.255.255.255"),
                            discoveryPort
                        )
                        runCatching { udp?.send(packet) }
                        delay(2000L)
                    }
                }
                runCatching { udp?.close() }
            }
        }

        return ss.localPort
    }

    fun updateMaxParticipants(newMax: Int) {
        val clamped = newMax.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
        maxLimit.set(clamped)
        val snapshot = currentPeers()
        broadcastToGuests(CollabPacket.PeerListUpdate(snapshot, clamped), excludePeerId = null)
        onPeersChanged(snapshot, clamped)
    }

    fun broadcastFromHost(packet: CollabPacket) {
        if (!running) return
        broadcastToGuests(stampBlankPeerId(packet, hostPeerId), excludePeerId = null)
    }

    fun stop() {
        if (!running) return
        running = false
        val bye = CollabJson.encodeToString<CollabPacket>(CollabPacket.RoomClosingPacket("Host closed room"))
        for (guest in guests.values) {
            guest.outbound.trySend(bye)
            guest.outbound.close()
            runCatching { guest.socket.close() }
        }
        guests.clear()
        peersMap.clear()
        acceptJob?.cancel()
        beaconJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleIncomingSocket(socket: Socket) {
        var acceptedConn: GuestConnection? = null
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

            val firstLine = reader.readLine() ?: run {
                socket.close()
                return
            }
            val firstPacket = runCatching {
                CollabJson.decodeFromString<CollabPacket>(firstLine)
            }.getOrNull()

            if (firstPacket !is CollabPacket.JoinRequest) {
                sendSingleLineAndClose(writer, socket, CollabPacket.JoinRejected(CollabRejectReason.INVALID_REQUEST))
                return
            }

            if (pin.isNotBlank() && firstPacket.pin != pin) {
                sendSingleLineAndClose(writer, socket, CollabPacket.JoinRejected(CollabRejectReason.INVALID_PIN))
                return
            }

            val peerSnapshot: List<CollabPeer>
            val assignedPeer: CollabPeer
            val docSnapshot: ProjectDocument
            val cap: Int
            synchronized(joinLock) {
                cap = maxLimit.get()
                if (!running || peersMap.size >= cap) {
                    sendSingleLineAndClose(writer, socket, CollabPacket.JoinRejected(CollabRejectReason.ROOM_FULL))
                    return
                }
                val peerId = "p_${newStudioId()}"
                val colorIdx = colorSlotCounter.getAndIncrement() % COLLAB_PEER_COLORS.size
                val color = COLLAB_PEER_COLORS[colorIdx]
                val cleanName = firstPacket.displayName.trim().ifBlank { "Guest ${peersMap.size}" }.take(24)
                assignedPeer = CollabPeer(
                    peerId = peerId,
                    displayName = cleanName,
                    colorArgb = color,
                    isHost = false
                )
                peersMap[peerId] = assignedPeer
                val conn = GuestConnection(assignedPeer, socket)
                guests[peerId] = conn
                acceptedConn = conn
                peerSnapshot = currentPeers()
                docSnapshot = documentProvider()
            }

            socket.soTimeout = 0

            val acceptPacket = CollabPacket.JoinAccepted(
                assignedPeerId = assignedPeer.peerId,
                assignedColorArgb = assignedPeer.colorArgb,
                roomName = roomName,
                maxParticipants = cap,
                peers = peerSnapshot,
                document = docSnapshot
            )
            writer.write(CollabJson.encodeToString<CollabPacket>(acceptPacket))
            writer.write("\n")
            writer.flush()

            val conn = acceptedConn!!
            val writerJob = scope.launch(Dispatchers.IO) {
                try {
                    for (line in conn.outbound) {
                        writer.write(line)
                        writer.write("\n")
                        writer.flush()
                    }
                } catch (_: Throwable) {
                }
            }

            broadcastToGuests(
                CollabPacket.PeerListUpdate(peerSnapshot, maxLimit.get()),
                excludePeerId = assignedPeer.peerId
            )
            onPeersChanged(peerSnapshot, maxLimit.get())

            try {
                while (running) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val packet = runCatching {
                        CollabJson.decodeFromString<CollabPacket>(line)
                    }.getOrNull() ?: continue
                    handleGuestPacket(conn.peer, packet)
                }
            } finally {
                writerJob.cancel()
            }
        } catch (_: Throwable) {
        } finally {
            val conn = acceptedConn
            if (conn != null) {
                guests.remove(conn.peer.peerId)
                peersMap.remove(conn.peer.peerId)
                conn.outbound.close()
                if (running) {
                    val updatedPeers = currentPeers()
                    broadcastToGuests(
                        CollabPacket.PeerListUpdate(updatedPeers, maxLimit.get()),
                        excludePeerId = null
                    )
                    onPeersChanged(updatedPeers, maxLimit.get())
                }
            }
            runCatching { socket.close() }
        }
    }

    private fun handleGuestPacket(sender: CollabPeer, packet: CollabPacket) {
        when (packet) {
            is CollabPacket.CursorUpdate -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteCursor(
                    RemoteCursorState(
                        peerId = sender.peerId,
                        displayName = sender.displayName,
                        colorArgb = sender.colorArgb,
                        canvasX = safe.canvasX,
                        canvasY = safe.canvasY,
                        isDrawing = safe.isDrawing,
                        brushSize = safe.brushSize
                    )
                )
            }

            is CollabPacket.LiveStrokePacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteLiveStroke(sender.peerId, safe.layerId, safe.stroke, safe.isFinished)
            }

            is CollabPacket.LiveStrokeDeltaPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteLiveStrokeDelta(
                    sender.peerId,
                    safe.layerId,
                    safe.strokeId,
                    safe.points,
                    RemoteCursorState(
                        peerId = sender.peerId,
                        displayName = sender.displayName,
                        colorArgb = sender.colorArgb,
                        canvasX = safe.canvasX,
                        canvasY = safe.canvasY,
                        isDrawing = true,
                        brushSize = safe.brushSize
                    )
                )
            }

            is CollabPacket.ImageAssetPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteImageAsset(sender.peerId, safe.assetFileName, safe.dataBase64)
            }

            is CollabPacket.AssetRequestPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteAssetRequest(sender.peerId, safe.assetFileName)
            }

            is CollabPacket.StrokeCommittedPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteStrokeCommitted(sender.peerId, safe.frameIndex, safe.layerId, safe.stroke)
            }

            is CollabPacket.UndoStrokePacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteUndoStroke(sender.peerId, safe.frameIndex, safe.layerId, safe.strokeId)
            }

            is CollabPacket.DocumentSyncPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                broadcastToGuests(safe, excludePeerId = sender.peerId)
                onRemoteDocumentSync(sender.peerId, safe.document)
            }

            is CollabPacket.PingPacket -> {
                guests[sender.peerId]?.outbound?.trySend(
                    CollabJson.encodeToString<CollabPacket>(CollabPacket.PongPacket(packet.ts))
                )
            }

            else -> Unit
        }
    }

    private fun broadcastToGuests(packet: CollabPacket, excludePeerId: String?) {
        if (guests.isEmpty()) return
        val encoded = CollabJson.encodeToString<CollabPacket>(packet)
        for ((peerId, guest) in guests) {
            if (peerId != excludePeerId) {
                guest.outbound.trySend(encoded)
            }
        }
    }

    private fun sendSingleLineAndClose(writer: BufferedWriter, socket: Socket, packet: CollabPacket) {
        runCatching {
            writer.write(CollabJson.encodeToString<CollabPacket>(packet))
            writer.write("\n")
            writer.flush()
        }
        runCatching { socket.close() }
    }
}
