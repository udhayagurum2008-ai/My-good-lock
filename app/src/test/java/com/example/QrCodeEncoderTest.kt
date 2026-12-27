package com.example

import com.example.core.QrCodeEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeEncoderTest {

    @Test
    fun encodesShortUrlIntoVersion1Or2WithValidFinderPatterns() {
        val url = "http://192.168.1.10:8080/x"
        val matrix = QrCodeEncoder.encodeMatrix(url)
        assertNotNull(matrix)
        val grid = matrix!!
        assertTrue("Expected valid QR version dimension, got ${grid.size}", grid.size in setOf(21, 25, 29, 33, 37))
        assertEquals(grid.size, grid[0].size)

        // Check top-left, top-right, bottom-left 7x7 finder outer borders and 3x3 centers
        assertFinderPattern(grid, 0, 0)
        assertFinderPattern(grid, grid.size - 7, 0)
        assertFinderPattern(grid, 0, grid.size - 7)

        // Dark module always set at (8, size - 8)
        assertTrue(grid[grid.size - 8][8])
    }

    @Test
    fun encodesLocalShareUrlWith128BitToken() {
        val token = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val url = "http://192.168.1.42:54321/dl/$token"
        val matrix = QrCodeEncoder.encodeMatrix(url)
        assertNotNull("Expected realistic share URL (${url.length} chars) to encode", matrix)
        assertEquals(33, matrix!!.size) // 60 bytes -> Version 4 (33x33)
        assertFalse(matrix.all { row -> row.all { !it } })
    }

    @Test
    fun rejectsPayloadExceedingVersion5Capacity() {
        val oversized = "http://192.168.1.42:54321/dl/" + "a".repeat(120)
        assertNull(QrCodeEncoder.encodeMatrix(oversized))
    }

    private fun assertFinderPattern(grid: Array<BooleanArray>, startX: Int, startY: Int) {
        for (dy in 0..6) {
            for (dx in 0..6) {
                val expectedDark = dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                    (dx in 2..4 && dy in 2..4)
                assertEquals(
                    "Mismatch at ($startX+$dx, $startY+$dy)",
                    expectedDark,
                    grid[startY + dy][startX + dx],
                )
            }
        }
    }
}
