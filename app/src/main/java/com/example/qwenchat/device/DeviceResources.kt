package com.example.qwenchat.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs

data class DeviceResources(
    val totalRamBytes: Long,
    val availRamBytes: Long,
    val freeStorageBytes: Long,
    val cpuCores: Int,
    val abis: List<String>,
) {
    companion object {
        /** Reads the device values used when selecting a model. */
        fun from(context: Context): DeviceResources {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            val statFs = StatFs(context.filesDir.path)

            return DeviceResources(
                totalRamBytes = memoryInfo.totalMem,
                availRamBytes = memoryInfo.availMem,
                freeStorageBytes = statFs.availableBytes,
                cpuCores = Runtime.getRuntime().availableProcessors(),
                abis = Build.SUPPORTED_ABIS.toList(),
            )
        }
    }
}

data class FitResult(
    val fits: Boolean,
    val reason: String? = null,
)

private const val STORAGE_MARGIN_NUMERATOR = 11L
private const val STORAGE_MARGIN_DENOMINATOR = 10L
private const val RAM_MULTIPLIER_NUMERATOR = 13L
private const val RAM_MULTIPLIER_DENOMINATOR = 10L
private const val OS_RAM_RESERVE_BYTES = 512L * 1024 * 1024

/** Returns whether a model can fit, without querying Android or the filesystem. */
fun fitsDevice(modelFileBytes: Long, res: DeviceResources): FitResult {
    if (modelFileBytes < 0) {
        return FitResult(false, "Model size cannot be negative")
    }

    val requiredStorage = multipliedCeiling(
        modelFileBytes,
        STORAGE_MARGIN_NUMERATOR,
        STORAGE_MARGIN_DENOMINATOR,
    )
    if (res.freeStorageBytes < requiredStorage) {
        return FitResult(false, "Not enough free storage for the model and 10% margin")
    }

    val requiredRam = multipliedCeiling(
        modelFileBytes,
        RAM_MULTIPLIER_NUMERATOR,
        RAM_MULTIPLIER_DENOMINATOR,
    ).saturatingAdd(OS_RAM_RESERVE_BYTES)
    if (res.totalRamBytes < requiredRam) {
        return FitResult(false, "Not enough total RAM for the model and OS reserve")
    }

    return FitResult(true)
}

private fun multipliedCeiling(value: Long, numerator: Long, denominator: Long): Long {
    if (value == 0L) return 0L
    if (value > (Long.MAX_VALUE - (denominator - 1)) / numerator) return Long.MAX_VALUE
    return (value * numerator + denominator - 1) / denominator
}

private fun Long.saturatingAdd(other: Long): Long =
    if (this > Long.MAX_VALUE - other) Long.MAX_VALUE else this + other
