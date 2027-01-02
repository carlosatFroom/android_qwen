package com.example.qwenchat.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A GGUF file in a Hugging Face model repo. */
data class HfModelFile(
    val repo: String,
    val path: String,
    val sizeBytes: Long,
    /** SHA-256 from the file's lfs.oid, if Hugging Face reports one. */
    val sha256: String?,
) {
    val fileName: String get() = path.substringAfterLast('/')
    val downloadUrl: String
        get() = "https://huggingface.co/$repo/resolve/main/" +
            path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
}

/**
 * Lists Qwen GGUF model files from Hugging Face. Networking only; the
 * downloaded models are used fully offline.
 */
object HuggingFaceClient {
    val DEFAULT_REPOS = listOf(
        "unsloth/Qwen3.5-2B-GGUF",
        "Qwen/Qwen3-0.6B-GGUF",
        "Qwen/Qwen3-1.7B-GGUF",
        "Qwen/Qwen3-4B-GGUF",
    )

    private const val TIMEOUT_MS = 15_000

    /** Throws [IOException] if the network is unavailable or Hugging Face fails. */
    suspend fun listGgufFiles(repos: List<String> = DEFAULT_REPOS): List<HfModelFile> =
        withContext(Dispatchers.IO) {
            repos.flatMap { repo -> parseTree(repo, fetchTree(repo)) }
                .sortedBy { it.sizeBytes }
        }

    private fun fetchTree(repo: String): String {
        val url = "https://huggingface.co/api/models/$repo/tree/main"
        require(DownloadChecks.isAllowedUrl(url))
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        try {
            val code = conn.responseCode
            if (code != 200) throw IOException("HTTP $code listing $repo")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseTree(repo: String, json: String): List<HfModelFile> {
        val arr = JSONArray(json)
        val files = mutableListOf<HfModelFile>()
        for (i in 0 until arr.length()) {
            val entry = arr.getJSONObject(i)
            if (entry.optString("type") != "file") continue
            val path = entry.optString("path")
            // Vision projectors (mmproj) are not chat models.
            if (!path.endsWith(".gguf", ignoreCase = true) || path.contains("mmproj", ignoreCase = true)) continue
            val lfs = entry.optJSONObject("lfs")
            val size = lfs?.optLong("size", -1L)?.takeIf { it >= 0 } ?: entry.optLong("size", 0L)
            val oid = lfs?.optString("oid")?.let { DownloadChecks.normalizeSha256(it) }
            files += HfModelFile(repo, path, size, oid)
        }
        return files
    }
}
