package com.swayink.studio.core.collab

import kotlinx.serialization.encodeToString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class RelayEndpoint(
    val codePrefix: Char,
    val host: String,
    val port: Int,
    val useTls: Boolean
)

object RelayDirectory {
    val defaults: List<RelayEndpoint> = listOf(
        RelayEndpoint('H', "broker.hivemq.com", 8883, useTls = true),
        RelayEndpoint('E', "broker.emqx.io", 8883, useTls = true),
        RelayEndpoint('M', "test.mosquitto.org", 8883, useTls = true)
    )

    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()
    private val roomCodeRegex = Regex("^[A-Z]-[A-Z0-9]{6}$")

    fun forPrefix(prefix: Char): RelayEndpoint? =
        defaults.firstOrNull { it.codePrefix == prefix.uppercaseChar() }

    fun generateRoomCode(prefix: Char): String {
        val sb = StringBuilder(8)
        sb.append(prefix.uppercaseChar()).append('-')
        for (i in 0 until 6) {
            sb.append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
        }
        return sb.toString()
    }

    fun normalizeRoomCode(raw: String): String {
        val cleaned = raw.trim().uppercase().replace(Regex("[^A-Z0-9-]"), "")
        return when {
            roomCodeRegex.matches(cleaned) -> cleaned
            cleaned.length == 6 && cleaned.all { it.isLetterOrDigit() } -> "${defaults.first().codePrefix}-$cleaned"
            cleaned.length == 7 && cleaned[1] != '-' && cleaned.all { it.isLetterOrDigit() } ->
                "${cleaned[0]}-${cleaned.substring(1)}"
            else -> ""
        }
    }

    fun parseRoomCode(raw: String, overrideEndpoint: RelayEndpoint? = null): Pair<RelayEndpoint, String>? {
        val normalized = normalizeRoomCode(raw)
        if (normalized.isEmpty()) return null
        val endpoint = overrideEndpoint ?: forPrefix(normalized[0]) ?: return null
        return endpoint to normalized
    }
}

object CollabRelayCrypto {
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val secureRandom = SecureRandom()

    fun roomTopicHash(normalizedCode: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("swayink-collab-v1:$normalizedCode".toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(20)
        for (i in 0 until 10) {
            val b = digest[i].toInt() and 0xFF
            sb.append(Character.forDigit((b ushr 4) and 0xF, 16))
            sb.append(Character.forDigit(b and 0xF, 16))
        }
        return sb.toString()
    }

    private fun deriveAesKey(normalizedCode: String): SecretKeySpec {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest("swayink-e2ee-v1:$normalizedCode".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(hash, "AES")
    }

    fun encryptPacket(normalizedCode: String, packet: CollabPacket): ByteArray {
        val jsonBytes = CollabJson.encodeToString<CollabPacket>(packet).toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream(maxOf(128, jsonBytes.size / 2)).also { bos ->
            GZIPOutputStream(bos).use { gzip -> gzip.write(jsonBytes) }
        }.toByteArray()

        val iv = ByteArray(IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveAesKey(normalizedCode), GCMParameterSpec(TAG_BITS, iv))
        val encrypted = cipher.doFinal(compressed)

        val out = ByteArray(IV_BYTES + encrypted.size)
        System.arraycopy(iv, 0, out, 0, IV_BYTES)
        System.arraycopy(encrypted, 0, out, IV_BYTES, encrypted.size)
        return out
    }

    fun decryptPacket(normalizedCode: String, payload: ByteArray): CollabPacket? {
        if (payload.size <= IV_BYTES + 16) return null
        return runCatching {
            val iv = payload.copyOfRange(0, IV_BYTES)
            val cipherBytes = payload.copyOfRange(IV_BYTES, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveAesKey(normalizedCode), GCMParameterSpec(TAG_BITS, iv))
            val compressed = cipher.doFinal(cipherBytes)
            val json = GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
                gzip.readBytes().toString(Charsets.UTF_8)
            }
            CollabJson.decodeFromString<CollabPacket>(json)
        }.getOrNull()
    }
}

object CollabPayloadFramer {
    private const val TAG_SINGLE: Byte = 0x01
    private const val TAG_CHUNK: Byte = 0x02
    private val nextMessageId = AtomicInteger(SecureRandom().nextInt())

    fun frame(raw: ByteArray, maxChunkBytes: Int = 24_000): List<ByteArray> {
        require(maxChunkBytes >= 1024) { "Chunk size must be at least 1024 bytes" }
        if (raw.size <= maxChunkBytes) {
            val single = ByteArray(1 + raw.size)
            single[0] = TAG_SINGLE
            System.arraycopy(raw, 0, single, 1, raw.size)
            return listOf(single)
        }
        val msgId = nextMessageId.getAndIncrement()
        val total = (raw.size + maxChunkBytes - 1) / maxChunkBytes
        val out = ArrayList<ByteArray>(total)
        for (idx in 0 until total) {
            val start = idx * maxChunkBytes
            val end = minOf(raw.size, start + maxChunkBytes)
            val sliceLen = end - start
            val buf = ByteBuffer.allocate(9 + sliceLen)
            buf.put(TAG_CHUNK)
            buf.putInt(msgId)
            buf.putShort(idx.toShort())
            buf.putShort(total.toShort())
            buf.put(raw, start, sliceLen)
            out.add(buf.array())
        }
        return out
    }
}

class CollabChunkAssembler {
    private class PendingAssembly(
        val total: Int,
        val createdAtMs: Long = System.currentTimeMillis()
    ) {
        val parts = arrayOfNulls<ByteArray>(total)
        var receivedCount: Int = 0
    }

    private val pending = ConcurrentHashMap<Int, PendingAssembly>()
    private val completedMsgIds = HashMap<Int, Long>()
    private val lock = Any()

    fun feed(frame: ByteArray): ByteArray? {
        if (frame.isEmpty()) return null
        return when (frame[0].toInt() and 0xFF) {
            0x01 -> frame.copyOfRange(1, frame.size)
            0x02 -> {
                if (frame.size < 9) return null
                val buf = ByteBuffer.wrap(frame)
                buf.get() // tag
                val msgId = buf.getInt()
                val idx = buf.getShort().toInt() and 0xFFFF
                val total = buf.getShort().toInt() and 0xFFFF
                if (total <= 0 || idx >= total || total > 4096) return null
                val slice = ByteArray(frame.size - 9)
                buf.get(slice)

                synchronized(lock) {
                    val now = System.currentTimeMillis()
                    if (completedMsgIds.size > 64) {
                        val completedIt = completedMsgIds.entries.iterator()
                        while (completedIt.hasNext()) {
                            if (now - completedIt.next().value > 15_000L) completedIt.remove()
                        }
                    }
                    val completedAt = completedMsgIds[msgId]
                    if (completedAt != null && now - completedAt <= 15_000L) {
                        return null
                    }
                    if (pending.size > 32) {
                        val it = pending.entries.iterator()
                        while (it.hasNext()) {
                            if (now - it.next().value.createdAtMs > 15_000L) it.remove()
                        }
                    }
                    val entry = pending.getOrPut(msgId) { PendingAssembly(total, now) }
                    if (entry.total != total) return null
                    if (entry.parts[idx] == null) {
                        entry.parts[idx] = slice
                        entry.receivedCount++
                    }
                    if (entry.receivedCount < entry.total) return null
                    pending.remove(msgId)
                    completedMsgIds[msgId] = now

                    val totalBytes = entry.parts.sumOf { it?.size ?: 0 }
                    val assembled = ByteArray(totalBytes)
                    var pos = 0
                    for (p in entry.parts) {
                        val arr = p ?: return null
                        System.arraycopy(arr, 0, assembled, pos, arr.size)
                        pos += arr.size
                    }
                    assembled
                }
            }
            else -> null
        }
    }
}
