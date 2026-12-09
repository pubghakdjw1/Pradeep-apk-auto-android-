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
    CLOCK("com.virtual.clock");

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
        )
    )

    val defaultInstalledPackagesCsv: String = listOf(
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
}
