package com.example.model

enum class VirtualAppId(val packageName: String) {
    FILES("com.virtual.files"),
    SETTINGS("com.virtual.settings"),
    BROWSER_CHROME("com.virtual.browser.chrome"),
    BROWSER_SAMSUNG("com.virtual.browser.samsung"),
    BROWSER_FIREFOX("com.virtual.browser.firefox"),
    BROWSER_BRAVE("com.virtual.browser.brave"),
    TERMINAL("com.virtual.terminal"),
    APP_VAULT("com.virtual.store"),
    NOTES("com.virtual.notes"),
    SYS_MON("com.virtual.monitor"),
    CALCULATOR("com.virtual.calc"),
    SKETCH("com.virtual.canvas"),
    CLOCK("com.virtual.clock"),
    PLAY_STORE("com.android.vending"),
    PLAY_SERVICES("com.google.android.gms");

    companion object {
        fun fromPackage(pkg: String): VirtualAppId? = entries.find { it.packageName == pkg }
    }
}

data class VirtualAppSpec(
    val id: VirtualAppId,
    val name: String,
    val category: String,
    val version: String,
    val storageMb: Int,
    val ramMb: Int,
    val isCoreSystem: Boolean,
    val description: String
)

data class PopularCloudAppPreset(
    val appName: String,
    val packageName: String,
    val launchUrl: String,
    val category: String,
    val versionName: String,
    val storageMb: Int,
    val ramMb: Int,
    val accentHex: String,
    val description: String
)

object VirtualAppCatalog {
    val allApps: List<VirtualAppSpec> = listOf(
        VirtualAppSpec(
            id = VirtualAppId.FILES,
            name = "Files",
            category = "System",
            version = "15.2.0",
            storageMb = 42,
            ramMb = 64,
            isCoreSystem = true,
            description = "Manage virtual /sdcard partitions, folders, and sandboxed files."
        ),
        VirtualAppSpec(
            id = VirtualAppId.SETTINGS,
            name = "Settings",
            category = "System",
            version = "15.0.4",
            storageMb = 58,
            ramMb = 72,
            isCoreSystem = true,
            description = "Configure virtual OS storage, brand, Android version, DPI, and developer flags."
        ),
        VirtualAppSpec(
            id = VirtualAppId.BROWSER_CHROME,
            name = "Chrome",
            category = "Browser",
            version = "131.0",
            storageMb = 95,
            ramMb = 110,
            isCoreSystem = false,
            description = "Chrome Mobile engine running with your custom virtual device fingerprint."
        ),
        VirtualAppSpec(
            id = VirtualAppId.BROWSER_SAMSUNG,
            name = "Samsung Net",
            category = "Browser",
            version = "27.0",
            storageMb = 88,
            ramMb = 96,
            isCoreSystem = false,
            description = "Samsung Internet browser with custom device identity & tracker protection."
        ),
        VirtualAppSpec(
            id = VirtualAppId.BROWSER_FIREFOX,
            name = "Firefox",
            category = "Browser",
            version = "133.0",
            storageMb = 92,
            ramMb = 104,
            isCoreSystem = false,
            description = "Firefox Mobile Gecko identity engine isolated per virtual space."
        ),
        VirtualAppSpec(
            id = VirtualAppId.BROWSER_BRAVE,
            name = "Brave",
            category = "Browser",
            version = "1.73",
            storageMb = 84,
            ramMb = 92,
            isCoreSystem = false,
            description = "Privacy browser with isolated fingerprint spoofing & instant identity wipe."
        ),
        VirtualAppSpec(
            id = VirtualAppId.TERMINAL,
            name = "Terminal",
            category = "Developer",
            version = "2.8.1",
            storageMb = 36,
            ramMb = 48,
            isCoreSystem = false,
            description = "Interactive vsh shell with df, free, getprop, su, ls, and file ops."
        ),
        VirtualAppSpec(
            id = VirtualAppId.APP_VAULT,
            name = "App Vault",
            category = "System",
            version = "4.1.0",
            storageMb = 48,
            ramMb = 56,
            isCoreSystem = true,
            description = "Install or remove sandboxed virtual packages and inspect storage usage."
        ),
        VirtualAppSpec(
            id = VirtualAppId.NOTES,
            name = "Notes",
            category = "Productivity",
            version = "3.4.2",
            storageMb = 24,
            ramMb = 40,
            isCoreSystem = false,
            description = "Write and save notes directly into /sdcard/Documents inside the VM."
        ),
        VirtualAppSpec(
            id = VirtualAppId.SYS_MON,
            name = "SysMon",
            category = "Tools",
            version = "1.9.5",
            storageMb = 30,
            ramMb = 52,
            isCoreSystem = false,
            description = "Real-time CPU core load, RAM allocation, and virtual storage monitor."
        ),
        VirtualAppSpec(
            id = VirtualAppId.CALCULATOR,
            name = "Calculator",
            category = "Tools",
            version = "8.5.1",
            storageMb = 18,
            ramMb = 28,
            isCoreSystem = false,
            description = "Fast zero-latency virtual calculator."
        ),
        VirtualAppSpec(
            id = VirtualAppId.SKETCH,
            name = "Sketch",
            category = "Creative",
            version = "2.2.0",
            storageMb = 44,
            ramMb = 76,
            isCoreSystem = false,
            description = "Smooth touch drawing canvas inside the virtual environment."
        ),
        VirtualAppSpec(
            id = VirtualAppId.CLOCK,
            name = "Clock",
            category = "Tools",
            version = "7.1.0",
            storageMb = 20,
            ramMb = 32,
            isCoreSystem = false,
            description = "Virtual device clock, live stopwatch, and countdown timer."
        ),
        VirtualAppSpec(
            id = VirtualAppId.PLAY_STORE,
            name = "Play Store",
            category = "Store",
            version = "45.1.12",
            storageMb = 86,
            ramMb = 128,
            isCoreSystem = true,
            description = "Google Play Store inside this VM — browse live Google Play, install apps & switch Play Store/GMS versions (2018–2026)."
        ),
        VirtualAppSpec(
            id = VirtualAppId.PLAY_SERVICES,
            name = "Play Services",
            category = "Google GMS",
            version = "25.08.33",
            storageMb = 164,
            ramMb = 148,
            isCoreSystem = true,
            description = "Google Play Services (GMS Core) framework, GSF Android ID & 2018–2026 version selector."
        )
    )

    val popularCloudApps: List<PopularCloudAppPreset> = listOf(
        PopularCloudAppPreset(
            appName = "WhatsApp Web",
            packageName = "com.whatsapp",
            launchUrl = "https://web.whatsapp.com",
            category = "Messaging",
            versionName = "2.25.6.74",
            storageMb = 112,
            ramMb = 140,
            accentHex = "#25D366",
            description = "Isolated WhatsApp container with separate storage & identity per virtual phone."
        ),
        PopularCloudAppPreset(
            appName = "Telegram",
            packageName = "org.telegram.messenger",
            launchUrl = "https://web.telegram.org/k/",
            category = "Messaging",
            versionName = "11.7.0",
            storageMb = 94,
            ramMb = 110,
            accentHex = "#2AABEE",
            description = "Run a separate Telegram session per VM with isolated storage and IP."
        ),
        PopularCloudAppPreset(
            appName = "Instagram",
            packageName = "com.instagram.android",
            launchUrl = "https://www.instagram.com",
            category = "Social",
            versionName = "368.0.0",
            storageMb = 148,
            ramMb = 175,
            accentHex = "#E1306C",
            description = "Sandboxed Instagram app container with this VM's unique fingerprint & proxy."
        ),
        PopularCloudAppPreset(
            appName = "YouTube",
            packageName = "com.google.android.youtube",
            launchUrl = "https://m.youtube.com",
            category = "Video",
            versionName = "20.05.38",
            storageMb = 136,
            ramMb = 160,
            accentHex = "#FF0000",
            description = "Watch & sign in with separate Google cookies per virtual device."
        ),
        PopularCloudAppPreset(
            appName = "X (Twitter)",
            packageName = "com.twitter.android",
            launchUrl = "https://x.com",
            category = "Social",
            versionName = "10.80.0",
            storageMb = 88,
            ramMb = 115,
            accentHex = "#38BDF8",
            description = "Isolated X container tied to this device's timezone, locale & VPN exit IP."
        ),
        PopularCloudAppPreset(
            appName = "Facebook",
            packageName = "com.facebook.katana",
            launchUrl = "https://m.facebook.com",
            category = "Social",
            versionName = "498.0.0",
            storageMb = 168,
            ramMb = 185,
            accentHex = "#1877F2",
            description = "Sandboxed Facebook environment with separated localStorage & session tokens."
        ),
        PopularCloudAppPreset(
            appName = "TikTok",
            packageName = "com.zhiliaoapp.musically",
            launchUrl = "https://www.tiktok.com",
            category = "Video",
            versionName = "38.4.3",
            storageMb = 152,
            ramMb = 170,
            accentHex = "#FE2C55",
            description = "Country-matched TikTok session using VM geo timezone and proxy IP."
        ),
        PopularCloudAppPreset(
            appName = "Discord",
            packageName = "com.discord",
            launchUrl = "https://discord.com/app",
            category = "Messaging",
            versionName = "264.12",
            storageMb = 118,
            ramMb = 135,
            accentHex = "#5865F2",
            description = "Run isolated Discord accounts inside each virtual Android space."
        ),
        PopularCloudAppPreset(
            appName = "Gmail",
            packageName = "com.google.android.gm",
            launchUrl = "https://mail.google.com",
            category = "Productivity",
            versionName = "2025.02.09",
            storageMb = 76,
            ramMb = 95,
            accentHex = "#EA4335",
            description = "Sign in cleanly to separate Google Mail accounts per VM."
        ),
        PopularCloudAppPreset(
            appName = "Reddit",
            packageName = "com.reddit.frontpage",
            launchUrl = "https://www.reddit.com",
            category = "Social",
            versionName = "2025.06.0",
            storageMb = 82,
            ramMb = 105,
            accentHex = "#FF4500",
            description = "Isolated Reddit session per virtual device."
        ),
        PopularCloudAppPreset(
            appName = "Spotify",
            packageName = "com.spotify.music",
            launchUrl = "https://open.spotify.com",
            category = "Audio",
            versionName = "9.0.14",
            storageMb = 92,
            ramMb = 120,
            accentHex = "#1DB954",
            description = "Sandboxed Spotify player inside the virtual phone."
        ),
        PopularCloudAppPreset(
            appName = "GitHub",
            packageName = "com.github.android",
            launchUrl = "https://github.com",
            category = "Developer",
            versionName = "1.186.0",
            storageMb = 54,
            ramMb = 78,
            accentHex = "#A78BFA",
            description = "Browse repos, issues & gists cleanly inside your VM."
        ),
        PopularCloudAppPreset(
            appName = "Google Maps",
            packageName = "com.google.android.apps.maps",
            launchUrl = "https://maps.google.com",
            category = "Navigation",
            versionName = "25.07.01",
            storageMb = 124,
            ramMb = 140,
            accentHex = "#34A853",
            description = "Maps aligned to this VM's country GPS pin, timezone & language."
        )
    )

    val defaultInstalledPackagesCsv: String = listOf(
        VirtualAppId.PLAY_STORE.packageName,
        VirtualAppId.PLAY_SERVICES.packageName,
        VirtualAppId.FILES.packageName,
        VirtualAppId.SETTINGS.packageName,
        VirtualAppId.BROWSER_CHROME.packageName,
        VirtualAppId.BROWSER_SAMSUNG.packageName,
        VirtualAppId.BROWSER_FIREFOX.packageName,
        VirtualAppId.BROWSER_BRAVE.packageName,
        VirtualAppId.TERMINAL.packageName,
        VirtualAppId.APP_VAULT.packageName,
        VirtualAppId.NOTES.packageName,
        VirtualAppId.SYS_MON.packageName,
        VirtualAppId.CALCULATOR.packageName
    ).joinToString(",")

    fun specFor(id: VirtualAppId): VirtualAppSpec = allApps.first { it.id == id }

    fun normalizeLaunchUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "https://play.google.com/store"
            trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://play.google.com/store/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}&c=apps"
        }
    }
}
