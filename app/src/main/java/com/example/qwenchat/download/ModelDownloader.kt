package com.example.qwenchat.download

import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class DownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0) bytesDownloaded.toFloat() / totalBytes else 0f
}

/**
 * Pure helpers for download validation. No Android dependencies, so they
 * can be unit-tested on the JVM.
 */
object DownloadChecks {
    /** Extra room kept free on the device beyond the file itself. */
    const val FREE_SPACE_MARGIN_BYTES: Long = 64L * 1024 * 1024

    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

    /** Only absolute https:// URLs with a host are allowed. */
    fun isAllowedUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty()
    }

    /**
     * Normalises an expected hash (e.g. a Hugging Face lfs.oid, optionally
     * prefixed with "sha256:") to lowercase hex. Returns null if it is not a
     * valid SHA-256 hex digest.
     */
    fun normalizeSha256(expected: String): String? {
        val hex = expected.trim().lowercase().removePrefix("sha256:")
        return if (SHA256_HEX.matches(hex)) hex else null
    }

    fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** True if no hash was expected, or the actual digest matches it. */
    fun hashMatches(expected: String?, actualHex: String): Boolean {
        if (expected == null) return true
        val normalized = normalizeSha256(expected) ?: return false
        return normalized == actualHex.lowercase()
    }

    /** True if [remainingBytes] fits into [availableBytes] with the safety margin. */
    fun hasEnoughSpace(remainingBytes: Long, availableBytes: Long): Boolean =
        remainingBytes <= 0 || remainingBytes + FREE_SPACE_MARGIN_BYTES <= availableBytes
}

object ModelDownloader {
    private const val TAG = "ModelDownloader"
    const val MODEL_URL =
        "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q8_0.gguf"
    const val MODEL_FILENAME = "Qwen3.5-2B-Q8_0.gguf"

    /**
     * Downloads [url] to [destDir]/[fileName]. Bytes are written to a
     * `<fileName>.part` file (resumed with an HTTP Range header if present),
     * hashed with SHA-256 while streaming, verified against [expectedSha256]
     * (e.g. the HF lfs.oid) if given, and atomically renamed on success.
     */
    suspend fun download(
        destDir: File,
        url: String = MODEL_URL,
        fileName: String = MODEL_FILENAME,
        expectedSha256: String? = null,
        onProgress: (DownloadProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        require(DownloadChecks.isAllowedUrl(url)) { "Only https:// URLs are allowed" }
        if (expectedSha256 != null) {
            require(DownloadChecks.normalizeSha256(expectedSha256) != null) {
                "Expected hash is not a valid SHA-256 digest"
            }
        }

        val destFile = File(destDir, fileName)
        val partFile = File(destDir, "$fileName.part")

        if (destFile.exists()) {
            Log.i(TAG, "Model already downloaded")
            return@withContext destFile
        }

        if (!destDir.exists()) destDir.mkdirs()

        var downloaded = if (partFile.exists()) partFile.length() else 0L

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        try {
            if (downloaded > 0) {
                conn.setRequestProperty("Range", "bytes=$downloaded-")
            }
            conn.connect()

            // Redirects must not downgrade to plain http.
            if (!DownloadChecks.isAllowedUrl(conn.url.toString())) {
                throw IOException("Redirected to a non-https URL")
            }

            val responseCode = conn.responseCode
            val totalBytes: Long

            if (responseCode == 206) {
                // Partial content - resume
                totalBytes = downloaded + conn.contentLengthLong
            } else if (responseCode == 200) {
                // Full content - start from beginning
                downloaded = 0
                totalBytes = conn.contentLengthLong
            } else {
                throw IOException("HTTP $responseCode: ${conn.responseMessage}")
            }

            val remaining = if (conn.contentLengthLong > 0) conn.contentLengthLong else 0L
            val available = StatFs(destDir.absolutePath).availableBytes
            if (!DownloadChecks.hasEnoughSpace(remaining, available)) {
                throw IOException(
                    "Not enough free storage: need ${remaining / (1024 * 1024)} MB, " +
                        "only ${available / (1024 * 1024)} MB available"
                )
            }

            Log.i(TAG, "Downloading: $downloaded / $totalBytes bytes")

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)

            RandomAccessFile(partFile, "rw").use { raf ->
                // Re-hash the bytes already on disk when resuming.
                if (downloaded > 0) {
                    raf.seek(0)
                    var left = downloaded
                    while (left > 0) {
                        val n = raf.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (n < 0) throw IOException("Partial file shorter than expected")
                        digest.update(buffer, 0, n)
                        left -= n
                    }
                }
                raf.setLength(downloaded)
                raf.seek(downloaded)

                conn.inputStream.use { input ->
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        raf.write(buffer, 0, bytesRead)
                        digest.update(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        onProgress(DownloadProgress(downloaded, totalBytes))
                    }
                }
            }

            if (totalBytes > 0 && downloaded != totalBytes) {
                throw IOException("Download incomplete: $downloaded / $totalBytes bytes")
            }

            val actualHash = DownloadChecks.toHex(digest.digest())
            if (!DownloadChecks.hashMatches(expectedSha256, actualHash)) {
                partFile.delete()
                throw IOException("SHA-256 mismatch: got $actualHash")
            }

            Files.move(
                partFile.toPath(),
                destFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
            )
            Log.i(TAG, "Download complete: ${destFile.absolutePath} (sha256=$actualHash)")
            destFile
        } finally {
            conn.disconnect()
        }
    }
}
