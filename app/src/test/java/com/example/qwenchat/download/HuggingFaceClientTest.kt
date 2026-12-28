package com.example.qwenchat.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceClientTest {
    private val repo = "Qwen/Qwen3-0.6B-GGUF"

    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource(name)) { "missing fixture $name" }
            .readText()

    @Test
    fun treeDropsNonGgufFiles() {
        val files = HuggingFaceClient.parseTree(repo, fixture("hf_tree_qwen.json"))
        assertEquals(listOf("Qwen3-0.6B-Q8_0.gguf"), files.map { it.fileName })
        assertTrue(files.all { it.fileName.endsWith(".gguf") })
    }

    @Test
    fun treeParsesSizeAndSha256() {
        val file = HuggingFaceClient.parseTree(repo, fixture("hf_tree_qwen.json")).single()
        assertEquals(repo, file.repo)
        assertEquals(639446688L, file.sizeBytes)
        assertEquals(
            "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031",
            file.sha256,
        )
    }

    @Test
    fun treeBuildsResolveMainDownloadUrl() {
        val file = HuggingFaceClient.parseTree(repo, fixture("hf_tree_qwen.json")).single()
        assertEquals(
            "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf",
            file.downloadUrl,
        )
        assertTrue(DownloadChecks.isAllowedUrl(file.downloadUrl))
    }

    @Test
    fun ggufWithoutLfsHasNullSha() {
        val json = """[{"type":"file","oid":"abc","size":12,"path":"tiny.gguf"},
            {"type":"directory","oid":"def","size":0,"path":"sub.gguf"}]"""
        val file = HuggingFaceClient.parseTree(repo, json).single()
        assertEquals(12L, file.sizeBytes)
        assertNull(file.sha256)
    }

    @Test
    fun modelsKeepsOfficialQwenGgufRepos() {
        val repos = HuggingFaceClient.parseModelRepos(fixture("hf_models_qwen.json"))
        assertEquals(3, repos.size)
        assertTrue(repos.contains(repo))
        assertTrue(repos.all { it.startsWith("Qwen/") && it.endsWith("-GGUF") })
    }

    @Test
    fun modelsDropsNonOfficialRepos() {
        val json = """[{"id":"Qwen/Qwen3-4B-GGUF"},{"id":"unsloth/Qwen3-4B-GGUF"},
            {"id":"Qwen/Qwen3-4B"},{"id":"Qwen/../evil-GGUF/x"}]"""
        assertEquals(listOf("Qwen/Qwen3-4B-GGUF"), HuggingFaceClient.parseModelRepos(json))
        assertFalse(HuggingFaceClient.isOfficialGgufRepo("bartowski/Qwen3-GGUF"))
    }

    @Test
    fun miniJsonHandlesEscapesAndNumbers() {
        val v = MiniJson.parse("""{"a":"x\"yA","b":-1.5e2,"c":[true,false,null],"d":5000000000}""")
        val m = v as Map<*, *>
        assertEquals("x\"yA", m["a"])
        assertEquals(-150.0, m["b"])
        assertEquals(listOf(true, false, null), m["c"])
        assertEquals(5000000000L, m["d"])
    }
}
