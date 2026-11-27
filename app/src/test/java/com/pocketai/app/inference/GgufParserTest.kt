package com.pocketai.app.inference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GgufParserTest {

    @Test
    fun testValidGgufV3HeaderParsing() {
        val tempFile = File.createTempFile("test_model", ".gguf").apply { deleteOnExit() }

        // Construct synthetic valid GGUF v3 binary
        FileOutputStream(tempFile).use { fos ->
            val bb = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)

            // Magic ("GGUF" = 0x46554747)
            bb.putInt(GgufParser.GGUF_MAGIC_LE)
            // Version (3)
            bb.putInt(3)
            // Tensor count (28)
            bb.putLong(28L)
            // Metadata KV count (3)
            bb.putLong(3L)

            // KV 1: general.architecture (string = "llama")
            val key1 = "general.architecture"
            bb.putLong(key1.length.toLong())
            bb.put(key1.toByteArray(Charsets.UTF_8))
            bb.putInt(GgufParser.TYPE_STRING)
            val val1 = "llama"
            bb.putLong(val1.length.toLong())
            bb.put(val1.toByteArray(Charsets.UTF_8))

            // KV 2: llama.context_length (uint32 = 2048)
            val key2 = "llama.context_length"
            bb.putLong(key2.length.toLong())
            bb.put(key2.toByteArray(Charsets.UTF_8))
            bb.putInt(GgufParser.TYPE_UINT32)
            bb.putInt(2048)

            // KV 3: general.file_type (uint32 = 15 -> Q4_K_M)
            val key3 = "general.file_type"
            bb.putLong(key3.length.toLong())
            bb.put(key3.toByteArray(Charsets.UTF_8))
            bb.putInt(GgufParser.TYPE_UINT32)
            bb.putInt(15)

            fos.write(bb.array(), 0, bb.position())
        }

        val result = GgufParser.parseHeader(tempFile)
        assertTrue(result.isSuccess)

        val header = result.getOrNull()
        assertNotNull(header)
        assertEquals("GGUF", header!!.magic)
        assertEquals(3, header.version)
        assertEquals(28L, header.tensorCount)
        assertEquals(3L, header.metadataKvCount)
        assertEquals("llama", header.architecture)
        assertEquals(2048, header.contextLength)
        assertEquals(15, header.fileType)
    }

    @Test
    fun testRejectsInvalidMagicBytes() {
        val tempFile = File.createTempFile("invalid_magic", ".gguf").apply { deleteOnExit() }
        FileOutputStream(tempFile).use { fos ->
            val bb = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(0x12345678) // Not GGUF
            bb.putInt(3)
            bb.putLong(10L)
            bb.putLong(1L)
            fos.write(bb.array(), 0, bb.position())
        }

        val result = GgufParser.parseHeader(tempFile)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Invalid GGUF magic") == true)
    }

    @Test
    fun testRejectsTooSmallFile() {
        val tempFile = File.createTempFile("tiny", ".gguf").apply { deleteOnExit() }
        FileOutputStream(tempFile).use { fos ->
            fos.write(ByteArray(10)) // < 24 bytes
        }

        val result = GgufParser.parseHeader(tempFile)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("too small") == true)
    }

    @Test
    fun testRealQwen25GgufHeaderIfPresent() {
        val realModelFile = File("C:/Android/downloads/qwen2.5-0.5b-instruct-q4_k_m.gguf")
        if (realModelFile.exists()) {
            val result = GgufParser.parseHeader(realModelFile)
            assertTrue(result.isSuccess)
            val header = result.getOrNull()
            assertNotNull(header)
            assertEquals("GGUF", header!!.magic)
            assertEquals(3, header.version)
            assertEquals("qwen2", header.architecture)
            assertNotNull(header.contextLength)
            assertTrue(header.contextLength!! > 0)
        }
    }
}
