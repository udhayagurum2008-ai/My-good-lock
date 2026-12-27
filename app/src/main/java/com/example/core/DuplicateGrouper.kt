package com.example.core

import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure Kotlin two-pass duplicate detector:
 * Stage 1: exact size grouping (only sizes > 0 with >= 2 candidates proceed).
 * Stage 2: fast partial SHA-256 hashing of the first 64KB + last 64KB (+ file length),
 * minimizing disk I/O, RAM, and battery usage on budget devices.
 */
object DuplicateGrouper {
    const val PARTIAL_CHUNK_BYTES = 64 * 1024

    data class Candidate<T>(
        val key: T,
        val sizeBytes: Long,
        val sortName: String,
    )

    data class Group<T>(
        val hash: String,
        val sizeBytes: Long,
        val items: List<Candidate<T>>,
    ) {
        val reclaimableBytes: Long
            get() = sizeBytes * (items.size - 1).coerceAtLeast(0)
    }

    fun <T> groupDuplicates(
        items: List<Candidate<T>>,
        computeHash: (Candidate<T>) -> String?,
    ): List<Group<T>> {
        val sizeCollisions = items
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .filter { it.value.size > 1 }
        if (sizeCollisions.isEmpty()) return emptyList()

        val hashed = mutableListOf<Pair<String, Candidate<T>>>()
        for ((_, bucket) in sizeCollisions) {
            for (candidate in bucket) {
                val digest = computeHash(candidate) ?: continue
                hashed += digest to candidate
            }
        }

        return hashed
            .groupBy { it.first }
            .filter { it.value.size > 1 }
            .map { (hash, pairs) ->
                val sorted = pairs.map { it.second }.sortedBy { it.sortName.lowercase() }
                Group(
                    hash = hash,
                    sizeBytes = sorted.first().sizeBytes,
                    items = sorted,
                )
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Computes partial SHA-256 over first 64KB + last 64KB (or full stream if <= 128KB),
     * mixed with the total byte length to prevent collisions on same-edge files of different sizes.
     */
    fun computePartialSha256(
        sizeBytes: Long,
        openFirst: () -> InputStream?,
        openForTail: (() -> InputStream?)? = null,
    ): String? {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            // Mix exact file size into digest header
            for (shift in 56 downTo 0 step 8) {
                md.update(((sizeBytes ushr shift) and 0xFFL).toByte())
            }

            if (sizeBytes <= PARTIAL_CHUNK_BYTES * 2L) {
                openFirst()?.use { stream ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        md.update(buf, 0, read)
                    }
                } ?: return null
            } else {
                // First 64KB
                openFirst()?.use { stream ->
                    readExactUpTo(stream, PARTIAL_CHUNK_BYTES, md)
                } ?: return null

                // Last 64KB using a second open + skip
                val tailStream = openForTail?.invoke() ?: openFirst() ?: return null
                tailStream.use { stream ->
                    val toSkip = sizeBytes - PARTIAL_CHUNK_BYTES
                    var skipped = 0L
                    val discard = ByteArray(16 * 1024)
                    while (skipped < toSkip) {
                        val remaining = toSkip - skipped
                        val s = stream.skip(remaining)
                        if (s > 0L) {
                            skipped += s
                        } else {
                            val r = stream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                            if (r <= 0) break
                            skipped += r
                        }
                    }
                    readExactUpTo(stream, PARTIAL_CHUNK_BYTES, md)
                }
            }

            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun readExactUpTo(stream: InputStream, maxBytes: Int, md: MessageDigest) {
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val want = minOf(buf.size, maxBytes - total)
            val read = stream.read(buf, 0, want)
            if (read <= 0) break
            md.update(buf, 0, read)
            total += read
        }
    }
}
