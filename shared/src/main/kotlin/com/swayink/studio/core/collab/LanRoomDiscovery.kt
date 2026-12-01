package com.swayink.studio.core.collab

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

class LanRoomDiscovery(
    private val scope: CoroutineScope,
    private val discoveryPort: Int = DEFAULT_DISCOVERY_PORT
) {
    private val _rooms = MutableStateFlow<List<DiscoveredLanRoom>>(emptyList())
    val rooms: StateFlow<List<DiscoveredLanRoom>> = _rooms.asStateFlow()

    private val seenRooms = ConcurrentHashMap<String, DiscoveredLanRoom>()
    private var listenJob: Job? = null

    @Volatile
    private var socket: DatagramSocket? = null

    fun start() {
        if (listenJob?.isActive == true) return
        listenJob = scope.launch(Dispatchers.IO) {
            val s = runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1000
                    bind(InetSocketAddress(discoveryPort))
                }
            }.getOrNull() ?: return@launch
            socket = s

            val buf = ByteArray(4096)
            val packet = DatagramPacket(buf, buf.size)
            while (isActive) {
                try {
                    s.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    val raw = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val beacon = runCatching {
                        CollabJson.decodeFromString<LanBeaconPayload>(raw)
                    }.getOrNull() ?: continue

                    val key = "$senderIp:${beacon.tcpPort}"
                    val now = System.currentTimeMillis()
                    seenRooms[key] = DiscoveredLanRoom(
                        key = key,
                        roomName = beacon.roomName,
                        hostName = beacon.hostName,
                        hostAddress = senderIp,
                        tcpPort = beacon.tcpPort,
                        currentCount = beacon.currentCount,
                        maxParticipants = beacon.maxParticipants,
                        hasPin = beacon.hasPin,
                        lastSeenMs = now
                    )
                    publishFreshRooms(now)
                } catch (_: SocketTimeoutException) {
                    publishFreshRooms(System.currentTimeMillis())
                } catch (_: Throwable) {
                    if (!isActive) break
                }
            }
            runCatching { s.close() }
            socket = null
        }
    }

    fun stop() {
        listenJob?.cancel()
        listenJob = null
        runCatching { socket?.close() }
        socket = null
        seenRooms.clear()
        _rooms.value = emptyList()
    }

    private fun publishFreshRooms(now: Long) {
        val cutoff = now - 7000L
        val it = seenRooms.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.lastSeenMs < cutoff) {
                it.remove()
            }
        }
        _rooms.value = seenRooms.values.sortedByDescending { it.lastSeenMs }
    }
}
