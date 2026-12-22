package com.example.qwenchat.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceResourcesTest {
    private val modelBytes = 1_000L
    private val osReserve = 512L * 1024 * 1024

    private fun resources(
        totalRamBytes: Long = requiredRam(modelBytes),
        freeStorageBytes: Long = requiredStorage(modelBytes),
    ) = DeviceResources(
        totalRamBytes = totalRamBytes,
        availRamBytes = totalRamBytes,
        freeStorageBytes = freeStorageBytes,
        cpuCores = 8,
        abis = listOf("arm64-v8a"),
    )

    @Test
    fun fitsWhenRamAndStorageMeetRequirements() {
        val result = fitsDevice(modelBytes, resources())

        assertTrue(result.fits)
        assertEquals(null, result.reason)
    }

    @Test
    fun rejectsTooLittleRam() {
        val result = fitsDevice(modelBytes, resources(totalRamBytes = requiredRam(modelBytes) - 1))

        assertFalse(result.fits)
        assertTrue(result.reason!!.contains("RAM"))
    }

    @Test
    fun rejectsTooLittleStorage() {
        val result = fitsDevice(
            modelBytes,
            resources(freeStorageBytes = requiredStorage(modelBytes) - 1),
        )

        assertFalse(result.fits)
        assertTrue(result.reason!!.contains("storage"))
    }

    @Test
    fun acceptsExactResourceBoundaries() {
        val result = fitsDevice(
            modelBytes,
            resources(
                totalRamBytes = requiredRam(modelBytes),
                freeStorageBytes = requiredStorage(modelBytes),
            ),
        )

        assertTrue(result.fits)
    }

    private fun requiredStorage(bytes: Long): Long = bytes + (bytes + 9) / 10

    private fun requiredRam(bytes: Long): Long = bytes + (bytes * 3 + 9) / 10 + osReserve
}
