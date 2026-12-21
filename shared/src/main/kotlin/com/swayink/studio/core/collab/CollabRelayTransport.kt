package com.swayink.studio.core.collab

import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.newStudioId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private class RelayTopics(val roomCode: String) {
    private val hash = CollabRelayCrypto.roomTopicHash(roomCode)
    val hostInbox = "swayink/v1/$hash/to_host"
    val roomBroadcast = "swayink/v1/$hash/room"
    fun joinReply(clientId: String) = "swayink/v1/$hash/join/$clientId"
}

private fun isReliablePacket(packet: CollabPacket): Boolean = when (packet) {
    is CollabPacket.CursorUpdate,
    is CollabPacket.LiveStrokePacket,
    is CollabPacket.LiveStrokeDeltaPacket,
    is CollabPacket.PingPacket,
    is CollabPacket.PongPacket,
    is CollabPacket.RoomSeqPulse -> false
    else -> true
}

private fun isDurableRoomOp(packet: CollabPacket): Boolean = when (packet) {
    is CollabPacket.StrokeCommittedPacket,
    is CollabPacket.UndoStrokePacket,
    is CollabPacket.DocumentSyncPacket -> true
    else -> false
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
    private val onDisconnected: (String) -> Unit = {},
    private val onRemoteLiveStrokeDelta: (peerId: String, layerId: String, strokeId: String, points: List<StrokePoint>, cursor: RemoteCursorState) -> Unit = { _, _, _, _, _ -> },
    private val onRemoteImageAsset: (peerId: String, assetFileName: String, dataBase64: String) -> Unit = { _, _, _ -> },
    private val onRemoteAssetRequest: (peerId: String, assetFileName: String) -> Unit = { _, _ -> }
) {
    private class GuestRecord(
        val peer: CollabPeer,
        val clientId: String,
        @Volatile var lastSeenMs: Long = System.currentTimeMillis(),
        var nextExpectedOpSeq: Long = 1L,
        val bufferedOps: TreeMap<Long, CollabPacket> = TreeMap()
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
    private val logLock = Any()
    private val maxLogEntries = 512
    private var currentRoomSeq: Long = 0L
    private val roomOpLog = LinkedHashMap<Long, CollabPacket>()

    @Volatile
    private var lastRoomOpMs: Long = 0L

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
    private var seqPulseJob: Job? = null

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
                synchronized(logLock) {
                    currentRoomSeq = 0L
                    roomOpLog.clear()
                }
                lastRoomOpMs = 0L
                peersMap[hostPeerId] = hostPeer
                onPeersChanged(currentPeers(), maxLimit.get())

                watchdogJob = scope.launch(Dispatchers.IO) {
                    while (isActive && running) {
                        delay(10_000L)
                        pruneSilentGuests()
                    }
                }
                seqPulseJob = scope.launch(Dispatchers.IO) {
                    var ticks = 0
                    while (isActive && running) {
                        delay(1000L)
                        if (!running) break
                        ticks++
                        if (guests.isEmpty()) continue
                        val t = topics ?: continue
                        val latest = synchronized(logLock) { currentRoomSeq }
                        if (latest <= 0L) continue
                        val recentActivity = (System.currentTimeMillis() - lastRoomOpMs) <= 15_000L
                        if (recentActivity || ticks % 5 == 0) {
                            publishPacket(t.roomBroadcast, CollabPacket.RoomSeqPulse(latest))
                        }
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
        val stamped = stampBlankPeerId(packet, hostPeerId)
        if (isDurableRoomOp(stamped)) {
            recordAndBroadcastRoomOp(t, stamped)
        } else {
            publishPacket(t.roomBroadcast, stamped)
        }
    }

    private fun recordAndBroadcastRoomOp(t: RelayTopics, stampedOp: CollabPacket) {
        val seq = synchronized(logLock) {
            val nextSeq = ++currentRoomSeq
            roomOpLog[nextSeq] = stampedOp
            if (roomOpLog.size > maxLogEntries) {
                val oldestKey = roomOpLog.keys.firstOrNull()
                if (oldestKey != null) roomOpLog.remove(oldestKey)
            }
            lastRoomOpMs = System.currentTimeMillis()
            nextSeq
        }
        publishPacket(t.roomBroadcast, CollabPacket.RoomEventPacket(seq, stampedOp))
    }

    fun stop() {
        stopInternal(notifyDisconnect = false, reason = "")
    }

    private fun stopInternal(notifyDisconnect: Boolean, reason: String) {
        if (!running && mqtt == null) return
        running = false
        watchdogJob?.cancel()
        watchdogJob = null
        seqPulseJob?.cancel()
        seqPulseJob = null
        val t = topics
        val code = activeRoomCode
        val clientToClose = mqtt
        mqtt = null
        topics = null
        peersMap.clear()
        guests.clear()
        clientIdToPeerId.clear()
        synchronized(logLock) {
            currentRoomSeq = 0L
            roomOpLog.clear()
        }
        lastRoomOpMs = 0L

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

            is CollabPacket.ClientOpPacket -> handleClientOp(t, packet)

            is CollabPacket.SyncRangeRequest -> handleSyncRangeRequest(t, packet)

            else -> {
                val senderPeerId = extractPacketPeerId(packet) ?: return
                val guest = guests[senderPeerId] ?: return
                guest.lastSeenMs = System.currentTimeMillis()
                handleGuestPacket(t, guest.peer, packet)
            }
        }
    }

    private fun handleClientOp(t: RelayTopics, packet: CollabPacket.ClientOpPacket) {
        val guest = guests[packet.peerId] ?: return
        guest.lastSeenMs = System.currentTimeMillis()
        publishPacket(t.joinReply(guest.clientId), CollabPacket.ClientOpAckPacket(guest.peer.peerId, packet.opSeq))

        val readyOps = ArrayList<CollabPacket>()
        synchronized(logLock) {
            if (packet.opSeq >= guest.nextExpectedOpSeq) {
                if (!guest.bufferedOps.containsKey(packet.opSeq) && guest.bufferedOps.size < maxLogEntries) {
                    guest.bufferedOps[packet.opSeq] = packet.inner
                }
                while (true) {
                    val nextOp = guest.bufferedOps.remove(guest.nextExpectedOpSeq) ?: break
                    guest.nextExpectedOpSeq += 1L
                    readyOps.add(nextOp)
                }
            }
        }
        if (readyOps.isEmpty()) return

        for (rawInner in readyOps) {
            val safeInner = stampBlankPeerId(rawInner, guest.peer.peerId, overwrite = true)
            dispatchGuestDurableOpLocally(guest.peer, safeInner)
            if (isDurableRoomOp(safeInner)) {
                recordAndBroadcastRoomOp(t, safeInner)
            } else {
                publishPacket(t.roomBroadcast, safeInner)
            }
        }
    }

    private fun handleSyncRangeRequest(t: RelayTopics, req: CollabPacket.SyncRangeRequest) {
        val guest = guests[req.peerId] ?: return
        guest.lastSeenMs = System.currentTimeMillis()
        val replyTopic = t.joinReply(req.clientId.ifBlank { guest.clientId })

        val batch: List<CollabPacket.RoomEventPacket>?
        val latestSeq: Long
        synchronized(logLock) {
            latestSeq = currentRoomSeq
            if (req.fromRoomSeq <= 0L || req.fromRoomSeq > latestSeq) return
            val oldest = roomOpLog.keys.firstOrNull()
            if (oldest != null && req.fromRoomSeq >= oldest) {
                val collected = ArrayList<CollabPacket.RoomEventPacket>(24)
                var seq = req.fromRoomSeq
                while (seq <= latestSeq && collected.size < 24) {
                    val op = roomOpLog[seq]
                    if (op != null) {
                        collected.add(CollabPacket.RoomEventPacket(seq, op))
                    }
                    seq++
                }
                batch = collected
            } else {
                batch = null
            }
        }

        if (batch != null) {
            if (batch.isNotEmpty()) {
                publishPacket(replyTopic, CollabPacket.RoomEventBatchPacket(batch, latestSeq))
            }
        } else {
            publishPacket(
                replyTopic,
                CollabPacket.DocumentSyncPacket(hostPeerId, documentProvider(), latestRoomSeq = latestSeq)
            )
        }
    }

    private fun dispatchGuestDurableOpLocally(sender: CollabPeer, safePacket: CollabPacket) {
        when (safePacket) {
            is CollabPacket.StrokeCommittedPacket ->
                onRemoteStrokeCommitted(sender.peerId, safePacket.frameIndex, safePacket.layerId, safePacket.stroke)
            is CollabPacket.UndoStrokePacket ->
                onRemoteUndoStroke(sender.peerId, safePacket.frameIndex, safePacket.layerId, safePacket.strokeId)
            is CollabPacket.DocumentSyncPacket ->
                onRemoteDocumentSync(sender.peerId, safePacket.document)
            else -> Unit
        }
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
        val seqSnapshot: Long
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
                seqSnapshot = synchronized(logLock) { currentRoomSeq }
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
                seqSnapshot = synchronized(logLock) { currentRoomSeq }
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
                document = docSnapshot,
                initialRoomSeq = seqSnapshot
            )
        )
        publishPacket(t.roomBroadcast, CollabPacket.PeerListUpdate(peerSnapshot, cap))
        onPeersChanged(peerSnapshot, cap)
    }

    private fun handleGuestPacket(t: RelayTopics, sender: CollabPeer, packet: CollabPacket) {
        when (packet) {
            is CollabPacket.CursorUpdate -> {
                val safe = packet.copy(peerId = sender.peerId)
                if (guests.size > 1) {
                    publishPacket(t.roomBroadcast, safe)
                }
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
                if (guests.size > 1) {
                    publishPacket(t.roomBroadcast, safe)
                }
                onRemoteLiveStroke(sender.peerId, safe.layerId, safe.stroke, safe.isFinished)
            }

            is CollabPacket.LiveStrokeDeltaPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                if (guests.size > 1) {
                    publishPacket(t.roomBroadcast, safe)
                }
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
                if (guests.size > 1) {
                    publishPacket(t.roomBroadcast, safe)
                }
                onRemoteImageAsset(sender.peerId, safe.assetFileName, safe.dataBase64)
            }

            is CollabPacket.AssetRequestPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                if (guests.size > 1) {
                    publishPacket(t.roomBroadcast, safe)
                }
                onRemoteAssetRequest(sender.peerId, safe.assetFileName)
            }

            is CollabPacket.StrokeCommittedPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                dispatchGuestDurableOpLocally(sender, safe)
                recordAndBroadcastRoomOp(t, safe)
            }

            is CollabPacket.UndoStrokePacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                dispatchGuestDurableOpLocally(sender, safe)
                recordAndBroadcastRoomOp(t, safe)
            }

            is CollabPacket.DocumentSyncPacket -> {
                val safe = packet.copy(peerId = sender.peerId)
                dispatchGuestDurableOpLocally(sender, safe)
                recordAndBroadcastRoomOp(t, safe)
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
    private val onDisconnected: (String) -> Unit,
    private val onRemoteLiveStrokeDelta: (peerId: String, layerId: String, strokeId: String, points: List<StrokePoint>, cursor: RemoteCursorState) -> Unit = { _, _, _, _, _ -> },
    private val onRemoteImageAsset: (peerId: String, assetFileName: String, dataBase64: String) -> Unit = { _, _, _ -> },
    private val onRemoteAssetRequest: (peerId: String, assetFileName: String) -> Unit = { _, _ -> }
) {
    private class PendingClientOp(
        val opSeq: Long,
        val packet: CollabPacket.ClientOpPacket,
        @Volatile var lastSentMs: Long,
        @Volatile var attempts: Int = 1
    )

    internal val clientId = newStudioId().replace("-", "").take(12)
    private val assembler = CollabChunkAssembler()
    private val syncLock = Any()
    private val clientOpSeqGen = AtomicLong(0L)
    private val pendingClientOps = ConcurrentHashMap<Long, PendingClientOp>()
    private var lastAppliedRoomSeq: Long = 0L
    private var highestSeenRoomSeq: Long = 0L
    private val bufferedRoomEvents = TreeMap<Long, CollabPacket>()
    private var lastGapReqMs: Long = 0L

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
    private var reliabilityJob: Job? = null

    private fun clearReliabilityState() {
        reliabilityJob?.cancel()
        reliabilityJob = null
        pendingClientOps.clear()
        synchronized(syncLock) {
            lastAppliedRoomSeq = 0L
            highestSeenRoomSeq = 0L
            bufferedRoomEvents.clear()
            lastGapReqMs = 0L
        }
    }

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
        clearReliabilityState()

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
                    clearReliabilityState()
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
                synchronized(syncLock) {
                    lastAppliedRoomSeq = outcome.payload.initialRoomSeq
                    if (highestSeenRoomSeq < lastAppliedRoomSeq) {
                        highestSeenRoomSeq = lastAppliedRoomSeq
                    }
                    bufferedRoomEvents.keys.removeIf { it <= lastAppliedRoomSeq }
                }
                localPeerId = outcome.payload.assignedPeerId
                knownPeers = outcome.payload.peers
                connected = true
                heartbeatJob = scope.launch(Dispatchers.IO) {
                    while (isActive && connected) {
                        delay(15_000L)
                        if (connected) {
                            send(CollabPacket.PingPacket(System.currentTimeMillis(), localPeerId))
                        }
                    }
                }
                reliabilityJob = scope.launch(Dispatchers.IO) {
                    delay(60L)
                    while (isActive && connected) {
                        drainBufferedAndRequestGaps()
                        retryPendingClientOps()
                        delay(450L)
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
        val stamped = if (packet is CollabPacket.PingPacket) {
            packet
        } else {
            stampBlankPeerId(packet, localPeerId, overwrite = true)
        }
        if (isDurableRoomOp(stamped)) {
            val opSeq = clientOpSeqGen.incrementAndGet()
            val wrapped = CollabPacket.ClientOpPacket(localPeerId, opSeq, stamped)
            pendingClientOps[opSeq] = PendingClientOp(opSeq, wrapped, System.currentTimeMillis())
            publishPacket(t.hostInbox, wrapped)
        } else {
            publishPacket(t.hostInbox, stamped)
        }
    }

    fun disconnect() {
        val t = topics
        val code = normalizedCode
        val wasConnected = connected
        val leaveId = localPeerId.ifEmpty { clientId }
        connected = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        clearReliabilityState()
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
                is CollabPacket.ClientOpAckPacket -> {
                    pendingClientOps.remove(packet.opSeq)
                }
                is CollabPacket.RoomEventBatchPacket -> {
                    ingestRoomEvents(packet.events, packet.latestRoomSeq)
                }
                is CollabPacket.DocumentSyncPacket -> {
                    handleSnapshotResync(packet)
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
                clearReliabilityState()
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

            is CollabPacket.RoomEventPacket -> {
                ingestRoomEvents(listOf(packet), packet.roomSeq)
            }

            is CollabPacket.RoomSeqPulse -> {
                handleSeqPulse(packet.latestRoomSeq)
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

    private fun ingestRoomEvents(events: List<CollabPacket.RoomEventPacket>, reportedLatestSeq: Long) {
        val readyToDispatch = ArrayList<CollabPacket>()
        var missingFrom: Long? = null
        val now = System.currentTimeMillis()
        synchronized(syncLock) {
            if (reportedLatestSeq > highestSeenRoomSeq) {
                highestSeenRoomSeq = reportedLatestSeq
            }
            for (ev in events) {
                if (ev.roomSeq > highestSeenRoomSeq) {
                    highestSeenRoomSeq = ev.roomSeq
                }
                if (ev.roomSeq > lastAppliedRoomSeq) {
                    bufferedRoomEvents[ev.roomSeq] = ev.inner
                }
            }
            if (connected) {
                while (true) {
                    val nextSeq = lastAppliedRoomSeq + 1L
                    val nextOp = bufferedRoomEvents.remove(nextSeq) ?: break
                    lastAppliedRoomSeq = nextSeq
                    readyToDispatch.add(nextOp)
                }
                val hasGap = highestSeenRoomSeq > lastAppliedRoomSeq || bufferedRoomEvents.isNotEmpty()
                if (hasGap && now - lastGapReqMs >= 450L) {
                    lastGapReqMs = now
                    missingFrom = lastAppliedRoomSeq + 1L
                }
            }
        }

        for (op in readyToDispatch) {
            dispatchDurableOp(op)
        }
        if (missingFrom != null && connected) {
            val t = topics ?: return
            publishPacket(t.hostInbox, CollabPacket.SyncRangeRequest(localPeerId, clientId, missingFrom!!))
        }
    }

    private fun drainBufferedAndRequestGaps() {
        if (!connected) return
        val readyToDispatch = ArrayList<CollabPacket>()
        var missingFrom: Long? = null
        val now = System.currentTimeMillis()
        synchronized(syncLock) {
            while (true) {
                val nextSeq = lastAppliedRoomSeq + 1L
                val nextOp = bufferedRoomEvents.remove(nextSeq) ?: break
                lastAppliedRoomSeq = nextSeq
                readyToDispatch.add(nextOp)
            }
            val hasGap = highestSeenRoomSeq > lastAppliedRoomSeq || bufferedRoomEvents.isNotEmpty()
            if (hasGap && now - lastGapReqMs >= 500L) {
                lastGapReqMs = now
                missingFrom = lastAppliedRoomSeq + 1L
            }
        }
        for (op in readyToDispatch) {
            dispatchDurableOp(op)
        }
        if (missingFrom != null && connected) {
            val t = topics ?: return
            publishPacket(t.hostInbox, CollabPacket.SyncRangeRequest(localPeerId, clientId, missingFrom!!))
        }
    }

    private fun handleSeqPulse(latestRoomSeq: Long) {
        var missingFrom: Long? = null
        val now = System.currentTimeMillis()
        synchronized(syncLock) {
            if (!connected) return
            if (latestRoomSeq > highestSeenRoomSeq) {
                highestSeenRoomSeq = latestRoomSeq
            }
            if (highestSeenRoomSeq > lastAppliedRoomSeq && now - lastGapReqMs >= 450L) {
                lastGapReqMs = now
                missingFrom = lastAppliedRoomSeq + 1L
            }
        }
        if (missingFrom != null && connected) {
            val t = topics ?: return
            publishPacket(t.hostInbox, CollabPacket.SyncRangeRequest(localPeerId, clientId, missingFrom!!))
        }
    }

    private fun handleSnapshotResync(packet: CollabPacket.DocumentSyncPacket) {
        if (!connected) return
        synchronized(syncLock) {
            if (packet.latestRoomSeq > lastAppliedRoomSeq) {
                lastAppliedRoomSeq = packet.latestRoomSeq
                if (highestSeenRoomSeq < lastAppliedRoomSeq) {
                    highestSeenRoomSeq = lastAppliedRoomSeq
                }
                bufferedRoomEvents.keys.removeIf { it <= lastAppliedRoomSeq }
            }
        }
        onRemoteDocumentSync(packet.peerId, packet.document)
    }

    private fun retryPendingClientOps() {
        val t = topics ?: return
        if (!connected || pendingClientOps.isEmpty()) return
        val now = System.currentTimeMillis()
        val pendingSorted = pendingClientOps.values.sortedBy { it.opSeq }
        for (pending in pendingSorted) {
            if (!connected) break
            if (now - pending.lastSentMs >= 650L) {
                if (pending.attempts >= 30) {
                    pendingClientOps.remove(pending.opSeq)
                } else {
                    pending.attempts += 1
                    pending.lastSentMs = now
                    publishPacket(t.hostInbox, pending.packet)
                }
            }
        }
    }

    private fun dispatchDurableOp(op: CollabPacket) {
        val peerId = extractPacketPeerId(op)
        if (peerId == localPeerId) return
        when (op) {
            is CollabPacket.StrokeCommittedPacket ->
                onRemoteStrokeCommitted(op.peerId, op.frameIndex, op.layerId, op.stroke)
            is CollabPacket.UndoStrokePacket ->
                onRemoteUndoStroke(op.peerId, op.frameIndex, op.layerId, op.strokeId)
            is CollabPacket.DocumentSyncPacket ->
                onRemoteDocumentSync(op.peerId, op.document)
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
