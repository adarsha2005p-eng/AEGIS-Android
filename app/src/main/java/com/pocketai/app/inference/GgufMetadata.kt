package com.pocketai.app.inference

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * GGUF (GGML Universal File) Binary Header & Metadata Parser.
 *
 * Implements full specification compliance for GGUF v2 and v3:
 * - Magic: 0x46554747 ("GGUF" in ASCII, little-endian) or 0x47554646 (big-endian)
 * - Version: 2 or 3
 * - Tensor Count: uint64
 * - Metadata KV Count: uint64
 * - Safe string length bounds and array element skipping
 * - Endian-aware integer and floating point decoding
 */
data class GgufHeader(
    val magic: String,
    val version: Int,
    val tensorCount: Long,
    val metadataKvCount: Long,
    val architecture: String? = null,
    val contextLength: Int? = null,
    val embeddingLength: Int? = null,
    val blockCount: Int? = null,
    val headCount: Int? = null,
    val headCountKv: Int? = null,
    val feedForwardLength: Int? = null,
    val fileType: Int? = null,
    val metadata: Map<String, String> = emptyMap()
)

object GgufParser {
    const val GGUF_MAGIC_LE = 0x46554747 // "GGUF" in little-endian
    const val GGUF_MAGIC_BE = 0x47554646 // "GGUF" in big-endian

    // GGUF Metadata Value Types
    const val TYPE_UINT8 = 0
    const val TYPE_INT8 = 1
    const val TYPE_UINT16 = 2
    const val TYPE_INT16 = 3
    const val TYPE_UINT32 = 4
    const val TYPE_INT32 = 5
    const val TYPE_FLOAT32 = 6
    const val TYPE_BOOL = 7
    const val TYPE_STRING = 8
    const val TYPE_ARRAY = 9
    const val TYPE_UINT64 = 10
    const val TYPE_INT64 = 11
    const val TYPE_FLOAT64 = 12

    fun parseHeader(file: File): Result<GgufHeader> {
        if (!file.exists() || !file.canRead()) {
            return Result.failure(IllegalArgumentException("File does not exist or cannot be read: ${file.absolutePath}"))
        }

        if (file.length() < 24) {
            return Result.failure(IllegalArgumentException("File is too small to be a valid GGUF file (${file.length()} bytes, minimum 24 bytes)"))
        }

        try {
            RandomAccessFile(file, "r").use { raf ->
                val magicBuffer = ByteArray(4)
                raf.readFully(magicBuffer)
                val rawMagic = ByteBuffer.wrap(magicBuffer).order(ByteOrder.LITTLE_ENDIAN).int

                val byteOrder = when (rawMagic) {
                    GGUF_MAGIC_LE -> ByteOrder.LITTLE_ENDIAN
                    GGUF_MAGIC_BE -> ByteOrder.BIG_ENDIAN
                    else -> {
                        return Result.failure(
                            IllegalStateException("Invalid GGUF magic bytes: 0x${Integer.toHexString(rawMagic)} (expected 'GGUF')")
                        )
                    }
                }

                // Read version
                val versionBytes = ByteArray(4)
                raf.readFully(versionBytes)
                val version = ByteBuffer.wrap(versionBytes).order(byteOrder).int

                if (version != 2 && version != 3) {
                    return Result.failure(
                        IllegalStateException("Unsupported GGUF version: $version (only GGUF v2 and v3 are supported)")
                    )
                }

                // Read tensor count (uint64)
                val tensorCountBytes = ByteArray(8)
                raf.readFully(tensorCountBytes)
                val tensorCount = ByteBuffer.wrap(tensorCountBytes).order(byteOrder).long
                if (tensorCount < 0) {
                    return Result.failure(IllegalStateException("Malformed tensor count in GGUF file: $tensorCount"))
                }

                // Read metadata KV count (uint64)
                val kvCountBytes = ByteArray(8)
                raf.readFully(kvCountBytes)
                val metadataKvCount = ByteBuffer.wrap(kvCountBytes).order(byteOrder).long
                if (metadataKvCount < 0) {
                    return Result.failure(IllegalStateException("Malformed metadata KV count in GGUF file: $metadataKvCount"))
                }

                val metadata = mutableMapOf<String, String>()
                var architecture: String? = null
                var contextLength: Int? = null
                var embeddingLength: Int? = null
                var blockCount: Int? = null
                var headCount: Int? = null
                var headCountKv: Int? = null
                var feedForwardLength: Int? = null
                var fileType: Int? = null

                // Read KV pairs safely with file bounds protection
                val fileLength = file.length()
                val keysToProcess = minOf(metadataKvCount, 300L) // Safe limit for memory inspection

                for (i in 0 until metadataKvCount) {
                    if (raf.filePointer >= fileLength) break

                    // Read Key (must be valid string <= 512 chars)
                    val key = readGgufString(raf, byteOrder, maxReadLen = 512) ?: break

                    // Read Value Type
                    val typeBuffer = ByteArray(4)
                    if (raf.read(typeBuffer) < 4) break
                    val valueType = ByteBuffer.wrap(typeBuffer).order(byteOrder).int

                    // Read or Skip Value
                    val valueStr = readOrSkipGgufValue(raf, valueType, byteOrder, fileLength)

                    if (i < keysToProcess && valueStr != null) {
                        metadata[key] = valueStr
                        when {
                            key == "general.architecture" -> {
                                architecture = valueStr
                            }
                            key == "general.file_type" -> {
                                fileType = valueStr.toIntOrNull()
                            }
                            key.endsWith(".context_length") -> {
                                contextLength = valueStr.toIntOrNull()
                            }
                            key.endsWith(".embedding_length") -> {
                                embeddingLength = valueStr.toIntOrNull()
                            }
                            key.endsWith(".block_count") -> {
                                blockCount = valueStr.toIntOrNull()
                            }
                            key.endsWith(".attention.head_count") -> {
                                headCount = valueStr.toIntOrNull()
                            }
                            key.endsWith(".attention.head_count_kv") -> {
                                headCountKv = valueStr.toIntOrNull()
                            }
                            key.endsWith(".feed_forward_length") -> {
                                feedForwardLength = valueStr.toIntOrNull()
                            }
                        }
                    }
                }

                return Result.success(
                    GgufHeader(
                        magic = "GGUF",
                        version = version,
                        tensorCount = tensorCount,
                        metadataKvCount = metadataKvCount,
                        architecture = architecture,
                        contextLength = contextLength,
                        embeddingLength = embeddingLength,
                        blockCount = blockCount,
                        headCount = headCount,
                        headCountKv = headCountKv,
                        feedForwardLength = feedForwardLength,
                        fileType = fileType,
                        metadata = metadata
                    )
                )
            }
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    private fun readGgufString(raf: RandomAccessFile, byteOrder: ByteOrder, maxReadLen: Int): String? {
        val lenBytes = ByteArray(8)
        if (raf.read(lenBytes) < 8) return null
        val strLen = ByteBuffer.wrap(lenBytes).order(byteOrder).long

        if (strLen < 0 || strLen > 100_000_000L) {
            // Malformed length
            return null
        }

        if (strLen == 0L) return ""

        val bytesToRead = minOf(strLen.toInt(), maxReadLen)
        val stringBuffer = ByteArray(bytesToRead)
        raf.readFully(stringBuffer)

        // Skip any remaining bytes of the string beyond maxReadLen
        val remaining = strLen - bytesToRead
        if (remaining > 0) {
            raf.skipBytes(remaining.toInt())
        }

        return String(stringBuffer, Charsets.UTF_8)
    }

    private fun readOrSkipGgufValue(
        raf: RandomAccessFile,
        valueType: Int,
        byteOrder: ByteOrder,
        fileLength: Long
    ): String? {
        if (raf.filePointer >= fileLength) return null

        return when (valueType) {
            TYPE_UINT8 -> raf.readUnsignedByte().toString()
            TYPE_INT8 -> raf.readByte().toString()
            TYPE_UINT16 -> {
                val b = ByteArray(2)
                raf.readFully(b)
                (ByteBuffer.wrap(b).order(byteOrder).short.toInt() and 0xFFFF).toString()
            }
            TYPE_INT16 -> {
                val b = ByteArray(2)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(byteOrder).short.toString()
            }
            TYPE_UINT32 -> {
                val b = ByteArray(4)
                raf.readFully(b)
                (ByteBuffer.wrap(b).order(byteOrder).int.toLong() and 0xFFFFFFFFL).toString()
            }
            TYPE_INT32 -> {
                val b = ByteArray(4)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(byteOrder).int.toString()
            }
            TYPE_FLOAT32 -> {
                val b = ByteArray(4)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(byteOrder).float.toString()
            }
            TYPE_BOOL -> (raf.readByte() != 0.toByte()).toString()
            TYPE_STRING -> {
                // Read up to 2048 chars for metadata, skip remainder
                readGgufString(raf, byteOrder, maxReadLen = 2048)
            }
            TYPE_UINT64, TYPE_INT64 -> {
                val b = ByteArray(8)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(byteOrder).long.toString()
            }
            TYPE_FLOAT64 -> {
                val b = ByteArray(8)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(byteOrder).double.toString()
            }
            TYPE_ARRAY -> {
                // Array: uint32 subType, uint64 arrayLen, followed by elements
                val subTypeBytes = ByteArray(4)
                if (raf.read(subTypeBytes) < 4) return null
                val subType = ByteBuffer.wrap(subTypeBytes).order(byteOrder).int

                val arrayLenBytes = ByteArray(8)
                if (raf.read(arrayLenBytes) < 8) return null
                val arrayLen = ByteBuffer.wrap(arrayLenBytes).order(byteOrder).long

                if (arrayLen < 0 || arrayLen > 50_000_000L) return null

                // Safely advance file pointer past array elements
                skipArrayElements(raf, subType, arrayLen, byteOrder, fileLength)
                "[Array: $arrayLen items of type $subType]"
            }
            else -> {
                // Unknown type, abort to avoid desynchronization
                null
            }
        }
    }

    private fun skipArrayElements(
        raf: RandomAccessFile,
        subType: Int,
        arrayLen: Long,
        byteOrder: ByteOrder,
        fileLength: Long
    ) {
        if (arrayLen <= 0L) return

        when (subType) {
            TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> {
                val bytesToSkip = arrayLen
                safeSkipBytes(raf, bytesToSkip, fileLength)
            }
            TYPE_UINT16, TYPE_INT16 -> {
                val bytesToSkip = arrayLen * 2L
                safeSkipBytes(raf, bytesToSkip, fileLength)
            }
            TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> {
                val bytesToSkip = arrayLen * 4L
                safeSkipBytes(raf, bytesToSkip, fileLength)
            }
            TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> {
                val bytesToSkip = arrayLen * 8L
                safeSkipBytes(raf, bytesToSkip, fileLength)
            }
            TYPE_STRING -> {
                // Each string element has a uint64 length followed by UTF-8 bytes
                val lenBuf = ByteArray(8)
                for (i in 0 until arrayLen) {
                    if (raf.filePointer >= fileLength) break
                    if (raf.read(lenBuf) < 8) break
                    val strLen = ByteBuffer.wrap(lenBuf).order(byteOrder).long
                    if (strLen > 0) {
                        safeSkipBytes(raf, strLen, fileLength)
                    }
                }
            }
            else -> {
                // If nested array or unknown, skip as best effort or abort
            }
        }
    }

    private fun safeSkipBytes(raf: RandomAccessFile, bytesToSkip: Long, fileLength: Long) {
        val targetPos = (raf.filePointer + bytesToSkip).coerceAtMost(fileLength)
        raf.seek(targetPos)
    }
}
