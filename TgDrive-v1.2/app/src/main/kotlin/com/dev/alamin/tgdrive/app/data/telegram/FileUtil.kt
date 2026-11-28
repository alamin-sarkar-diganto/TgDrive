package com.dev.alamin.tgdrive.app.data.telegram

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/** Telegram's per-file server limit. Anything bigger is split into chunks. */
const val TELEGRAM_MAX_FILE_BYTES: Long = 2L * 1024L * 1024L * 1024L

/** Chunk size for split uploads — safely under the 2 GB limit. */
const val CHUNK_BYTES: Long = 1_900_000_000L

object HashUtil {
    /** Streaming SHA-256, so a 2 GB file never has to sit in memory. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(1024 * 256)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

object ChunkUtil {
    /** Split [file] into <2 GB parts inside [dir]. Returns the part files in order. */
    fun split(file: File, dir: File): List<File> {
        dir.mkdirs()
        val parts = mutableListOf<File>()
        FileInputStream(file).use { input ->
            var index = 0
            var remaining = file.length()
            val buffer = ByteArray(1024 * 256)
            while (remaining > 0) {
                val part = File(dir, "${file.name}.part${index + 1}")
                FileOutputStream(part).use { output ->
                    var written = 0L
                    while (written < CHUNK_BYTES && remaining > 0) {
                        val toRead = minOf(
                            buffer.size.toLong(),
                            CHUNK_BYTES - written,
                            remaining
                        ).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        written += read
                        remaining -= read
                    }
                }
                parts.add(part)
                index++
            }
        }
        return parts
    }

    /** Join [parts] (in order) into [dest]. */
    fun join(parts: List<File>, dest: File) {
        FileOutputStream(dest).use { output ->
            val buffer = ByteArray(1024 * 256)
            for (part in parts) {
                FileInputStream(part).use { input ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
    }
}
