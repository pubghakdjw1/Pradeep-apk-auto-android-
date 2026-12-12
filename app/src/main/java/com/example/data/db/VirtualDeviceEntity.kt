package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.VirtualAppCatalog

@Entity(tableName = "virtual_devices")
data class VirtualDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val androidVersionApi: Int = 35,
    val deviceModel: String = "Galaxy S25 Ultra",
    val deviceModelCode: String = "SM-S938B",
    val manufacturer: String = "Samsung",
    val osSkinName: String = "One UI 7",
    val socChipset: String = "Snapdragon 8 Elite",
    val gpuVendor: String = "Qualcomm",
    val gpuRenderer: String = "Adreno (TM) 830",
    val buildNumber: String = "AP3A.241105.008",
    // Storage customization (in GB total, plus MB partition quotas)
    val storageQuotaGb: Int = 64,
    val systemPartitionMb: Int = 4096,
    val appsPartitionMb: Int = 16384,
    val mediaPartitionMb: Int = 32768,
    val cachePartitionMb: Int = 4096,
    // Hardware customization
    val ramGb: Int = 12,
    val zramEnabled: Boolean = true,
    val cpuCores: Int = 8,
    val cpuProfileKey: String = "BALANCED",
    val resolutionKey: String = "QHD_1440",
    val dpiScale: Int = 450,
    val batteryLevel: Int = 88,
    val isCharging: Boolean = false,
    val thermalTempC: Float = 32.5f,
    // Appearance & Launcher customization
    val wallpaperKey: String = "CYBER_AURORA",
    val customWallpaperUri: String? = null,
    val accentColorKey: String = "CYAN",
    val iconShapeKey: String = "SQUIRCLE",
    val gridColumns: Int = 4,
    val navStyleKey: String = "GESTURE",
    val animationScale: Float = 1.0f,
    val showFpsHud: Boolean = true,
    // Developer & OS flags
    val virtualRootEnabled: Boolean = true,
    val usbDebuggingEnabled: Boolean = true,
    val forceDarkMode: Boolean = true,
    val lockScreenEnabled: Boolean = false,
    val virtualPin: String = "",
    val brightnessPercent: Int = 92,
    val browserSpoofEnabled: Boolean = true,
    val smoothnessModeKey: String = "AUTO",
    val installedPackagesCsv: String = VirtualAppCatalog.defaultInstalledPackagesCsv,
    // Pre-default editable Identity & Auto-Fill Persona
    val personaFirstName: String = "Aarav",
    val personaLastName: String = "Sharma",
    val personaUsername: String = "aarav_sharma91",
    val personaEmail: String = "aarav.sharma91@gmail.com",
    val personaPhone: String = "9876543210",
    val personaAddress: String = "42, MG Road, Indiranagar",
    val personaCity: String = "Bengaluru",
    val personaState: String = "Karnataka",
    val personaPinCode: String = "560038",
    val personaCountry: String = "India",
    val personaDob: String = "1999-06-14",
    val personaGender: String = "Male",
    val personaPassword: String = "Aar#8421!",
    // Per-VM Dedicated VPN / Proxy IP Routing
    val vpnEnabled: Boolean = false,
    val vpnProtocol: String = "HTTP",
    val vpnHost: String = "",
    val vpnPort: Int = 0,
    val vpnUsername: String = "",
    val vpnPassword: String = "",
    val vpnExitIp: String = "",
    val vpnExitCountry: String = "",
    val vpnLatencyMs: Int = 0,
    val vpnStatusLabel: String = "Direct",
    // Google Play Services (GMS Core) & Play Store Versioning
    val gmsEnabled: Boolean = true,
    val gmsVersionName: String = "25.08.33",
    val gmsVersionCode: Long = 250833038L,
    val playStoreVersion: String = "45.1.12-31",
    val gsfId: String = "3A9F82C1D4E07B12",
    val lastBootedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
) {
    val installedPackages: List<String>
        get() {
            val base = installedPackagesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val required = listOf("com.android.vending", "com.google.android.gms")
            val missing = required.filterNot { it in base }
            return if (missing.isEmpty()) base else missing + base
        }

    val totalQuotaMb: Long
        get() = storageQuotaGb.toLong() * 1024L

    val personaFullName: String
        get() = "$personaFirstName $personaLastName".trim()

    val hasActiveVpnRoute: Boolean
        get() = vpnEnabled && vpnHost.isNotBlank() && vpnPort in 1..65535
}
