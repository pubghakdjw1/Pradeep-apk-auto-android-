package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.model.SmoothnessMode

data class HostHardwareInfo(
    val hostModel: String,
    val hostAndroidVersion: String,
    val hostApiLevel: Int,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeStorageGb: Float,
    val totalStorageGb: Float,
    val primaryAbi: String,
    val recommendedSmoothness: SmoothnessMode,
    val isLowRamDevice: Boolean
)

object HostSystemProbe {
    fun readHostInfo(context: Context): HostHardwareInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamMb = if (memInfo.totalMem > 0) memInfo.totalMem / (1024L * 1024L) else 4096L
        val availRamMb = if (memInfo.availMem > 0) memInfo.availMem / (1024L * 1024L) else 2048L
        val isLowRam = (activityManager?.isLowRamDevice == true) || totalRamMb <= 3072L

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = (statFs.blockCountLong * statFs.blockSizeLong) / (1024f * 1024f * 1024f)
        val freeStorageGb = (statFs.availableBlocksLong * statFs.blockSizeLong) / (1024f * 1024f * 1024f)

        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

        val recommended = when {
            isLowRam || cpuCores <= 4 -> SmoothnessMode.ECO_LITE
            totalRamMb >= 7500L && cpuCores >= 8 -> SmoothnessMode.TURBO_ULTRA
            else -> SmoothnessMode.BALANCED_60
        }

        return HostHardwareInfo(
            hostModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            hostAndroidVersion = Build.VERSION.RELEASE ?: "14",
            hostApiLevel = Build.VERSION.SDK_INT,
            cpuCores = cpuCores,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            freeStorageGb = freeStorageGb,
            totalStorageGb = totalStorageGb,
            primaryAbi = primaryAbi,
            recommendedSmoothness = recommended,
            isLowRamDevice = isLowRam
        )
    }
}
