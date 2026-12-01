package com.swayink.studio.core.collab

import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.newStudioId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private class RelayTopics(val roomCode: String) {
    private val hash = CollabRelayCrypto.roomTopicHash(roomCode)
    val hostInbox = "swayink/v1/$hash/to_host"
    val roomBroadcast = "swayink/v1/$hash/room"
    fun joinReply(clientId: String) = "swayink/v1/$hash/join/$clientId"
}

private fun isReliablePacket(packet: CollabPacket): Boolean = when (packet) {
    is CollabPacket.CursorUpdate,
    is CollabPacket.LiveStrokePacket,
    is CollabPacket.PingPacket,
    is CollabPacket.PongPacket -> false
    else -> true
}

class CollabRelayHost(
    private val scope: CoroutineScope,
    val roomName: String,
    hostDisplayName: String,
    initialMaxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
    val pin: String = "",
    private val endpoints: List<RelayEndpoint> = RelayDirectory.defaults,
    private val documentProvider: () -> ProjectDocument,
    private val onPeersChanged: (List<CollabPeer>, Int) -> Unit,
    private val onRemoteCursor: (RemoteCursorState) -> Unit,
    private val onRemoteLiveStroke: (peerId: String, layerId: String, stroke: Stroke?, isFinished: Boolean) -> Unit,
    private val onRemoteStrokeCommitted: (peerId: String, frameIndex: Int, layerId: String, stroke: Stroke) -> Unit,
    private val onRemoteUndoStroke: (peerId: String, frameIndex: Int, layerId: String, strokeId: String) -> Unit,
    private val onRemoteDocumentSync: (peerId: String, document: ProjectDocument) -> Unit,
    private val onDisconnected: (String) -> Unit = {}
) {
    private class GuestRecord(
        val peer: CollabPeer,
        val clientId: String,
        @Volatile var lastSeenMs: Long = System.currentTimeMillis()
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
    private val guests = ConcurrentHashMap<String, GuestRecord>()
    private val clientIdToPeerId = ConcurrentHashMap<String, String>()
    private val assembler = CollabChunkAssembler()

    @Volatile
    private var mqtt: SimpleMqttClient? = null

    @Volatile
    private var topics: RelayTopics? = null

    @Volatile
    private var activeRoomCode: String = ""

    @Volatile
    private var running = false

    private var watchdogJob: Job? = null

    val roomCode: String
        get() = activeRoomCode

    val maxParticipants: Int
        get() = maxLimit.get()

    fun currentPeers(): List<CollabPeer> =
        peersMap.values.sortedWith(compareByDescending<CollabPeer> { it.isHost }.thenBy { it.peerId })

    suspend fun start(): String? {
        if (running) return activeRoomCode
        for (endpoint in endpoints) {
            val candidateCode = RelayDirectory.generateRoomCode(endpoint.codePrefix)
            val candidateTopics = RelayTopics(candidateCode)
            val lwtBytes = CollabPayloadFramer.frame(
                CollabRelayCrypto.encryptPacket(candidateCode, CollabPacket.RoomClosingPacket("Host disconnected"))
            ).first()

            val client = SimpleMqttClient(
                scope = scope,
                host = endpoint.host,
                port = endpoint.port,
                useTls = endpoint.useTls,
                onMessage = { _, raw -> handleIncomingFrame(candidateCode, candidateTopics, raw) },
                onDisconnected = { reason ->
                    if (running) {
                        stopInternal(notifyDisconnect = true, reason = reason)
                    }
                }
            )
            val ok = client.connectAndSubscribe(
                topics = listOf(candidateTopics.hostInbox),
                will = MqttWill(candidateTopics.roomBroadcast, lwtBytes)
            )
            if (ok) {
                mqtt = client
                topics = candidateTopics
                activeRoomCode = candidateCode
                running = true
                peersMap.clear()
                guests.clear()
                clientIdToPeerId.clear()
                peersMap[hostPeerId] = hostPeer
                onPeersChanged(currentPeers(), maxLimit.get())

                watchdogJob = scope.launch(Dispatchers.IO) {
                    while (isActive && running) {
                        delay(10_000L)
                        pruneSilentGuests()
                    }
                }
                return candidateCode
            } else {
                client.disconnect()
            }
        }
        return null
    }

    fun updateMaxParticipants(newMax: Int) {
        val clamped = newMax.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
        maxLimit.set(clamped)
        val snapshot = currentPeers()
        broadcastFromHost(CollabPacket.PeerListUpdate(snapshot, clamped))
        onPeersChanged(snapshot, clamped)
    }

    fun broadcastFromHost(packet: CollabPacket) {
        if (!running) return
        val t = topics ?: return
        publishPacket(t.roomBroadcast, stampBlankPeerId(packet, hostPeerId))
    }

    fun stop() {
        stopInternal(notifyDisconnect = false, reason = "")
    }

    private fun stopInternal(notifyDisconnect: Boolean, reason: String) {
        if (!running && mqtt == null) return
        running = false
        watchdogJob?.cancel()
        watchdogJob = null
        val t = topics
        val code = activeRoomCode
        val clientToClose = mqtt
        mqtt = null
        topics = null
        peersMap.clear()
        guests.clear()
        clientIdToPeerId.clear()

        if (clientToClose != null && t != null && code.isNotEmpty() && !notifyDisconnect) {
            runCatching {
                val encrypted = CollabRelayCrypto.encryptPacket(code, CollabPacket.RoomClosingPacket("Host closed room"))
                CollabPayloadFramer.frame(encrypted).forEach { clientToClose.publish(t.roomBroadcast, it) }
            }
            scope.launch(Dispatchers.IO) {
                delay(80L)
                clientToClose.disconnect()
            }
        } else {
            clientToClose?.disconnect()
        }

        if (notifyDisconnect) {
            onDisconnected(reason)
        }
    }

    private fun handleIncomingFrame(code: String, t: RelayTopics, rawFrame: ByteArray) {
        if (!running) return
        val encrypted = assembler.feed(rawFrame) ?: return
        val packet = CollabRelayCrypto.decryptPacket(code, encrypted) ?: return

        when (packet) {
            is CollabPacket.JoinRequest -> handleJoinRequest(t, packet)

            is CollabPacket.PeerLeavePacket -> {
                val peerId = clientIdToPeerId.remove(packet.peerId) ?: packet.peerId
                removeGuest(t, peerId)
            }

            is CollabPacket.PingPacket -> {
                if (packet.peerId.isNotBlank()) {
                    guests[packet.peerId]?.lastSeenMs = System.currentTimeMillis()
                }
            }

            else -> {
                val senderPeerId = extractPeerId(packet) ?: return
                val guest = guests[senderPeerId] ?: return
                guest.lastSeenMs = System.currentTimeMillis()
                handleGuestPacket(t, guest.peer, packet)
            }
        }
    }

    private fun extractPeerId(packet: CollabPacket): String? = when (packet) {
        is CollabPacket.CursorUpdate -> packet.peerId
        is CollabPacket.LiveStrokePacket -> packet.peerId
        is CollabPacket.StrokeCommittedPacket -> packet.peerId
        is CollabPacket.UndoStrokePacket -> packet.peerId
        is CollabPacket.DocumentSyncPacket -> packet.peerId
        else -> null
    }

    private fun handleJoinRequest(t: RelayTopics, req: CollabPacket.JoinRequest) {
        val replyTopic = t.joinReply(req.clientId)
        if (pin.isNotBlank() && req.pin != pin) {
            publishPacket(replyTopic, CollabPacket.JoinRejected(CollabRejectReason.INVALID_PIN))
            return
        }

        val assignedPeer: CollabPeer
        val peerSnapshot: List<CollabPeer>
        val cap: Int
        val docSnapshot: ProjectDocument
        synchronized(joinLock) {
            cap = maxLimit.get()
            if (!running) {
                publishPacket(replyTopic, CollabPacket.JoinRejected(CollabRejectReason.ROOM_FULL))
                return
            }
            val existingPeerId = if (req.clientId.isNotBlank()) clientIdToPeerId[req.clientId] else null
            val existingGuest = existingPeerId?.let { guests[it] }
            if (existingGuest != null) {
                existingGuest.lastSeenMs = System.currentTimeMillis()
                assignedPeer = existingGuest.peer
                peerSnapshot = currentPeers()
                docSnapshot = documentProvider()
            } else {
                if (peersMap.size >= cap) {
                    publishPacket(replyTopic, CollabPacket.JoinRejected(CollabRejectReason.ROOM_FULL))
                    return
                }
                val peerId = "p_${newStudioId()}"
                val colorIdx = colorSlotCounter.getAndIncrement() % COLLAB_PEER_COLORS.size
                val cleanName = req.displayName.trim().ifBlank { "Guest ${peersMap.size}" }.take(24)
                assignedPeer = CollabPeer(
                    peerId = peerId,
                    displayName = cleanName,
                    colorArgb = COLLAB_PEER_COLORS[colorIdx],
                    isHost = false
                )
                peersMap[peerId] = assignedPeer
                guests[peerId] = GuestRecord(assignedPeer, req.clientId)
                if (req.clientId.isNotBlank()) {
                    clientIdToPeerId[req.clientId] = peerId
                }
                peerSnapshot = currentPeers()
                docSnapshot = documentProvider()
            }
        }

        publishPacket(
            replyTopic,
            CollabPacket.JoinAccepted(
                assignedPeerId = assignedPeer.peerId,
                assignedColorArgb = assignedPeer.colorArgb,
                roomName = roomName,
                maxParticipants = cap,
                peers = peerSnapshot,
                document = docSnapshot
            )
        )
        publishPacket(t.roomBroadcast, CollabPacket.PeerListUpdate(peerSnapshot, cap))
        onPeersChanged(peerSnapshot, cap)
    }

    private fun handleGuestPacket(t: RelayTopics, sender: CollabPeer, packet: CollabPacket) {
        when (packet) {
            is CollabPacket.CursorUpdate -> {
                val safe = packet.copy(peerId = sender.peerId)
                publishPacket(t.roomBroadcast, safe)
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
                publishPacket(t.roomBroadcast, safe)
                onRemoteLiveStroke(sender.peerId, safe.layerId, safe.stroke, safe.isFinished)
            }

            is CollabPacket.StrokeCommittedPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                publishPacket(t.roomBroadcast, safe)
                onRemoteStrokeCommitted(sender.peerId, safe.frameIndex, safe.layerId, safe.stroke)
            }

            is CollabPacket.UndoStrokePacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                publishPacket(t.roomBroadcast, safe)
                onRemoteUndoStroke(sender.peerId, safe.frameIndex, safe.layerId, safe.strokeId)
            }

            is CollabPacket.DocumentSyncPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                publishPacket(t.roomBroadcast, safe)
                onRemoteDocumentSync(sender.peerId, safe.document)
            }

            else -> Unit
        }
    }

    private fun removeGuest(t: RelayTopics, peerId: String) {
        val removed = guests.remove(peerId)
        peersMap.remove(peerId)
        if (removed != null) {
            clientIdToPeerId.remove(removed.clientId)
            if (running) {
                val snapshot = currentPeers()
                publishPacket(t.roomBroadcast, CollabPacket.PeerListUpdate(snapshot, maxLimit.get()))
                onPeersChanged(snapshot, maxLimit.get())
            }
        }
    }

    private fun pruneSilentGuests() {
        val t = topics ?: return
        val cutoff = System.currentTimeMillis() - 55_000L
        var removedAny = false
        for ((peerId, guest) in guests) {
            if (guest.lastSeenMs < cutoff) {
                if (guests.remove(peerId) != null) {
                    peersMap.remove(peerId)
                    clientIdToPeerId.remove(guest.clientId)
                    removedAny = true
                }
            }
        }
        if (removedAny && running) {
            val snapshot = currentPeers()
            publishPacket(t.roomBroadcast, CollabPacket.PeerListUpdate(snapshot, maxLimit.get()))
            onPeersChanged(snapshot, maxLimit.get())
        }
    }

    private fun publishPacket(topic: String, packet: CollabPacket) {
        val client = mqtt ?: return
        val code = activeRoomCode.ifEmpty { return }
        val qos = if (isReliablePacket(packet)) 1 else 0
        val encrypted = CollabRelayCrypto.encryptPacket(code, packet)
        val frames = CollabPayloadFramer.frame(encrypted)
        for (frame in frames) {
            client.publish(topic, frame, qos = qos)
        }
    }
}

class CollabRelayClient(
    private val scope: CoroutineScope,
    private val rawRoomCode: String,
    private val displayName: String,
    private val pin: String = "",
    private val customEndpoint: RelayEndpoint? = null,
    private val onPeersChanged: (List<CollabPeer>, Int) -> Unit,
    private val onRemoteCursor: (RemoteCursorState) -> Unit,
    private val onRemoteLiveStroke: (peerId: String, layerId: String, stroke: Stroke?, isFinished: Boolean) -> Unit,
    private val onRemoteStrokeCommitted: (peerId: String, frameIndex: Int, layerId: String, stroke: Stroke) -> Unit,
    private val onRemoteUndoStroke: (peerId: String, frameIndex: Int, layerId: String, strokeId: String) -> Unit,
    private val onRemoteDocumentSync: (peerId: String, document: ProjectDocument) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    internal val clientId = newStudioId().replace("-", "").take(12)
    private val assembler = CollabChunkAssembler()

    @Volatile
    private var mqtt: SimpleMqttClient? = null

    @Volatile
    private var topics: RelayTopics? = null

    @Volatile
    private var normalizedCode: String = ""

    @Volatile
    private var connected = false

    @Volatile
    var localPeerId: String = ""
        private set

    private var knownPeers: List<CollabPeer> = emptyList()
    private var handshakeResult: CompletableDeferred<CollabConnectOutcome>? = null
    private var heartbeatJob: Job? = null

    suspend fun connect(): CollabConnectOutcome {
        val parsed = RelayDirectory.parseRoomCode(rawRoomCode, customEndpoint)
            ?: return CollabConnectOutcome.Rejected(CollabRejectReason.ROOM_NOT_FOUND)
        val (endpoint, code) = parsed
        normalizedCode = code
        val t = RelayTopics(code)
        topics = t
        val joinTopic = t.joinReply(clientId)
        val resultDeferred = CompletableDeferred<CollabConnectOutcome>()
        handshakeResult = resultDeferred

        val lwtBytes = CollabPayloadFramer.frame(
            CollabRelayCrypto.encryptPacket(code, CollabPacket.PeerLeavePacket(clientId))
        ).first()

        val client = SimpleMqttClient(
            scope = scope,
            host = endpoint.host,
            port = endpoint.port,
            useTls = endpoint.useTls,
            onMessage = { topic, raw -> handleIncomingFrame(code, joinTopic, topic, raw) },
            onDisconnected = { reason ->
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete(CollabConnectOutcome.Failed(IllegalStateException(reason.ifBlank { "Disconnected" })))
                }
                if (connected) {
                    connected = false
                    heartbeatJob?.cancel()
                    onDisconnected(reason)
                }
            }
        )
        mqtt = client

        val subOk = client.connectAndSubscribe(
            topics = listOf(joinTopic, t.roomBroadcast),
            will = MqttWill(t.hostInbox, lwtBytes)
        )
        if (!subOk) {
            client.disconnect()
            mqtt = null
            return CollabConnectOutcome.Failed(IllegalStateException("Unable to reach relay"))
        }

        val joinReq = CollabPacket.JoinRequest(
            displayName = displayName.trim().ifBlank { "Artist" }.take(24),
            pin = pin.trim(),
            clientId = clientId
        )
        publishPacket(t.hostInbox, joinReq)

        val retryJob = scope.launch(Dispatchers.IO) {
            delay(2500L)
            if (!resultDeferred.isCompleted) {
                publishPacket(t.hostInbox, joinReq)
            }
        }

        val outcome = withTimeoutOrNull(8000L) {
            resultDeferred.await()
        }
        retryJob.cancel()

        return when (outcome) {
            is CollabConnectOutcome.Accepted -> {
                connected = true
                localPeerId = outcome.payload.assignedPeerId
                knownPeers = outcome.payload.peers
                heartbeatJob = scope.launch(Dispatchers.IO) {
                    while (isActive && connected) {
                        delay(15_000L)
                        if (connected) {
                            send(CollabPacket.PingPacket(System.currentTimeMillis(), localPeerId))
                        }
                    }
                }
                outcome
            }

            is CollabConnectOutcome.Rejected -> {
                disconnect()
                outcome
            }

            is CollabConnectOutcome.Failed -> {
                disconnect()
                outcome
            }

            null -> {
                disconnect()
                CollabConnectOutcome.Rejected(CollabRejectReason.ROOM_NOT_FOUND)
            }
        }
    }

    fun send(packet: CollabPacket) {
        val t = topics ?: return
        if (!connected) return
        val stamped = if (packet is CollabPacket.PingPacket) packet else stampPeerId(packet)
        publishPacket(t.hostInbox, stamped)
    }

    fun disconnect() {
        val t = topics
        val code = normalizedCode
        val wasConnected = connected
        val leaveId = localPeerId.ifEmpty { clientId }
        connected = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        val clientToClose = mqtt
        mqtt = null
        if (clientToClose != null) {
            if (wasConnected && t != null && code.isNotEmpty()) {
                runCatching {
                    val encrypted = CollabRelayCrypto.encryptPacket(code, CollabPacket.PeerLeavePacket(leaveId))
                    CollabPayloadFramer.frame(encrypted).forEach { clientToClose.publish(t.hostInbox, it) }
                }
                scope.launch(Dispatchers.IO) {
                    delay(80L)
                    clientToClose.disconnect()
                }
            } else {
                clientToClose.disconnect()
            }
        }
    }

    private fun stampPeerId(packet: CollabPacket): CollabPacket {
        val id = localPeerId
        if (id.isEmpty()) return packet
        return when (packet) {
            is CollabPacket.CursorUpdate -> packet.copy(peerId = id)
            is CollabPacket.LiveStrokePacket -> packet.copy(peerId = id)
            is CollabPacket.StrokeCommittedPacket -> packet.copy(peerId = id)
            is CollabPacket.UndoStrokePacket -> packet.copy(peerId = id)
            is CollabPacket.DocumentSyncPacket -> packet.copy(peerId = id)
            else -> packet
        }
    }

    private fun handleIncomingFrame(code: String, joinTopic: String, topic: String, rawFrame: ByteArray) {
        val encrypted = assembler.feed(rawFrame) ?: return
        val packet = CollabRelayCrypto.decryptPacket(code, encrypted) ?: return

        if (topic == joinTopic) {
            val deferred = handshakeResult
            when (packet) {
                is CollabPacket.JoinAccepted -> {
                    deferred?.complete(CollabConnectOutcome.Accepted(packet))
                }
                is CollabPacket.JoinRejected -> {
                    deferred?.complete(CollabConnectOutcome.Rejected(packet.reason))
                }
                else -> Unit
            }
            return
        }

        when (packet) {
            is CollabPacket.RoomClosingPacket -> {
                val wasConnected = connected
                connected = false
                heartbeatJob?.cancel()
                mqtt?.disconnect()
                mqtt = null
                if (wasConnected) {
                    onDisconnected(packet.reason)
                }
            }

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

    private fun publishPacket(topic: String, packet: CollabPacket) {
        val client = mqtt ?: return
        val code = normalizedCode.ifEmpty { return }
        val qos = if (isReliablePacket(packet)) 1 else 0
        val encrypted = CollabRelayCrypto.encryptPacket(code, packet)
        val frames = CollabPayloadFramer.frame(encrypted)
        for (frame in frames) {
            client.publish(topic, frame, qos = qos)
        }
    }
}
