package com.swayink.studio

import com.swayink.studio.core.collab.CollabConnectOutcome
import com.swayink.studio.core.collab.CollabPacket
import com.swayink.studio.core.collab.CollabRejectReason
import com.swayink.studio.core.collab.CollabRoomClient
import com.swayink.studio.core.collab.CollabRoomHost
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.ColorMath
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.i18n.stringsFor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CollabRoomTest {

    @Test
    fun hostEnforcesParticipantCapAndAllowsDynamicResize() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val doc = ProjectDocument(id = "room-doc", name = "Collab Canvas")
        val host = CollabRoomHost(
            scope = scope,
            roomName = doc.name,
            hostDisplayName = "HostArtist",
            initialMaxParticipants = 4,
            configuredPort = 0,
            pin = "",
            enableLanBroadcast = false,
            documentProvider = { doc },
            onPeersChanged = { _, _ -> },
            onRemoteCursor = { _ -> },
            onRemoteLiveStroke = { _, _, _, _ -> },
            onRemoteStrokeCommitted = { _, _, _, _ -> },
            onRemoteUndoStroke = { _, _, _, _ -> },
            onRemoteDocumentSync = { _, _ -> }
        )

        val clients = mutableListOf<CollabRoomClient>()
        try {
            val port = host.start()
            assertTrue(port > 0)
            assertEquals(1, host.currentPeers().size)
            assertEquals(4, host.maxParticipants)

            suspend fun connectGuest(name: String, pin: String = ""): CollabConnectOutcome {
                val client = CollabRoomClient(
                    scope = scope,
                    hostAddress = "127.0.0.1",
                    port = port,
                    displayName = name,
                    pin = pin,
                    onPeersChanged = { _, _ -> },
                    onRemoteCursor = { _ -> },
                    onRemoteLiveStroke = { _, _, _, _ -> },
                    onRemoteStrokeCommitted = { _, _, _, _ -> },
                    onRemoteUndoStroke = { _, _, _, _ -> },
                    onRemoteDocumentSync = { _, _ -> },
                    onDisconnected = { _ -> }
                )
                val outcome = client.connect()
                if (outcome is CollabConnectOutcome.Accepted) {
                    clients.add(client)
                }
                return outcome
            }

            // Fill slots 2, 3, 4
            assertTrue(connectGuest("Guest2") is CollabConnectOutcome.Accepted)
            assertTrue(connectGuest("Guest3") is CollabConnectOutcome.Accepted)
            assertTrue(connectGuest("Guest4") is CollabConnectOutcome.Accepted)
            assertEquals(4, host.currentPeers().size)

            // 5th participant must be rejected while cap is 4
            val rejected = connectGuest("Guest5")
            assertEquals(CollabConnectOutcome.Rejected(CollabRejectReason.ROOM_FULL), rejected)

            // Dynamically increase cap to 5
            host.updateMaxParticipants(5)
            assertEquals(5, host.maxParticipants)

            val acceptedAfterResize = connectGuest("Guest5")
            assertTrue(acceptedAfterResize is CollabConnectOutcome.Accepted)
            assertEquals(5, host.currentPeers().size)
        } finally {
            clients.forEach { it.disconnect() }
            host.stop()
            scope.cancel()
        }
    }

    @Test
    fun pinProtectionAndStrokeSyncRoundTripBetweenClients() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val doc = ProjectDocument(id = "sync-doc", name = "PIN Room")
        val targetLayerId = doc.activeLayerId
        val hostCommitted = CompletableDeferred<Stroke>()
        val guestBCommitted = CompletableDeferred<Stroke>()
        val guestBUndo = CompletableDeferred<String>()

        val host = CollabRoomHost(
            scope = scope,
            roomName = doc.name,
            hostDisplayName = "Owner",
            initialMaxParticipants = 4,
            configuredPort = 0,
            pin = "4242",
            enableLanBroadcast = false,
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

        val clients = mutableListOf<CollabRoomClient>()
        try {
            val port = host.start()

            val badPinClient = CollabRoomClient(
                scope = scope,
                hostAddress = "127.0.0.1",
                port = port,
                displayName = "WrongPinUser",
                pin = "0000",
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { _, _, _, _ -> },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            assertEquals(CollabConnectOutcome.Rejected(CollabRejectReason.INVALID_PIN), badPinClient.connect())

            val clientA = CollabRoomClient(
                scope = scope,
                hostAddress = "127.0.0.1",
                port = port,
                displayName = "Alice",
                pin = "4242",
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { _, _, _, _ -> },
                onRemoteUndoStroke = { _, _, _, _ -> },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )
            val clientB = CollabRoomClient(
                scope = scope,
                hostAddress = "127.0.0.1",
                port = port,
                displayName = "Bob",
                pin = "4242",
                onPeersChanged = { _, _ -> },
                onRemoteCursor = { _ -> },
                onRemoteLiveStroke = { _, _, _, _ -> },
                onRemoteStrokeCommitted = { _, _, _, stroke ->
                    if (!guestBCommitted.isCompleted) guestBCommitted.complete(stroke)
                },
                onRemoteUndoStroke = { _, _, _, strokeId ->
                    if (!guestBUndo.isCompleted) guestBUndo.complete(strokeId)
                },
                onRemoteDocumentSync = { _, _ -> },
                onDisconnected = { _ -> }
            )

            assertTrue(clientA.connect() is CollabConnectOutcome.Accepted)
            clients.add(clientA)
            assertTrue(clientB.connect() is CollabConnectOutcome.Accepted)
            clients.add(clientB)

            val stroke = Stroke(
                id = "collab-stroke-1",
                brushType = BrushType.WIGGLE_INK,
                colorArgb = 0xFFE85A34.toInt(),
                baseSize = 16f,
                points = listOf(StrokePoint(10f, 20f, 0.7f), StrokePoint(80f, 110f, 0.9f))
            )
            clientA.send(CollabPacket.StrokeCommittedPacket("", 0, targetLayerId, stroke))

            val seenHost = withTimeout(3000) { hostCommitted.await() }
            val seenBob = withTimeout(3000) { guestBCommitted.await() }
            assertEquals("collab-stroke-1", seenHost.id)
            assertEquals("collab-stroke-1", seenBob.id)

            clientA.send(CollabPacket.UndoStrokePacket("", 0, targetLayerId, "collab-stroke-1"))
            val undoneAtBob = withTimeout(3000) { guestBUndo.await() }
            assertEquals("collab-stroke-1", undoneAtBob)
        } finally {
            clients.forEach { it.disconnect() }
            host.stop()
            scope.cancel()
        }
    }

    @Test
    fun colorMathAndAllFiveLanguagePacksAreValid() {
        val sampleColors = listOf(
            0xFFFF0000.toInt(),
            0xFF00FF00.toInt(),
            0xFF0000FF.toInt(),
            0xFFE85A34.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF1A1A1D.toInt()
        )
        for (c in sampleColors) {
            val hsv = ColorMath.argbToHsv(c)
            val roundTripped = ColorMath.hsvToArgb(hsv[0], hsv[1], hsv[2])
            val dr = abs(((c ushr 16) and 0xFF) - ((roundTripped ushr 16) and 0xFF))
            val dg = abs(((c ushr 8) and 0xFF) - ((roundTripped ushr 8) and 0xFF))
            val db = abs((c and 0xFF) - (roundTripped and 0xFF))
            assertTrue("Channel drift too high for $c", dr <= 2 && dg <= 2 && db <= 2)
        }

        for (lang in AppLanguage.entries) {
            val s = stringsFor(lang)
            assertTrue(s.stylusGuide.title.isNotBlank())
            assertTrue(s.stylusGuide.samsungBody.isNotBlank())
            assertTrue(s.stylusGuide.xiaomiBody.isNotBlank())
            assertTrue(s.stylusGuide.honorBody.isNotBlank())
            assertTrue(s.stylusGuide.lenovoBody.isNotBlank())
            assertTrue(s.collab.title.isNotBlank())
            assertTrue(s.collab.hostStartBtn.isNotBlank())
            assertTrue(s.desktopShortcutsHint.isNotBlank())
        }
    }
}
