package com.swayink.studio.core.collab

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal data class MqttWill(
    val topic: String,
    val payload: ByteArray
)

/**
 * Lightweight, pure-Kotlin MQTT 3.1.1 client supporting TCP & TLS with SNI,
 * Last Will and Testament (LWT), keepalive PINGREQ/PINGRESP, subscribe, and QoS 0 publish.
 */
internal class SimpleMqttClient(
    private val scope: CoroutineScope,
    private val host: String,
    private val port: Int,
    private val useTls: Boolean,
    private val onMessage: (topic: String, payload: ByteArray) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val packetIdGen = AtomicInteger(1)
    private val random = SecureRandom()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var connected = false

    private var outbound: Channel<ByteArray>? = null
    private var writerJob: Job? = null
    private var pingJob: Job? = null
    private var readerJob: Job? = null

    suspend fun connectAndSubscribe(
        topics: List<String>,
        will: MqttWill? = null,
        connectTimeoutMs: Int = 6000
    ): Boolean = withContext(Dispatchers.IO) {
        var activeSock: Socket? = null
        try {
            val plain = Socket()
            plain.tcpNoDelay = true
            plain.connect(InetSocketAddress(host, port), connectTimeoutMs)
            plain.soTimeout = connectTimeoutMs

            activeSock = if (useTls) {
                val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(plain, host, port, true) as SSLSocket
                tls.soTimeout = connectTimeoutMs
                tls.startHandshake()
                tls
            } else {
                plain
            }

            val input = BufferedInputStream(activeSock.getInputStream(), 32768)
            val output = activeSock.getOutputStream()

            // Send CONNECT
            val clientId = buildClientId()
            sendConnect(output, clientId, will)

            // Wait for CONNACK
            val connAck = readRawPacket(input)
            if (connAck == null || connAck.type != 2 || connAck.body.size < 2 || (connAck.body[1].toInt() and 0xFF) != 0) {
                runCatching { activeSock.close() }
                return@withContext false
            }

            // Subscribe before going into async reader loop
            if (topics.isNotEmpty()) {
                val subId = packetIdGen.getAndIncrement() and 0xFFFF
                sendSubscribe(output, subId, topics)
                val deadline = System.currentTimeMillis() + connectTimeoutMs
                var subAcked = false
                while (System.currentTimeMillis() < deadline && !subAcked) {
                    val pkt = readRawPacket(input) ?: break
                    when (pkt.type) {
                        9 -> subAcked = true // SUBACK
                        3 -> dispatchPublish(pkt.header, pkt.body)
                    }
                }
                if (!subAcked) {
                    runCatching { activeSock.close() }
                    return@withContext false
                }
            }

            activeSock.soTimeout = 45_000
            socket = activeSock
            connected = true

            val channel = Channel<ByteArray>(Channel.UNLIMITED)
            outbound = channel

            writerJob = scope.launch(Dispatchers.IO) {
                try {
                    for (bytes in channel) {
                        output.write(bytes)
                        output.flush()
                    }
                } catch (_: Throwable) {
                }
            }

            pingJob = scope.launch(Dispatchers.IO) {
                try {
                    while (isActive && connected) {
                        delay(15_000L)
                        if (!connected) break
                        channel.trySend(byteArrayOf(0xC0.toByte(), 0x00))
                    }
                } catch (_: Throwable) {
                }
            }

            readerJob = scope.launch(Dispatchers.IO) {
                var reason = ""
                try {
                    while (connected && isActive) {
                        val pkt = readRawPacket(input) ?: break
                        if (pkt.type == 3) {
                            dispatchPublish(pkt.header, pkt.body)
                        }
                    }
                } catch (t: Throwable) {
                    reason = t.message ?: ""
                } finally {
                    val wasConnected = connected
                    connected = false
                    pingJob?.cancel()
                    writerJob?.cancel()
                    channel.close()
                    runCatching { activeSock.close() }
                    socket = null
                    if (wasConnected) {
                        onDisconnected(reason)
                    }
                }
            }

            true
        } catch (_: Throwable) {
            runCatching { activeSock?.close() }
            connected = false
            socket = null
            false
        }
    }

    fun publish(topic: String, payload: ByteArray): Boolean {
        if (!connected) return false
        val topicBytes = topic.toByteArray(Charsets.UTF_8)
        val body = ByteArrayOutputStream(2 + topicBytes.size + payload.size)
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(payload)
        val bodyBytes = body.toByteArray()

        val packet = ByteArrayOutputStream(5 + bodyBytes.size)
        packet.write(0x30) // PUBLISH QoS 0
        encodeRemainingLength(packet, bodyBytes.size)
        packet.write(bodyBytes)
        return outbound?.trySend(packet.toByteArray())?.isSuccess == true
    }

    fun disconnect() {
        val wasConnected = connected
        connected = false
        val ch = outbound
        outbound = null
        val sock = socket
        socket = null
        pingJob?.cancel()
        pingJob = null
        readerJob?.cancel()
        readerJob = null
        if (wasConnected && ch != null) {
            ch.trySend(byteArrayOf(0xE0.toByte(), 0x00))
        }
        val wJob = writerJob
        writerJob = null
        scope.launch(Dispatchers.IO) {
            if (wasConnected) delay(60L)
            ch?.close()
            wJob?.cancel()
            runCatching { sock?.close() }
        }
    }

    private fun buildClientId(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val sb = StringBuilder(16).append("sw")
        for (i in 0 until 12) {
            sb.append(alphabet[random.nextInt(alphabet.length)])
        }
        return sb.toString()
    }

    private fun sendConnect(output: OutputStream, clientId: String, will: MqttWill?) {
        val varHeader = ByteArrayOutputStream(128)
        writeMqttString(varHeader, "MQTT")
        varHeader.write(0x04) // MQTT 3.1.1

        var flags = 0x02 // Clean Session
        if (will != null) {
            flags = flags or 0x04 // Will Flag, QoS 0, retain 0
        }
        varHeader.write(flags)
        varHeader.write(0x00)
        varHeader.write(25) // KeepAlive = 25s

        writeMqttString(varHeader, clientId)
        if (will != null) {
            writeMqttString(varHeader, will.topic)
            varHeader.write((will.payload.size ushr 8) and 0xFF)
            varHeader.write(will.payload.size and 0xFF)
            varHeader.write(will.payload)
        }

        val payloadBytes = varHeader.toByteArray()
        val packet = ByteArrayOutputStream(5 + payloadBytes.size)
        packet.write(0x10)
        encodeRemainingLength(packet, payloadBytes.size)
        packet.write(payloadBytes)
        output.write(packet.toByteArray())
        output.flush()
    }

    private fun sendSubscribe(output: OutputStream, packetId: Int, topics: List<String>) {
        val body = ByteArrayOutputStream(128)
        body.write((packetId ushr 8) and 0xFF)
        body.write(packetId and 0xFF)
        for (t in topics) {
            writeMqttString(body, t)
            body.write(0x00) // QoS 0
        }
        val bodyBytes = body.toByteArray()
        val packet = ByteArrayOutputStream(5 + bodyBytes.size)
        packet.write(0x82)
        encodeRemainingLength(packet, bodyBytes.size)
        packet.write(bodyBytes)
        output.write(packet.toByteArray())
        output.flush()
    }

    private fun dispatchPublish(header: Int, body: ByteArray) {
        if (body.size < 2) return
        val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
        var offset = 2 + topicLen
        if (offset > body.size) return
        val topic = String(body, 2, topicLen, Charsets.UTF_8)
        val qos = (header ushr 1) and 0x03
        if (qos > 0) {
            offset += 2
            if (offset > body.size) return
        }
        val payload = body.copyOfRange(offset, body.size)
        onMessage(topic, payload)
    }

    private class RawPacket(val header: Int, val body: ByteArray) {
        val type: Int get() = (header ushr 4) and 0x0F
    }

    private fun readRawPacket(input: InputStream): RawPacket? {
        val header = input.read()
        if (header < 0) return null
        val remLen = readRemainingLength(input)
        val body = ByteArray(remLen)
        readFully(input, body)
        return RawPacket(header, body)
    }

    private fun readRemainingLength(input: InputStream): Int {
        var multiplier = 1
        var value = 0
        var digitCount = 0
        while (true) {
            val encoded = input.read()
            if (encoded < 0) throw EOFException("Unexpected EOF reading MQTT length")
            value += (encoded and 127) * multiplier
            if ((encoded and 128) == 0) return value
            multiplier *= 128
            digitCount++
            if (digitCount > 4) throw IllegalStateException("Malformed MQTT remaining length")
        }
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var pos = 0
        while (pos < dest.size) {
            val r = input.read(dest, pos, dest.size - pos)
            if (r < 0) throw EOFException("Unexpected EOF reading MQTT packet body")
            pos += r
        }
    }

    private fun writeMqttString(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun encodeRemainingLength(out: ByteArrayOutputStream, length: Int) {
        var x = length
        do {
            var digit = x and 0x7F
            x = x ushr 7
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
    }
}
