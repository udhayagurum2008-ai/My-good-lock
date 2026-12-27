package com.example

import com.example.core.DuplicateGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class DuplicateGrouperTest {

    @Test
    fun `two stage grouping hashes only size collisions and calculates reclaimable bytes`() {
        val hashedKeys = mutableListOf<String>()
        val candidates = listOf(
            DuplicateGrouper.Candidate("unique", 100L, "unique.jpg"),
            DuplicateGrouper.Candidate("a1", 500L, "a_copy.jpg"),
            DuplicateGrouper.Candidate("a2", 500L, "a_orig.jpg"),
            DuplicateGrouper.Candidate("b_same_size_diff_content", 500L, "b.jpg"),
        )
        val content = mapOf(
            "unique" to "only-100-bytes".toByteArray(),
            "a1" to "duplicate-bytes".toByteArray(),
            "a2" to "duplicate-bytes".toByteArray(),
            "b_same_size_diff_content" to "different-bytes".toByteArray(),
        )

        val groups = DuplicateGrouper.groupDuplicates(candidates) { c ->
            hashedKeys += c.key
            val data = content.getValue(c.key)
            DuplicateGrouper.computePartialSha256(
                sizeBytes = data.size.toLong(),
                openFirst = { ByteArrayInputStream(data) },
            )
        }

        // Only the 500-byte size collision group should ever be hashed
        assertEquals(listOf("a1", "a2", "b_same_size_diff_content"), hashedKeys)
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().items.size)
        assertEquals(500L, groups.first().reclaimableBytes)
    }

    @Test
    fun `partial sha256 reads first 64KB and last 64KB for large files`() {
        val size = 200 * 1024
        val file1 = ByteArray(size) { i -> (i % 251).toByte() }
        val file2 = file1.clone()
        val file3 = file1.clone().also { it[size - 5] = (it[size - 5] + 1).toByte() }

        val h1 = DuplicateGrouper.computePartialSha256(
            sizeBytes = size.toLong(),
            openFirst = { ByteArrayInputStream(file1) },
            openForTail = { ByteArrayInputStream(file1) },
        )
        val h2 = DuplicateGrouper.computePartialSha256(
            sizeBytes = size.toLong(),
            openFirst = { ByteArrayInputStream(file2) },
            openForTail = { ByteArrayInputStream(file2) },
        )
        val h3 = DuplicateGrouper.computePartialSha256(
            sizeBytes = size.toLong(),
            openFirst = { ByteArrayInputStream(file3) },
            openForTail = { ByteArrayInputStream(file3) },
        )

        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }
}
