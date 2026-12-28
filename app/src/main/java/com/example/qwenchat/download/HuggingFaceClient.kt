package com.example.qwenchat.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One downloadable GGUF file in a Hugging Face model repo. */
data class HfModelFile(
    val repo: String,
    val fileName: String,
    val sizeBytes: Long,
    /** SHA-256 hex digest from the file's `lfs.oid`, or null if not an LFS file. */
    val sha256: String?,
    val downloadUrl: String,
)

/**
 * Lists Qwen GGUF files from Hugging Face using the public, unauthenticated
 * API. No token or Authorization header is ever sent.
 *
 * Only official Qwen organisation repos named `Qwen/<name>-GGUF` are listed.
 */
object HuggingFaceClient {
    private const val BASE = "https://huggingface.co"
    const val ORG = "Qwen"
    const val MODELS_URL = "https://huggingface.co/api/models?author=$ORG&search=GGUF"
    private const val TIMEOUT_MS = 15_000

    /** Official Qwen GGUF repo ids, e.g. `Qwen/Qwen3-0.6B-GGUF`. */
    private val OFFICIAL_REPO = Regex("^Qwen/[A-Za-z0-9._-]+-GGUF$")

    fun isOfficialGgufRepo(repo: String): Boolean = OFFICIAL_REPO.matches(repo)

    fun treeUrl(repo: String): String = "https://huggingface.co/api/models/$repo/tree/main"

    fun downloadUrl(repo: String, path: String): String {
        val encoded = path.split('/').joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        return "$BASE/$repo/resolve/main/$encoded"
    }

    /** Fetches all official Qwen GGUF repos and the GGUF files in each. */
    suspend fun listQwenGgufFiles(): List<HfModelFile> = withContext(Dispatchers.IO) {
        parseModelRepos(httpGet(MODELS_URL)).flatMap { repo ->
            parseTree(repo, httpGet(treeUrl(repo)))
        }
    }

    /** Fetches the GGUF files in one official Qwen repo. */
    suspend fun listFiles(repo: String): List<HfModelFile> = withContext(Dispatchers.IO) {
        require(isOfficialGgufRepo(repo)) { "Not an official Qwen GGUF repo: $repo" }
        parseTree(repo, httpGet(treeUrl(repo)))
    }

    /**
     * Parses the `/api/models` response and returns the repo ids that are
     * official Qwen GGUF repos. Pure: no network.
     */
    fun parseModelRepos(json: String): List<String> {
        val root = MiniJson.parse(json) as? List<*> ?: return emptyList()
        return root.mapNotNull { (it as? Map<*, *>)?.get("id") as? String }
            .filter { isOfficialGgufRepo(it) }
            .distinct()
    }

    /**
     * Parses the `/api/models/<repo>/tree/main` response and keeps only
     * `*.gguf` files. Pure: no network.
     */
    fun parseTree(repo: String, json: String): List<HfModelFile> {
        val root = MiniJson.parse(json) as? List<*> ?: return emptyList()
        return root.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            if (obj["type"] != "file") return@mapNotNull null
            val path = obj["path"] as? String ?: return@mapNotNull null
            if (!path.endsWith(".gguf", ignoreCase = true)) return@mapNotNull null
            val lfs = obj["lfs"] as? Map<*, *>
            val size = ((lfs?.get("size") ?: obj["size"]) as? Number)?.toLong()
                ?: return@mapNotNull null
            val sha = (lfs?.get("oid") as? String)?.let { DownloadChecks.normalizeSha256(it) }
            HfModelFile(
                repo = repo,
                fileName = path,
                sizeBytes = size,
                sha256 = sha,
                downloadUrl = downloadUrl(repo, path),
            )
        }
    }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            // Deliberately no Authorization header: public endpoints only.
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $code for $url")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Minimal JSON reader for the small Hugging Face API responses. Returns
 * Map / List / String / Long / Double / Boolean / null. Kept local so the
 * parsing is testable on the JVM without org.json (stubbed in unit tests)
 * or a new dependency.
 */
internal object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        val v = p.value()
        p.skipWs()
        if (p.i != text.length) throw IllegalArgumentException("Trailing data at ${p.i}")
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            if (i >= s.length) throw IllegalArgumentException("Unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) num()
                else throw IllegalArgumentException("Unexpected '$c' at $i")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("Bad literal at $i")
            i += word.length
            return v
        }

        private fun expect(c: Char) {
            if (i >= s.length || s[i] != c) throw IllegalArgumentException("Expected '$c' at $i")
            i++
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val m = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                skipWs()
                val k = str()
                skipWs()
                expect(':')
                skipWs()
                m[k] = value()
                skipWs()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect('}')
                return m
            }
        }

        private fun arr(): List<Any?> {
            expect('[')
            val l = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                skipWs()
                l.add(value())
                skipWs()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect(']')
                return l
            }
        }

        private fun str(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw IllegalArgumentException("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) throw IllegalArgumentException("Bad escape")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("Bad \\u escape")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("Bad escape '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDouble()
        }
    }
}
