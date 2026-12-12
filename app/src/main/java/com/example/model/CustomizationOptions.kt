package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AmberWarm
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.VioletAccent

enum class VirtualAndroidVersion(
    val versionNumber: String,
    val label: String,
    val apiLevel: Int,
    val codename: String,
    val buildPrefix: String
) {
    ANDROID_5("5.1.1", "Android 5", 22, "Lollipop", "LMY47V"),
    ANDROID_6("6.0.1", "Android 6", 23, "Marshmallow", "MMB29M"),
    ANDROID_7("7.1.2", "Android 7", 25, "Nougat", "N2G47H"),
    ANDROID_8("8.1.0", "Android 8", 27, "Oreo", "OPM1.171019"),
    ANDROID_9("9", "Android 9", 28, "Pie", "PQ3A.190801"),
    ANDROID_10("10", "Android 10", 29, "Quince Tart", "QP1A.190711"),
    ANDROID_11("11", "Android 11", 30, "Red Velvet Cake", "RP1A.200720"),
    ANDROID_12("12", "Android 12", 31, "Snow Cone", "SP2A.220505"),
    ANDROID_13("13", "Android 13", 33, "Tiramisu", "TQ3A.230901"),
    ANDROID_14("14", "Android 14", 34, "Upside Down Cake", "UP1A.231105"),
    ANDROID_15("15", "Android 15", 35, "Vanilla Ice Cream", "AP3A.241105"),
    ANDROID_16("16", "Android 16", 36, "Baklava", "BP1A.250505");

    companion object {
        fun fromApi(api: Int): VirtualAndroidVersion =
            entries.find { it.apiLevel == api } ?: ANDROID_15
    }
}

enum class GmsVersionPreset(
    val key: String,
    val versionName: String,
    val versionCode: Long,
    val releaseYear: String,
    val label: String,
    val playStoreVersion: String,
    val supportedApiRange: String
) {
    GMS_26_06(
        key = "GMS_26_06",
        versionName = "26.06.34",
        versionCode = 260634038L,
        releaseYear = "2026 (Latest)",
        label = "GMS 26.06 · 2026 Latest (Android 15–16)",
        playStoreVersion = "49.4.21-31",
        supportedApiRange = "Android 15–16"
    ),
    GMS_25_08(
        key = "GMS_25_08",
        versionName = "25.08.33",
        versionCode = 250833038L,
        releaseYear = "2025",
        label = "GMS 25.08 · 2025 Release (Android 14–15)",
        playStoreVersion = "45.1.12-31",
        supportedApiRange = "Android 14–15"
    ),
    GMS_24_45(
        key = "GMS_24_45",
        versionName = "24.45.32",
        versionCode = 244532038L,
        releaseYear = "2024",
        label = "GMS 24.45 · 2024 Release (Android 12–14)",
        playStoreVersion = "43.6.20-29",
        supportedApiRange = "Android 12–14"
    ),
    GMS_23_48(
        key = "GMS_23_48",
        versionName = "23.48.16",
        versionCode = 234816037L,
        releaseYear = "2023",
        label = "GMS 23.48 · 2023 Release (Android 10–13)",
        playStoreVersion = "38.9.18-29",
        supportedApiRange = "Android 10–13"
    ),
    GMS_22_46(
        key = "GMS_22_46",
        versionName = "22.46.17",
        versionCode = 224617029L,
        releaseYear = "2022",
        label = "GMS 22.46 · 2022 Release (Android 8–11)",
        playStoreVersion = "33.5.14-21",
        supportedApiRange = "Android 8–11"
    ),
    GMS_21_48(
        key = "GMS_21_48",
        versionName = "21.48.15",
        versionCode = 214815021L,
        releaseYear = "2021",
        label = "GMS 21.48 · 2021 Release (Android 7–9)",
        playStoreVersion = "28.4.12-21",
        supportedApiRange = "Android 7–9"
    ),
    GMS_20_47(
        key = "GMS_20_47",
        versionName = "20.47.14",
        versionCode = 204714019L,
        releaseYear = "2020",
        label = "GMS 20.47 · 2020 Release (Android 6–8)",
        playStoreVersion = "23.1.19-16",
        supportedApiRange = "Android 6–8"
    ),
    GMS_19_8(
        key = "GMS_19_8",
        versionName = "19.8.31",
        versionCode = 19831019L,
        releaseYear = "2019",
        label = "GMS 19.8 · 2019 Legacy (Android 5–8)",
        playStoreVersion = "18.3.13-all",
        supportedApiRange = "Android 5–8"
    ),
    GMS_14_7(
        key = "GMS_14_7",
        versionName = "14.7.99",
        versionCode = 14799019L,
        releaseYear = "2018 (Classic)",
        label = "GMS 14.7 · 2018 Classic (Android 5–7)",
        playStoreVersion = "12.9.12-all",
        supportedApiRange = "Android 5–7"
    );

    companion object {
        fun fromVersionName(name: String): GmsVersionPreset =
            entries.find { it.versionName == name } ?: GMS_25_08

        fun recommendedForApi(apiLevel: Int): GmsVersionPreset = when {
            apiLevel >= 36 -> GMS_26_06
            apiLevel >= 34 -> GMS_25_08
            apiLevel >= 31 -> GMS_24_45
            apiLevel >= 29 -> GMS_23_48
            apiLevel >= 25 -> GMS_21_48
            apiLevel >= 23 -> GMS_20_47
            else -> GMS_14_7
        }
    }
}

enum class PlayStoreVersionPreset(
    val key: String,
    val versionName: String,
    val versionCode: Long,
    val releaseYear: String,
    val supportedApiRange: String
) {
    PS_49_4("PS_49_4", "49.4.21-31", 84942130L, "2026 (Latest)", "Android 13–16"),
    PS_45_1("PS_45_1", "45.1.12-31", 84511230L, "2025", "Android 12–15"),
    PS_43_6("PS_43_6", "43.6.20-29", 84362020L, "2024", "Android 10–14"),
    PS_38_9("PS_38_9", "38.9.18-29", 83891820L, "2023", "Android 9–13"),
    PS_33_5("PS_33_5", "33.5.14-21", 83351410L, "2022", "Android 8–12"),
    PS_28_4("PS_28_4", "28.4.12-21", 82841210L, "2021", "Android 7–11"),
    PS_23_1("PS_23_1", "23.1.19-16", 82311910L, "2020", "Android 6–10"),
    PS_18_3("PS_18_3", "18.3.13-all", 81831300L, "2019", "Android 5–9"),
    PS_12_9("PS_12_9", "12.9.12-all", 81291200L, "2018 (Classic)", "Android 5–8");

    companion object {
        fun fromVersionName(name: String): PlayStoreVersionPreset =
            entries.find { it.versionName == name } ?: PS_45_1
    }
}

data class DeviceBrandPreset(
    val brand: String,
    val osSkin: String,
    val socChipset: String,
    val gpuVendor: String,
    val gpuRenderer: String,
    val models: List<Pair<String, String>> // Display Name to Model Code (Build.MODEL)
)

object DeviceBrandCatalog {
    val brands: List<DeviceBrandPreset> = listOf(
        DeviceBrandPreset(
            brand = "Samsung",
            osSkin = "One UI 7",
            socChipset = "Snapdragon 8 Elite",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830",
            models = listOf(
                "Galaxy S25 Ultra" to "SM-S938B",
                "Galaxy S24" to "SM-S921B",
                "Galaxy A55 5G" to "SM-A556B",
                "Galaxy Z Fold 6" to "SM-F956B"
            )
        ),
        DeviceBrandPreset(
            brand = "Oppo",
            osSkin = "ColorOS 15",
            socChipset = "Dimensity 9400",
            gpuVendor = "ARM",
            gpuRenderer = "Mali-G925-Immortalis MC12",
            models = listOf(
                "Find X8 Pro" to "CPH2659",
                "Reno 13 Pro" to "CPH2689",
                "Oppo A79 5G" to "CPH2557"
            )
        ),
        DeviceBrandPreset(
            brand = "Vivo",
            osSkin = "Funtouch OS 15",
            socChipset = "Dimensity 9400",
            gpuVendor = "ARM",
            gpuRenderer = "Mali-G925-Immortalis MC12",
            models = listOf(
                "Vivo X200 Pro" to "V2405A",
                "Vivo V40 Pro" to "V2347",
                "Vivo T3 Ultra" to "V2426"
            )
        ),
        DeviceBrandPreset(
            brand = "Xiaomi",
            osSkin = "HyperOS 2",
            socChipset = "Snapdragon 8 Gen 3",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750",
            models = listOf(
                "Xiaomi 15 Ultra" to "25010PN30G",
                "Redmi Note 14 Pro" to "24090RA29G",
                "Poco F6 Pro" to "23113RKC6G"
            )
        ),
        DeviceBrandPreset(
            brand = "OnePlus",
            osSkin = "OxygenOS 15",
            socChipset = "Snapdragon 8 Elite",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830",
            models = listOf(
                "OnePlus 13" to "CPH2653",
                "OnePlus 12R" to "CPH2611",
                "OnePlus Nord 4" to "CPH2663"
            )
        ),
        DeviceBrandPreset(
            brand = "Google",
            osSkin = "Pixel UI",
            socChipset = "Google Tensor G4",
            gpuVendor = "ARM",
            gpuRenderer = "Mali-G715 MC7",
            models = listOf(
                "Pixel 9 Pro" to "Pixel 9 Pro",
                "Pixel 8a" to "Pixel 8a",
                "Pixel 7" to "Pixel 7"
            )
        ),
        DeviceBrandPreset(
            brand = "Realme",
            osSkin = "Realme UI 6",
            socChipset = "Snapdragon 8 Elite",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830",
            models = listOf(
                "Realme GT 7 Pro" to "RMX5011",
                "Realme 13 Pro+" to "RMX3921"
            )
        ),
        DeviceBrandPreset(
            brand = "Nothing",
            osSkin = "Nothing OS 3",
            socChipset = "Dimensity 7200 Pro",
            gpuVendor = "ARM",
            gpuRenderer = "Mali-G610 MC4",
            models = listOf(
                "Nothing Phone (2a)" to "A142",
                "Nothing Phone (2)" to "A065"
            )
        ),
        DeviceBrandPreset(
            brand = "Motorola",
            osSkin = "Hello UI",
            socChipset = "Snapdragon 8s Gen 3",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 735",
            models = listOf(
                "Edge 50 Ultra" to "XT2401-1",
                "Moto G85 5G" to "XT2427-2"
            )
        )
    )
}

enum class CpuProfile(val label: String, val speedMultiplier: Float, val summary: String) {
    POWER_SAVER("Eco Saver", 0.65f, "Minimal battery & heat"),
    BALANCED("Balanced", 1.0f, "Smooth everyday response"),
    PERFORMANCE("Turbo Boost", 1.35f, "Maximum frame pacing")
}

enum class ResolutionPreset(val key: String, val label: String, val widthPx: Int, val heightPx: Int) {
    HD_720("HD_720", "720 x 1600 (HD+)", 720, 1600),
    FHD_1080("FHD_1080", "1080 x 2400 (FHD+)", 1080, 2400),
    QHD_1440("QHD_1440", "1440 x 3200 (QHD+)", 1440, 3200),
    TABLET_WIDE("TABLET_WIDE", "1600 x 2560 (Pad)", 1600, 2560);

    companion object {
        fun fromKey(key: String): ResolutionPreset =
            entries.find { it.key == key } ?: FHD_1080
    }
}

enum class AccentPaletteOption(val key: String, val label: String, val color: Color) {
    CYAN("CYAN", "Cyber Cyan", CyanElectric),
    EMERALD("EMERALD", "Mint Emerald", MintEmerald),
    AMBER("AMBER", "Solar Amber", AmberWarm),
    VIOLET("VIOLET", "Neon Violet", VioletAccent),
    CORAL("CORAL", "Crimson Coral", CoralAlert);

    companion object {
        fun fromKey(key: String): AccentPaletteOption =
            entries.find { it.key == key } ?: CYAN
    }
}

enum class IconShapeOption(val key: String, val label: String, val cornerFraction: Float) {
    SQUIRCLE("SQUIRCLE", "Squircle", 0.34f),
    CIRCLE("CIRCLE", "Circle", 0.50f),
    ROUNDED("ROUNDED", "Rounded", 0.22f),
    SHARP("SHARP", "Precision", 0.12f);

    companion object {
        fun fromKey(key: String): IconShapeOption =
            entries.find { it.key == key } ?: SQUIRCLE
    }
}

enum class NavStyleOption(val key: String, val label: String) {
    GESTURE("GESTURE", "Gesture Pill"),
    THREE_BUTTON("THREE_BUTTON", "3-Button Nav");

    companion object {
        fun fromKey(key: String): NavStyleOption =
            entries.find { it.key == key } ?: GESTURE
    }
}

enum class WallpaperOption(val key: String, val label: String) {
    CYBER_AURORA("CYBER_AURORA", "Cyber Aurora"),
    MINIMAL_GRID("MINIMAL_GRID", "Amber Topo"),
    NEON_CIRCUIT("NEON_CIRCUIT", "Prism Cobalt"),
    CUSTOM_PHOTO("CUSTOM_PHOTO", "Custom Photo");

    companion object {
        fun fromKey(key: String): WallpaperOption =
            entries.find { it.key == key } ?: CYBER_AURORA
    }
}

enum class SmoothnessMode(val key: String, val label: String, val subtitle: String) {
    AUTO("AUTO", "Auto Adaptive", "Matches host device RAM & CPU automatically"),
    ECO_LITE("ECO_LITE", "Ultra Lite", "Zero heavy blur, minimal overhead for low-RAM devices"),
    BALANCED_60("BALANCED_60", "Smooth 60Hz", "Crisp spring motion with low memory footprint"),
    TURBO_ULTRA("TURBO_ULTRA", "Turbo Fluid", "Full animations & live telemetry refresh");

    companion object {
        fun fromKey(key: String): SmoothnessMode =
            entries.find { it.key == key } ?: AUTO
    }
}

enum class VirtualBrowserEngine(
    val title: String,
    val majorVersion: String,
    val uaBrandName: String,
    val barColor: Color
) {
    CHROME("Chrome", "131.0.6778.200", "Google Chrome", Color(0xFF1A73E8)),
    SAMSUNG("Samsung Net", "27.0.0.48", "Samsung Internet", Color(0xFF6366F1)),
    FIREFOX("Firefox", "133.0", "Mozilla Firefox", Color(0xFFFF7139)),
    BRAVE("Brave", "1.73.91", "Brave", Color(0xFFFB542B))
}

enum class VmPresetTemplate(
    val title: String,
    val subtitle: String,
    val androidApi: Int,
    val storageGb: Int,
    val ramGb: Int,
    val cpuCores: Int,
    val dpi: Int,
    val model: String,
    val modelCode: String,
    val brand: String,
    val osSkin: String,
    val socChipset: String,
    val gpuVendor: String,
    val gpuRenderer: String,
    val resolutionKey: String,
    val accentKey: String,
    val wallpaperKey: String,
    val rootEnabled: Boolean
) {
    BALANCED_DAILY(
        title = "Galaxy S25 Ultra",
        subtitle = "Samsung One UI 7 · Android 15 · 64 GB · 12 GB RAM",
        androidApi = 35,
        storageGb = 64,
        ramGb = 12,
        cpuCores = 8,
        dpi = 450,
        model = "Galaxy S25 Ultra",
        modelCode = "SM-S938B",
        brand = "Samsung",
        osSkin = "One UI 7",
        socChipset = "Snapdragon 8 Elite",
        gpuVendor = "Qualcomm",
        gpuRenderer = "Adreno (TM) 830",
        resolutionKey = "QHD_1440",
        accentKey = "CYAN",
        wallpaperKey = "CYBER_AURORA",
        rootEnabled = true
    ),
    OPPO_COLOR(
        title = "Oppo Find X8",
        subtitle = "ColorOS 15 · Android 15 · 32 GB · 8 GB RAM",
        androidApi = 35,
        storageGb = 32,
        ramGb = 8,
        cpuCores = 8,
        dpi = 440,
        model = "Find X8 Pro",
        modelCode = "CPH2659",
        brand = "Oppo",
        osSkin = "ColorOS 15",
        socChipset = "Dimensity 9400",
        gpuVendor = "ARM",
        gpuRenderer = "Mali-G925-Immortalis MC12",
        resolutionKey = "FHD_1080",
        accentKey = "EMERALD",
        wallpaperKey = "MINIMAL_GRID",
        rootEnabled = false
    ),
    VIVO_FUNTOUCH(
        title = "Vivo X200 Pro",
        subtitle = "Funtouch OS 15 · Android 15 · 64 GB · 8 GB RAM",
        androidApi = 35,
        storageGb = 64,
        ramGb = 8,
        cpuCores = 8,
        dpi = 440,
        model = "Vivo X200 Pro",
        modelCode = "V2405A",
        brand = "Vivo",
        osSkin = "Funtouch OS 15",
        socChipset = "Dimensity 9400",
        gpuVendor = "ARM",
        gpuRenderer = "Mali-G925-Immortalis MC12",
        resolutionKey = "FHD_1080",
        accentKey = "VIOLET",
        wallpaperKey = "NEON_CIRCUIT",
        rootEnabled = false
    ),
    LEGACY_LITE(
        title = "Classic Android 7",
        subtitle = "Lightweight Legacy · Android 7 · 16 GB · 2 GB RAM",
        androidApi = 25,
        storageGb = 16,
        ramGb = 2,
        cpuCores = 4,
        dpi = 320,
        model = "Moto G5 Plus",
        modelCode = "XT1686",
        brand = "Motorola",
        osSkin = "AOSP Stock",
        socChipset = "Snapdragon 625",
        gpuVendor = "Qualcomm",
        gpuRenderer = "Adreno (TM) 506",
        resolutionKey = "HD_720",
        accentKey = "AMBER",
        wallpaperKey = "MINIMAL_GRID",
        rootEnabled = true
    )
}

enum class SyncDelayPreset(
    val label: String,
    val shortLabel: String,
    val minSec: Int,
    val maxSec: Int
) {
    INSTANT("Instant (No Delay)", "0s Sync", 0, 0),
    FAST_2_4("Random 2s – 4s", "2–4s Gap", 2, 4),
    MEDIUM_2_10("Random 2s – 10s", "2–10s Gap", 2, 10),
    SLOW_5_15("Random 5s – 15s", "5–15s Gap", 5, 15);

    fun next(): SyncDelayPreset = entries[(ordinal + 1) % entries.size]
}

sealed interface MultiSyncCommand {
    val sourceVmId: Long
    val targetVmId: Long?
    val nonce: Long

    data class NavigateUrl(
        override val sourceVmId: Long,
        val url: String,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class BrowserBack(
        override val sourceVmId: Long,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class BrowserReload(
        override val sourceVmId: Long,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class BrowserWipe(
        override val sourceVmId: Long,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class BrowserScroll(
        override val sourceVmId: Long,
        val fractionY: Float,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class BrowserTap(
        override val sourceVmId: Long,
        val normX: Float,
        val normY: Float,
        val selectorHint: String = "",
        val domPath: String = "",
        val targetText: String = "",
        val targetTag: String = "",
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class OpenBrowserTab(
        override val sourceVmId: Long,
        val tabId: String,
        val url: String = "https://duckduckgo.com",
        val title: String = "New Tab",
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class SwitchBrowserTab(
        override val sourceVmId: Long,
        val tabId: String,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class CloseBrowserTab(
        override val sourceVmId: Long,
        val tabId: String,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class CopySelection(
        override val sourceVmId: Long,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class SmartPasteSync(
        override val sourceVmId: Long,
        val selectorHint: String,
        val category: FormFieldCategory,
        val fallbackClipboard: String,
        val pasteSameAsSource: Boolean = false,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class SmartInputSync(
        override val sourceVmId: Long,
        val fieldKey: String,
        val selectorHint: String,
        val category: FormFieldCategory,
        val rawValue: String,
        val overrideUnique: Boolean? = null,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class SmartAutoFillForm(
        override val sourceVmId: Long,
        val includeFrontVm: Boolean = true,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class SmartChoiceSync(
        override val sourceVmId: Long,
        val fieldKey: String,
        val selectorHint: String,
        val selectedValue: String = "",
        val selectedIndex: Int = -1,
        val isChecked: Boolean = false,
        val isCheckboxOrRadio: Boolean = false,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class FormSubmitSync(
        override val sourceVmId: Long,
        val selectorHint: String = "",
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class ExtractOtpSync(
        override val sourceVmId: Long,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    data class ToggleDesktopMode(
        override val sourceVmId: Long,
        val desktopMode: Boolean,
        val tabId: String? = null,
        override val targetVmId: Long? = null,
        override val nonce: Long = System.nanoTime()
    ) : MultiSyncCommand

    fun withTargetVm(vmId: Long): MultiSyncCommand = when (this) {
        is NavigateUrl -> copy(targetVmId = vmId)
        is BrowserBack -> copy(targetVmId = vmId)
        is BrowserReload -> copy(targetVmId = vmId)
        is BrowserWipe -> copy(targetVmId = vmId)
        is BrowserScroll -> copy(targetVmId = vmId)
        is BrowserTap -> copy(targetVmId = vmId)
        is OpenBrowserTab -> copy(targetVmId = vmId)
        is SwitchBrowserTab -> copy(targetVmId = vmId)
        is CloseBrowserTab -> copy(targetVmId = vmId)
        is CopySelection -> copy(targetVmId = vmId)
        is SmartPasteSync -> copy(targetVmId = vmId)
        is SmartInputSync -> copy(targetVmId = vmId)
        is SmartAutoFillForm -> copy(targetVmId = vmId)
        is SmartChoiceSync -> copy(targetVmId = vmId)
        is FormSubmitSync -> copy(targetVmId = vmId)
        is ExtractOtpSync -> copy(targetVmId = vmId)
        is ToggleDesktopMode -> copy(targetVmId = vmId)
    }
}
