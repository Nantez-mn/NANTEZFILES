package com.example.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanShareAndQrTest {

    @Test
    fun normalizeSenderBaseUrl_handlesIpPortAndScheme() {
        assertEquals("http://192.168.43.1:47823", LanShareEngine.normalizeSenderBaseUrl("192.168.43.1"))
        assertEquals("http://192.168.43.1:47823", LanShareEngine.normalizeSenderBaseUrl("192.168.43.1:47823"))
        assertEquals("http://10.0.0.5:8080", LanShareEngine.normalizeSenderBaseUrl("http://10.0.0.5:8080/"))
        assertEquals("http://192.168.1.9:47823", LanShareEngine.normalizeSenderBaseUrl("nantez://192.168.1.9:47823"))
        assertEquals("", LanShareEngine.normalizeSenderBaseUrl("   "))
    }

    @Test
    fun sanitizeFileName_blocksPathTraversalAndInvalidChars() {
        assertEquals("photo.jpg", LanShareEngine.sanitizeFileName("../../evil/photo.jpg"))
        assertEquals("clip_1_.mp4", LanShareEngine.sanitizeFileName("clip:1?.mp4"))
        assertTrue(LanShareEngine.sanitizeFileName("...").isNotBlank())
    }

    @Test
    fun qrCodeGenerator_producesValidMatrixWithFinderPatternsAndDarkModule() {
        val matrix = QrCodeGenerator.encodeMatrix("http://192.168.43.1:47823")
        assertNotNull(matrix)
        val grid = matrix!!
        val size = grid.size
        // Version 2 is 25x25 for a 24-byte URL
        assertTrue("Expected standard QR size >= 25, got $size", size >= 25)
        // Top-left 7x7 finder corners and center
        assertTrue(grid[0][0])
        assertTrue(grid[0][6])
        assertTrue(grid[6][0])
        assertTrue(grid[6][6])
        assertTrue(grid[3][3])
        // Dark module at (size - 8, 8)
        assertTrue(grid[size - 8][8])
    }
}
