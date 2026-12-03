package com.example.qwenchat.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class ModelDownloaderTest {
    private val emptySha = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test
    fun allowsOnlyHttpsUrls() {
        assertTrue(DownloadChecks.isAllowedUrl(ModelDownloader.MODEL_URL))
        assertTrue(DownloadChecks.isAllowedUrl("HTTPS://huggingface.co/x.gguf"))
        assertFalse(DownloadChecks.isAllowedUrl("http://huggingface.co/x.gguf"))
        assertFalse(DownloadChecks.isAllowedUrl("file:///sdcard/x.gguf"))
        assertFalse(DownloadChecks.isAllowedUrl("ftp://example.org/x.gguf"))
        assertFalse(DownloadChecks.isAllowedUrl("https://"))
        assertFalse(DownloadChecks.isAllowedUrl("not a url"))
        assertFalse(DownloadChecks.isAllowedUrl(""))
    }

    @Test
    fun toHexMatchesKnownDigest() {
        val digest = MessageDigest.getInstance("SHA-256").digest(ByteArray(0))
        assertEquals(emptySha, DownloadChecks.toHex(digest))
    }

    @Test
    fun normalizesLfsOid() {
        assertEquals(emptySha, DownloadChecks.normalizeSha256("sha256:$emptySha"))
        assertEquals(emptySha, DownloadChecks.normalizeSha256(" ${emptySha.uppercase()} "))
        assertNull(DownloadChecks.normalizeSha256("abc"))
        assertNull(DownloadChecks.normalizeSha256("z".repeat(64)))
    }

    @Test
    fun hashMatchesComparesDigests() {
        assertTrue(DownloadChecks.hashMatches(null, emptySha))
        assertTrue(DownloadChecks.hashMatches(emptySha, emptySha))
        assertTrue(DownloadChecks.hashMatches("sha256:${emptySha.uppercase()}", emptySha))
        assertFalse(DownloadChecks.hashMatches("0".repeat(64), emptySha))
        assertFalse(DownloadChecks.hashMatches("garbage", emptySha))
    }

    @Test
    fun freeSpaceCheckIncludesMargin() {
        val margin = DownloadChecks.FREE_SPACE_MARGIN_BYTES
        assertTrue(DownloadChecks.hasEnoughSpace(1000, 1000 + margin))
        assertFalse(DownloadChecks.hasEnoughSpace(1000, 999 + margin))
        assertTrue(DownloadChecks.hasEnoughSpace(0, 0))
    }
}
