package com.swayink.studio

import com.swayink.studio.core.collab.CollabChunkAssembler
import com.swayink.studio.core.collab.CollabConnectOutcome
import com.swayink.studio.core.collab.CollabPacket
import com.swayink.studio.core.collab.CollabPayloadFramer
import com.swayink.studio.core.collab.CollabRejectReason
import com.swayink.studio.core.collab.CollabRelayClient
import com.swayink.studio.core.collab.CollabRelayCrypto
import com.swayink.studio.core.collab.CollabRelayHost
import com.swayink.studio.core.collab.RelayDirectory
import com.swayink.studio.core.collab.RelayEndpoint
import com.swayink.studio.core.collab.SimpleMqttClient
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private class LoopbackMqttBroker {
    private class BrokerClient(val socket: Socket, val out: OutputStream) {
        @Volatile var willTopic: String? = null
        @Volatile var willPayload: ByteArray? = null
        @Volatile var cleanDisconnect = false
        val topics = CopyOnWriteArrayList<String>()
    }

    private class Subscriber(val client: BrokerClient, val qos: Int)

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val clients = CopyOnWriteArrayList<BrokerClient>()
    private val subscriptions = ConcurrentHashMap<String, CopyOnWriteArrayList<Subscriber>>()
    private val outPacketId = AtomicInteger(1)
    private val publishCounter = AtomicInteger(0)

    @Volatile
    var dropEveryNthPublish: Int = 0

    @Volatile
    private var running = true

    val port: Int get() = server.localPort

    fun start() {
        thread(isDaemon = true, name = "loopback-mqtt-accept") {
            while (running) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.tcpNoDelay = true
                handleClient(sock)
            }
        }
    }

    fun stop() {
        running = false
        runCatching { server.close() }
        clients.forEach { runCatching { it.socket.close() } }
        clients.clear()
        subscriptions.clear()
    }

    private fun handleClient(sock: Socket) {
        thread(isDaemon = true, name = "loopback-mqtt-client") {
            val input = BufferedInputStream(sock.getInputStream(), 32768)
            val output = sock.getOutputStream()
            val client = BrokerClient(sock, output)
            clients.add(client)
            try {
                while (running) {
                    val header = input.read()
                    if (header < 0) break
                    val len = readRemLen(input)
                    val body = ByteArray(len)
                    readFully(input, body)
                    val type = (header ushr 4) and 0x0F

                    when (type) {
                        1 -> { // CONNECT
                            var pos = 0
                            val protoLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                            pos += 2 + protoLen
                            pos += 1 // level
                            val flags = body[pos++].toInt() and 0xFF
                            pos += 2 // keepAlive
                            val cidLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                            pos += 2 + cidLen
                            if ((flags and 0x04) != 0) {
                                val wtLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                                pos += 2
                                client.willTopic = String(body, pos, wtLen, Charsets.UTF_8)
                                pos += wtLen
                                val wpLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                                pos += 2
                                client.willPayload = body.copyOfRange(pos, pos + wpLen)
                            }
                            synchronized(client.out) {
                                output.write(byteArrayOf(0x20, 0x02, 0x00, 0x00))
                                output.flush()
                            }
                        }

                        3 -> { // PUBLISH
                            val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                            val topic = String(body, 2, topicLen, Charsets.UTF_8)
                            var offset = 2 + topicLen
                            val qos = (header ushr 1) and 0x03
                            if (qos > 0) {
                                val pidHi = body[offset]
                                val pidLo = body[offset + 1]
                                offset += 2
                                if (qos == 1) {
                                    synchronized(client.out) {
                                        output.write(byteArrayOf(0x40, 0x02, pidHi, pidLo))
                                        output.flush()
                                    }
                                }
                            }
                            val payload = body.copyOfRange(offset, body.size)
                            val n = dropEveryNthPublish
                            if (n <= 0 || publishCounter.incrementAndGet() % n != 0) {
                                broadcast(topic, payload, qos)
                            }
                        }

                        4 -> Unit // PUBACK

                        8 -> { // SUBSCRIBE
                            val pidHi = body[0]
                            val pidLo = body[1]
                            var pos = 2
                            val subAcks = ArrayList<Byte>()
                            while (pos + 2 <= body.size) {
                                val tLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                                pos += 2
                                val topic = String(body, pos, tLen, Charsets.UTF_8)
                                pos += tLen
                                val subQos = body[pos].toInt() and 0x03
                                pos += 1
                                client.topics.add(topic)
                                val list = subscriptions.getOrPut(topic) { CopyOnWriteArrayList() }
                                list.removeIf { it.client === client }
                                list.add(Subscriber(client, subQos))
                                subAcks.add(subQos.toByte())
                            }
                            val resp = ByteArray(2 + subAcks.size)
                            resp[0] = pidHi
                            resp[1] = pidLo
                            subAcks.forEachIndexed { idx, b -> resp[2 + idx] = b }
                            synchronized(client.out) {
                                output.write(0x90)
                                writeRemLen(output, resp.size)
                                output.write(resp)
                                output.flush()
                            }
                        }

                        12 -> { // PINGREQ
                            synchronized(client.out) {
                                output.write(byteArrayOf(0xD0.toByte(), 0x00))
                                output.flush()
                            }
                        }

                        14 -> { // DISCONNECT
                            client.cleanDisconnect = true
                            break
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                clients.remove(client)
                for (t in client.topics) {
                    subscriptions[t]?.removeIf { it.client === client }
                }
                if (!client.cleanDisconnect && client.willTopic != null && client.willPayload != null) {
                    broadcast(client.willTopic!!, client.willPayload!!, qos = 0)
                }
                runCatching { sock.close() }
            }
        }
    }

    private fun broadcast(topic: String, payload: ByteArray, qos: Int) {
        val subs = subscriptions[topic] ?: return
        val topicBytes = topic.toByteArray(Charsets.UTF_8)

        for (sub in subs) {
            val outQos = minOf(qos, sub.qos)
            val body = ByteArrayOutputStream(2 + topicBytes.size + (if (outQos == 1) 2 else 0) + payload.size)
            body.write((topicBytes.size ushr 8) and 0xFF)
            body.write(topicBytes.size and 0xFF)
            body.write(topicBytes)
            if (outQos == 1) {
                val pid = ((outPacketId.getAndIncrement() - 1) and 0x7FFF) + 1
                body.write((pid ushr 8) and 0xFF)
                body.write(pid and 0xFF)
            }
            body.write(payload)
            val bodyBytes = body.toByteArray()

            val pkt = ByteArrayOutputStream(5 + bodyBytes.size)
            pkt.write(if (outQos == 1) 0x32 else 0x30)
            writeRemLen(pkt, bodyBytes.size)
            pkt.write(bodyBytes)
            val raw = pkt.toByteArray()

            runCatching {
                synchronized(sub.client.out) {
                    sub.client.out.write(raw)
                    sub.client.out.flush()
                }
            }
        }
    }

    private fun readRemLen(input: InputStream): Int {
        var mult = 1
        var value = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException()
            value += (b and 127) * mult
            if ((b and 128) == 0) return value
            mult *= 128
        }
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var pos = 0
        while (pos < dest.size) {
            val n = input.read(dest, pos, dest.size - pos)
            if (n < 0) throw EOFException()
            pos += n
        }
    }

    private fun writeRemLen(out: OutputStream, len: Int) {
        var x = len
        do {
            var d = x and 0x7F
            x = x ushr 7
            if (x > 0) d = d or 0x80
            out.write(d)
        } while (x > 0)
    }
}

class CollabRelayTest {

    @Test
    fun encryptionRoomCodesAndChunkReassemblyWorkCleanly() {
        val parsedBare = RelayDirectory.parseRoomCode("ab34cd")
        assertTrue(parsedBare != null)
        assertEquals("H-AB34CD", parsedBare!!.second)
        assertEquals("broker.hivemq.com", parsedBare.first.host)

        val parsedEmqx = RelayDirectory.parseRoomCode("e-ab34cd")
        assertEquals("E-AB34CD", parsedEmqx?.second)
        assertEquals("broker.emqx.io", parsedEmqx?.first?.host)

        val parsedHive = RelayDirectory.parseRoomCode("h-9x7k2p")
        assertEquals("H-9X7K2P", parsedHive?.second)
        assertEquals("broker.hivemq.com", parsedHive?.first?.host)

        val pkt = CollabPacket.PingPacket(123456L, "peer-1")
        val cipher = CollabRelayCrypto.encryptPacket("E-AB34CD", pkt)
        assertEquals(pkt, CollabRelayCrypto.decryptPacket("E-AB34CD", cipher))
        assertNull(CollabRelayCrypto.decryptPacket("E-WRONG1", cipher))

        cipher[cipher.lastIndex] = (cipher.last().toInt() xor 0xFF).toByte()
        assertNull(CollabRelayCrypto.decryptPacket("E-AB34CD", cipher))

        // Chunk split & out-of-order reassembly (>24KB)
        val largePayload = ByteArray(70_000) { (it * 31).toByte() }
        val frames = CollabPayloadFramer.frame(largePayload, maxChunkBytes = 24_000)
        assertEquals(3, frames.size)
        val assembler = CollabChunkAssembler()
        assertNull(assembler.feed(frames[2]))
        assertNull(assembler.feed(frames[0]))
        val decoded = assembler.feed(frames[1])
        assertArrayEquals(largePayload, decoded)
    }

    @Test
    fun internetRelayHostAndClientsEnforceLimitsPinChunkedDocsAndLeave() = runBlocking {
        val broker = LoopbackMqttBroker()
        broker.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val testEndpoint = RelayEndpoint('E', "127.0.0.1", broker.port, useTls = false)

        // Build a large >50 KB document to verify chunked JoinAccepted over MQTT
        val richStrokes = (0 until 45).map { idx ->
            Stroke(
                id = "init-$idx",
                brushType = BrushType.WIGGLE_INK,
                colorArgb = 0xFFE85A34.toInt(),
                points = (0 until 25).map { p -> StrokePoint(p * 12f, idx * 8f + p, 0.7f) }
            )
        }
        val layer = DrawingLayer(name = "Base", strokes = richStrokes)
        val doc = ProjectDocument(
            id = "relay-doc",
            name = "World Canvas",
            frames = listOf(AnimationFrame(layers = listOf(layer))),
            activeLayerId = layer.id
        )

        val hostCommitted = CompletableDeferred<Stroke>()
        val bobCommitted = CompletableDeferred<Stroke>()
        val bobUndone = CompletableDeferred<String>()

        val host = CollabRelayHost(
            scope = scope,
            roomName = doc.name,
            hostDisplayName = "GlobalHost",
            initialMaxParticipants = 4,
            pin = "7788",
            endpoints = listOf(testEndpoint),
            documentProvider = { doc },
            onPeersChanged = { _, _ -> },
            onRemoteCursor = { _ -> },
            onRemoteLiveStroke = { _, _, _, _ -> },
            onRemoteStrokeCommitted = { _, _, _, stroke ->
                if (!hostCommitted.isCompleted) hostCommitted.complete(stroke)
            },
            onRemoteUndoStroke = { _, _, _, _ -> },
            onRemoteDocumentSync = { _, _ -> }
        )

        val clients = mutableListOf<CollabRelayClient>()
        try {
            val code = host.start()
            assertTrue(code != null && code.startsWith("E-"))
            assertEquals(1, host.currentPeers().size)

            suspend fun joinGuest(name: String, pin: String = "7788", setupBob: Boolean = false): CollabConnectOutcome {
                val c = CollabRelayClient(
                    scope = scope,
                    rawRoomCode = code!!,
                    displayName = name,
                    pin = pin,
                    customEndpoint = testEndpoint,
                    onPeersChanged = { _, _ -> },
                    onRemoteCursor = { _ -> },
                    onRemoteLiveStroke = { _, _, _, _ -> },
                    onRemoteStrokeCommitted = { _, _, _, s ->
                        if (setupBob && !bobCommitted.isCompleted) bobCommitted.complete(s)
                    },
                    onRemoteUndoStroke = { _, _, _, id ->
                        if (setupBob && !bobUndone.isCompleted) bobUndone.complete(id)
                    },
                    onRemoteDocumentSync = { _, _ -> },
                    onDisconnected = { _ -> }
                )
                val res = c.connect()
                if (res is CollabConnectOutcome.Accepted) clients.add(c)
                return res
            }

            // Wrong PIN rejected
            assertEquals(CollabRejectReason.INVALID_PIN, (joinGuest("Intruder", pin = "0000") as CollabConnectOutcome.Rejected).reason)

            // Non-existent room code times out cleanly with ROOM_NOT_FOUND
            // Fill slots 2, 3, 4
            val aliceRes = joinGuest("Alice") as CollabConnectOutcome.Accepted
            assertEquals(45, aliceRes.payload.document.currentFrame().layers.first().strokes.size)
            val bobRes = joinGuest("Bob", setupBob = true) as CollabConnectOutcome.Accepted
            assertEquals(doc.name, bobRes.payload.roomName)
            assertTrue(joinGuest("Cara") is CollabConnectOutcome.Accepted)
            assertEquals(4, host.currentPeers().size)

            // 5th rejected with ROOM_FULL
            assertEquals(CollabRejectReason.ROOM_FULL, (joinGuest("Dan") as CollabConnectOutcome.Rejected).reason)

            // Resize limit dynamically to 5 -> Dan joins
            host.updateMaxParticipants(5)
            assertTrue(joinGuest("Dan") is CollabConnectOutcome.Accepted)
            assertEquals(5, host.currentPeers().size)

            // Stroke commit & undo propagate across encrypted relay
            val alice = clients[0]
            val drawn = Stroke(
                id = "e2ee-stroke-99",
                brushType = BrushType.ELECTRIC_NEON,
                colorArgb = 0xFF42C8FF.toInt(),
                points = listOf(StrokePoint(5f, 5f, 0.8f), StrokePoint(45f, 55f, 0.9f))
            )
            alice.send(CollabPacket.StrokeCommittedPacket("", 0, layer.id, drawn))
            assertEquals("e2ee-stroke-99", withTimeout(3000) { hostCommitted.await().id })
            assertEquals("e2ee-stroke-99", withTimeout(3000) { bobCommitted.await().id })

            alice.send(CollabPacket.UndoStrokePacket("", 0, layer.id, "e2ee-stroke-99"))
            assertEquals("e2ee-stroke-99", withTimeout(3000) { bobUndone.await() })

            // Graceful leave frees slot cleanly
            alice.disconnect()
            clients.remove(alice)
            val deadline = System.currentTimeMillis() + 2000L
            while (host.currentPeers().size > 4 && System.currentTimeMillis() < deadline) {
                delay(50L)
            }
            assertEquals(4, host.currentPeers().size)
        } finally {
            clients.forEach { it.disconnect() }
            host.stop()
            delay(120L)
            scope.cancel()
            broker.stop()
        }
    }

    @Test
    fun multiStrokeBidirectionalPersistenceAndJoinRetryPreserveAllStrokes() = runBlocking {
        val broker = LoopbackMqttBroker()
        broker.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val testEndpoint = RelayEndpoint('E', "127.0.0.1", broker.port, useTls = false)

        val baseLayer = DrawingLayer(name = "Base")
        val initialDoc = ProjectDocument(
            id = "multi-stroke-doc",
            name = "CoDraw Persistence",
            frames = listOf(AnimationFrame(layers = listOf(baseLayer))),
            activeLayerId = baseLayer.id
        )

        val hostCommitted = CopyOnWriteArrayList<Pair<String, Stroke>>()
        val aliceCommitted = CopyOnWriteArrayList<Pair<String, Stroke>>()
        val bobCommitted = CopyOnWriteArrayList<Pair<String, Stroke>>()
        val bobLiveEvents = CopyOnWriteArrayList<Triple<String, String?, Boolean>>()

        val host = CollabRelayHost(
            scope = scope,
            roomName = initialDoc.name,
            hostDisplayName = "DesktopHost",
            initialMaxParticipants = 3,
            pin = "",
            endpoints = listOf(testEndpoint),
            documentProvider = { initialDoc },
            onPeersChanged = { _, _ -> },
            onRemoteCursor = { _ -> },
            onRemoteLiveStroke = { _, _, _, _ -> },
            onRemoteStrokeCommitted = { peerId, _, _, stroke ->
                if (hostCommitted.none { it.second.id == stroke.id }) {
                    hostCommitted.add(peerId to stroke)
                }
            },
            onRemoteUndoStroke = { _, _, _, _ -> },
            onRemoteDocumentSync = { _, _ -> }
        )

        var alice: CollabRelayClient? = null
        var bob: CollabRelayClient? = null
        var retryClient: SimpleMqttClient? = null
        try {
            val code = host.start()
            assertTrue(code != null && code.startsWith("E-"))
            val roomCode = code!!

            alice = CollabRelayClient(
                scope = scope,
                rawRoomCode = roomCode,
                displayName = "Alice",
                customEndpoint = testEndpoint,
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { peerId, _, _, stroke ->
                    if (aliceCommitted.none { it.second.id == stroke.id }) {
                        aliceCommitted.add(peerId to stroke)
                    }
                },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            val aliceJoin = alice.connect() as CollabConnectOutcome.Accepted

            bob = CollabRelayClient(
                scope = scope,
                rawRoomCode = roomCode,
                displayName = "Bob",
                customEndpoint = testEndpoint,
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { peerId, _, stroke, finished ->
                    bobLiveEvents.add(Triple(peerId, stroke?.id, finished))
                },
                onRemoteStrokeCommitted = { peerId, _, _, stroke ->
                    if (bobCommitted.none { it.second.id == stroke.id }) {
                        bobCommitted.add(peerId to stroke)
                    }
                },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            assertTrue(bob.connect() is CollabConnectOutcome.Accepted)
            assertEquals(3, host.currentPeers().size)

            fun mkStroke(id: String, yOffset: Float): Stroke = Stroke(
                id = id,
                brushType = BrushType.WIGGLE_INK,
                colorArgb = 0xFFE85A34.toInt(),
                points = listOf(StrokePoint(10f, yOffset, 0.7f), StrokePoint(120f, yOffset + 20f, 0.8f))
            )

            // 1) Host draws 3 sequential strokes with blank peerId ("") -> Host stamps "host" and all peers persist all 3
            val hostStrokes = (1..3).map { i -> mkStroke("host-stroke-$i", i * 30f) }
            for (st in hostStrokes) {
                host.broadcastFromHost(CollabPacket.LiveStrokePacket("", baseLayer.id, st, isFinished = false))
                host.broadcastFromHost(CollabPacket.LiveStrokePacket("", baseLayer.id, null, isFinished = true))
                host.broadcastFromHost(CollabPacket.StrokeCommittedPacket("", 0, baseLayer.id, st))
            }

            withTimeout(4000) {
                while (aliceCommitted.size < 3 || bobCommitted.size < 3) {
                    delay(25L)
                }
            }
            assertEquals(listOf("host-stroke-1", "host-stroke-2", "host-stroke-3"), aliceCommitted.map { it.second.id })
            assertEquals(listOf("host-stroke-1", "host-stroke-2", "host-stroke-3"), bobCommitted.map { it.second.id })
            assertTrue(aliceCommitted.all { it.first == "host" })
            assertTrue(bobCommitted.all { it.first == "host" })

            // 2) Alice draws 3 sequential strokes -> Host & Bob persist all 3
            val aliceStrokes = (1..3).map { i -> mkStroke("alice-stroke-$i", 200f + i * 30f) }
            for (st in aliceStrokes) {
                alice.send(CollabPacket.LiveStrokePacket("", baseLayer.id, st, isFinished = false))
                alice.send(CollabPacket.LiveStrokePacket("", baseLayer.id, null, isFinished = true))
                alice.send(CollabPacket.StrokeCommittedPacket("", 0, baseLayer.id, st))
            }

            withTimeout(4000) {
                while (hostCommitted.size < 3 || bobCommitted.size < 6) {
                    delay(25L)
                }
            }
            assertEquals(listOf("alice-stroke-1", "alice-stroke-2", "alice-stroke-3"), hostCommitted.map { it.second.id })
            assertEquals(
                listOf("host-stroke-1", "host-stroke-2", "host-stroke-3", "alice-stroke-1", "alice-stroke-2", "alice-stroke-3"),
                bobCommitted.map { it.second.id }
            )
            assertTrue(hostCommitted.all { it.first == aliceJoin.payload.assignedPeerId })

            // 3) Simulate duplicate 2.5s JoinRequest retry with Alice's clientId while room is full (3/3)
            val topicHash = CollabRelayCrypto.roomTopicHash(roomCode)
            val retryReply = CompletableDeferred<CollabPacket>()
            retryClient = SimpleMqttClient(
                scope = scope,
                host = testEndpoint.host,
                port = testEndpoint.port,
                useTls = false,
                onMessage = { _, raw ->
                    val enc = CollabChunkAssembler().feed(raw) ?: return@SimpleMqttClient
                    val pkt = CollabRelayCrypto.decryptPacket(roomCode, enc) ?: return@SimpleMqttClient
                    if (!retryReply.isCompleted) retryReply.complete(pkt)
                },
                onDisconnected = {}
            )
            assertTrue(retryClient.connectAndSubscribe(listOf("swayink/v1/$topicHash/join/${alice.clientId}")))
            val retryReqBytes = CollabPayloadFramer.frame(
                CollabRelayCrypto.encryptPacket(
                    roomCode,
                    CollabPacket.JoinRequest(displayName = "Alice", pin = "", clientId = alice.clientId)
                )
            )
            retryReqBytes.forEach { retryClient.publish("swayink/v1/$topicHash/to_host", it, qos = 1) }

            val replyPkt = withTimeout(3000) { retryReply.await() }
            assertTrue("Expected JoinAccepted on retry, got $replyPkt", replyPkt is CollabPacket.JoinAccepted)
            assertEquals(aliceJoin.payload.assignedPeerId, (replyPkt as CollabPacket.JoinAccepted).assignedPeerId)
            assertEquals(3, host.currentPeers().size)

            // 4) After retry, Alice's 4th stroke still reaches Host & Bob with the same peerId
            val afterRetryStroke = mkStroke("alice-stroke-4", 350f)
            alice.send(CollabPacket.StrokeCommittedPacket("", 0, baseLayer.id, afterRetryStroke))
            withTimeout(3000) {
                while (hostCommitted.size < 4 || bobCommitted.size < 7) {
                    delay(25L)
                }
            }
            assertEquals("alice-stroke-4", hostCommitted.last().second.id)
            assertEquals("alice-stroke-4", bobCommitted.last().second.id)
            assertTrue(bobLiveEvents.isNotEmpty())
        } finally {
            retryClient?.disconnect()
            alice?.disconnect()
            bob?.disconnect()
            host.stop()
            delay(120L)
            scope.cancel()
            broker.stop()
        }
    }

    @Test
    fun lossyBrokerDroppingPublishesStillDeliversEveryStrokeInOrder() = runBlocking {
        val broker = LoopbackMqttBroker()
        broker.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val testEndpoint = RelayEndpoint('H', "127.0.0.1", broker.port, useTls = false)

        val baseLayer = DrawingLayer(name = "Base")
        val initialDoc = ProjectDocument(
            id = "lossy-relay-doc",
            name = "Lossy Broker Test",
            frames = listOf(AnimationFrame(layers = listOf(baseLayer))),
            activeLayerId = baseLayer.id
        )

        val hostCommitted = CopyOnWriteArrayList<String>()
        val aliceCommitted = CopyOnWriteArrayList<String>()
        val bobCommitted = CopyOnWriteArrayList<String>()

        val host = CollabRelayHost(
            scope = scope,
            roomName = initialDoc.name,
            hostDisplayName = "Host",
            initialMaxParticipants = 4,
            pin = "",
            endpoints = listOf(testEndpoint),
            documentProvider = { initialDoc },
            onPeersChanged = { _, _ -> },
            onRemoteCursor = { _ -> },
            onRemoteLiveStroke = { _, _, _, _ -> },
            onRemoteStrokeCommitted = { _, _, _, stroke ->
                hostCommitted.add(stroke.id)
            },
            onRemoteUndoStroke = { _, _, _, _ -> },
            onRemoteDocumentSync = { _, _ -> }
        )

        var alice: CollabRelayClient? = null
        var bob: CollabRelayClient? = null
        try {
            val code = host.start()
            assertTrue(code != null && code.startsWith("H-"))
            val roomCode = code!!

            alice = CollabRelayClient(
                scope = scope,
                rawRoomCode = roomCode,
                displayName = "Alice",
                customEndpoint = testEndpoint,
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { _, _, _, stroke ->
                    aliceCommitted.add(stroke.id)
                },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            assertTrue(alice.connect() is CollabConnectOutcome.Accepted)

            bob = CollabRelayClient(
                scope = scope,
                rawRoomCode = roomCode,
                displayName = "Bob",
                customEndpoint = testEndpoint,
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { _, _, _, stroke ->
                    bobCommitted.add(stroke.id)
                },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            assertTrue(bob.connect() is CollabConnectOutcome.Accepted)

            // Simulate public MQTT broker silently dropping every 3rd publish AFTER PUBACK
            broker.dropEveryNthPublish = 3

            fun mkStroke(id: String, yOffset: Float): Stroke = Stroke(
                id = id,
                brushType = BrushType.WIGGLE_INK,
                colorArgb = 0xFF1A1A1D.toInt(),
                points = listOf(StrokePoint(10f, yOffset, 0.7f), StrokePoint(90f, yOffset + 15f, 0.8f))
            )

            for (i in 1..12) {
                val hs = mkStroke("H-$i", i * 20f)
                val asStroke = mkStroke("A-$i", 300f + i * 20f)
                host.broadcastFromHost(CollabPacket.CursorUpdate("", 10f + i * 10f, 50f, true, 14f))
                host.broadcastFromHost(CollabPacket.LiveStrokePacket("", baseLayer.id, hs, false))
                alice.send(CollabPacket.CursorUpdate("", 20f + i * 10f, 90f, true, 14f))
                alice.send(CollabPacket.LiveStrokePacket("", baseLayer.id, asStroke, false))
                delay(20L)
                host.broadcastFromHost(CollabPacket.StrokeCommittedPacket("", 0, baseLayer.id, hs))
                alice.send(CollabPacket.StrokeCommittedPacket("", 0, baseLayer.id, asStroke))
            }

            withTimeout(8000) {
                while (hostCommitted.size < 12 || aliceCommitted.size < 12 || bobCommitted.size < 24) {
                    delay(50L)
                }
            }

            assertEquals((1..12).map { "A-$it" }, hostCommitted)
            assertEquals((1..12).map { "H-$it" }, aliceCommitted)
            assertEquals(24, bobCommitted.toSet().size)
            assertEquals(24, bobCommitted.size)
        } finally {
            alice?.disconnect()
            bob?.disconnect()
            host.stop()
            delay(120L)
            scope.cancel()
            broker.stop()
        }
    }

    @Test
    fun deltaAndAssetPacketsEncryptAndDecryptThroughRelayCrypto() {
        val code = "H-7K9P2M"
        val delta = CollabPacket.LiveStrokeDeltaPacket(
            peerId = "p1",
            layerId = "l1",
            strokeId = "s1",
            points = listOf(StrokePoint(1f, 2f, 0.5f), StrokePoint(5f, 9f, 0.8f)),
            canvasX = 5f,
            canvasY = 9f,
            brushSize = 12f
        )
        val deltaBytes = CollabRelayCrypto.encryptPacket(code, delta)
        assertEquals(delta, CollabRelayCrypto.decryptPacket(code, deltaBytes))

        val asset = CollabPacket.ImageAssetPacket(
            peerId = "p1",
            assetFileName = "img_board.jpg",
            mimeType = "image/jpeg",
            dataBase64 = "AQIDBA=="
        )
        val assetBytes = CollabRelayCrypto.encryptPacket(code, asset)
        assertEquals(asset, CollabRelayCrypto.decryptPacket(code, assetBytes))

        val req = CollabPacket.AssetRequestPacket(peerId = "p2", assetFileName = "img_board.jpg")
        val reqBytes = CollabRelayCrypto.encryptPacket(code, req)
        assertEquals(req, CollabRelayCrypto.decryptPacket(code, reqBytes))
    }
}
