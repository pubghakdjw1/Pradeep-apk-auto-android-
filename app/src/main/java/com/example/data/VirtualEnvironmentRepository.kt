package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.db.VirtualDao
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.AccentPaletteOption
import com.example.model.DeviceBrandCatalog
import com.example.model.GmsVersionPreset
import com.example.model.IdentityCountry
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualIdentityCatalog
import com.example.model.VmPresetTemplate
import com.example.model.WallpaperOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import kotlin.math.max
import kotlin.random.Random

private val Context.hostPrefsDataStore by preferencesDataStore(name = "droidspace_host_prefs")

data class StorageBreakdown(
    val systemMb: Float,
    val appsMb: Float,
    val mediaAndDocsMb: Float,
    val cacheMb: Float,
    val totalUsedMb: Float,
    val totalQuotaMb: Float
) {
    val freeMb: Float get() = max(0f, totalQuotaMb - totalUsedMb)
    val usedFraction: Float get() = if (totalQuotaMb > 0f) (totalUsedMb / totalQuotaMb).coerceIn(0f, 1f) else 0f
}

data class HostPreferences(
    val hostDarkTheme: Boolean = true,
    val fastBootEnabled: Boolean = false,
    val autoBootLastVm: Boolean = false,
    val lastBootedVmId: Long = -1L,
    val defaultSmoothnessKey: String = "AUTO"
)

class VirtualEnvironmentRepository(
    private val context: Context,
    private val dao: VirtualDao
) {
    private val keyHostDark = booleanPreferencesKey("host_dark_theme")
    private val keyFastBoot = booleanPreferencesKey("fast_boot_enabled")
    private val keyAutoBoot = booleanPreferencesKey("auto_boot_last_vm")
    private val keyLastVmId = longPreferencesKey("last_booted_vm_id")
    private val keySmoothness = stringPreferencesKey("default_smoothness")

    val allDevices: Flow<List<VirtualDeviceEntity>> = dao.observeAllDevices()

    val hostPreferences: Flow<HostPreferences> = context.hostPrefsDataStore.data.map { prefs ->
        HostPreferences(
            hostDarkTheme = prefs[keyHostDark] ?: true,
            fastBootEnabled = prefs[keyFastBoot] ?: false,
            autoBootLastVm = prefs[keyAutoBoot] ?: false,
            lastBootedVmId = prefs[keyLastVmId] ?: -1L,
            defaultSmoothnessKey = prefs[keySmoothness] ?: "AUTO"
        )
    }

    fun observeDevice(vmId: Long): Flow<VirtualDeviceEntity?> = dao.observeDevice(vmId)

    fun observeFiles(vmId: Long, path: String): Flow<List<VirtualFileEntity>> =
        dao.observeFilesInPath(vmId, path)

    fun observeAllFiles(vmId: Long): Flow<List<VirtualFileEntity>> =
        dao.observeAllFilesForVm(vmId)

    fun observeCustomApps(vmId: Long): Flow<List<VirtualInstalledAppEntity>> =
        dao.observeCustomAppsForVm(vmId)

    suspend fun setHostDarkTheme(enabled: Boolean) {
        context.hostPrefsDataStore.edit { it[keyHostDark] = enabled }
    }

    suspend fun setFastBootEnabled(enabled: Boolean) {
        context.hostPrefsDataStore.edit { it[keyFastBoot] = enabled }
    }

    suspend fun setAutoBootLastVm(enabled: Boolean) {
        context.hostPrefsDataStore.edit { it[keyAutoBoot] = enabled }
    }

    suspend fun ensureDefaultVmSeeded() {
        if (dao.getDeviceCount() == 0) {
            createVmFromTemplate(VmPresetTemplate.BALANCED_DAILY, customName = "Galaxy S25 Lab")
        }
    }

    suspend fun createVmFromTemplate(
        template: VmPresetTemplate,
        customName: String? = null,
        customStorageGb: Int? = null,
        customRamGb: Int? = null,
        customAndroidApi: Int? = null,
        customBrand: String? = null,
        customModel: String? = null,
        customModelCode: String? = null,
        customOsSkin: String? = null,
        customSoc: String? = null,
        customGpuVendor: String? = null,
        customGpuRenderer: String? = null,
        customCountry: IdentityCountry = IdentityCountry.INDIA
    ): Long {
        val storageGb = customStorageGb ?: template.storageGb
        val version = VirtualAndroidVersion.fromApi(customAndroidApi ?: template.androidApi)
        val gmsPreset = GmsVersionPreset.recommendedForApi(version.apiLevel)
        val persona = VirtualIdentityCatalog.generateUniquePersona(country = customCountry)
        val vm = VirtualDeviceEntity(
            name = customName?.takeIf { it.isNotBlank() } ?: template.title,
            androidVersionApi = version.apiLevel,
            deviceModel = customModel?.takeIf { it.isNotBlank() } ?: template.model,
            deviceModelCode = customModelCode?.takeIf { it.isNotBlank() } ?: template.modelCode,
            manufacturer = customBrand?.takeIf { it.isNotBlank() } ?: template.brand,
            osSkinName = customOsSkin?.takeIf { it.isNotBlank() } ?: template.osSkin,
            socChipset = customSoc?.takeIf { it.isNotBlank() } ?: template.socChipset,
            gpuVendor = customGpuVendor?.takeIf { it.isNotBlank() } ?: template.gpuVendor,
            gpuRenderer = customGpuRenderer?.takeIf { it.isNotBlank() } ?: template.gpuRenderer,
            buildNumber = "${version.buildPrefix}.008",
            storageQuotaGb = storageGb,
            systemPartitionMb = (storageGb * 1024 * 0.14).toInt().coerceAtLeast(1536),
            appsPartitionMb = (storageGb * 1024 * 0.30).toInt().coerceAtLeast(2048),
            mediaPartitionMb = (storageGb * 1024 * 0.48).toInt().coerceAtLeast(2048),
            cachePartitionMb = (storageGb * 1024 * 0.08).toInt().coerceAtLeast(512),
            ramGb = customRamGb ?: template.ramGb,
            cpuCores = template.cpuCores,
            resolutionKey = template.resolutionKey,
            dpiScale = template.dpi,
            wallpaperKey = template.wallpaperKey,
            accentColorKey = template.accentKey,
            virtualRootEnabled = template.rootEnabled,
            personaFirstName = persona.firstName,
            personaLastName = persona.lastName,
            personaUsername = persona.username,
            personaEmail = persona.email,
            personaPhone = persona.phone,
            personaAddress = persona.streetAddress,
            personaCity = persona.city,
            personaState = persona.state,
            personaPinCode = persona.pinCode,
            personaCountry = persona.country,
            personaDob = persona.dob,
            personaGender = persona.gender,
            personaPassword = persona.defaultPassword,
            gmsEnabled = true,
            gmsVersionName = gmsPreset.versionName,
            gmsVersionCode = gmsPreset.versionCode,
            playStoreVersion = gmsPreset.playStoreVersion,
            gsfId = VirtualIdentityCatalog.generateGsfIdHex()
        )
        val newId = dao.insertDevice(vm)
        seedDefaultVirtualFilesystem(newId, vm)
        ensureSandboxDir(newId)
        return newId
    }

    suspend fun createRandomVm(
        customName: String? = null,
        preferredCountry: IdentityCountry? = null
    ): VirtualDeviceEntity {
        val brandPreset = DeviceBrandCatalog.brands.random()
        val (modelName, modelCode) = brandPreset.models.random()
        val version = VirtualAndroidVersion.entries.random()
        val storageGb = listOf(16, 32, 64, 128, 256).random()
        val ramGb = listOf(2, 4, 6, 8, 12, 16).random()
        val cpuCores = listOf(4, 6, 8).random()
        val resolution = listOf(
            ResolutionPreset.HD_720,
            ResolutionPreset.FHD_1080,
            ResolutionPreset.QHD_1440
        ).random()
        val dpi = listOf(320, 400, 440, 480).random()
        val accent = AccentPaletteOption.entries.random()
        val wallpaper = listOf(
            WallpaperOption.CYBER_AURORA,
            WallpaperOption.MINIMAL_GRID,
            WallpaperOption.NEON_CIRCUIT
        ).random()
        val country = preferredCountry ?: IdentityCountry.INDIA
        val persona = VirtualIdentityCatalog.generateUniquePersona(country = country)
        val gmsPreset = GmsVersionPreset.recommendedForApi(version.apiLevel)

        val vm = VirtualDeviceEntity(
            name = customName?.takeIf { it.isNotBlank() } ?: "$modelName (${version.label})",
            androidVersionApi = version.apiLevel,
            deviceModel = modelName,
            deviceModelCode = modelCode,
            manufacturer = brandPreset.brand,
            osSkinName = brandPreset.osSkin,
            socChipset = brandPreset.socChipset,
            gpuVendor = brandPreset.gpuVendor,
            gpuRenderer = brandPreset.gpuRenderer,
            buildNumber = "${version.buildPrefix}.${Random.nextInt(10, 99)}.001",
            storageQuotaGb = storageGb,
            systemPartitionMb = (storageGb * 1024 * 0.14).toInt().coerceAtLeast(1536),
            appsPartitionMb = (storageGb * 1024 * 0.30).toInt().coerceAtLeast(2048),
            mediaPartitionMb = (storageGb * 1024 * 0.48).toInt().coerceAtLeast(2048),
            cachePartitionMb = (storageGb * 1024 * 0.08).toInt().coerceAtLeast(512),
            ramGb = ramGb,
            cpuCores = cpuCores,
            resolutionKey = resolution.key,
            dpiScale = dpi,
            wallpaperKey = wallpaper.key,
            accentColorKey = accent.key,
            virtualRootEnabled = Random.nextBoolean(),
            personaFirstName = persona.firstName,
            personaLastName = persona.lastName,
            personaUsername = persona.username,
            personaEmail = persona.email,
            personaPhone = persona.phone,
            personaAddress = persona.streetAddress,
            personaCity = persona.city,
            personaState = persona.state,
            personaPinCode = persona.pinCode,
            personaCountry = persona.country,
            personaDob = persona.dob,
            personaGender = persona.gender,
            personaPassword = persona.defaultPassword,
            gmsEnabled = true,
            gmsVersionName = gmsPreset.versionName,
            gmsVersionCode = gmsPreset.versionCode,
            playStoreVersion = gmsPreset.playStoreVersion,
            gsfId = VirtualIdentityCatalog.generateGsfIdHex()
        )
        val newId = dao.insertDevice(vm)
        seedDefaultVirtualFilesystem(newId, vm)
        ensureSandboxDir(newId)
        return vm.copy(id = newId)
    }

    suspend fun cloneVm(source: VirtualDeviceEntity): Long {
        val sourceCountry = IdentityCountry.fromNameOrCode(source.personaCountry)
        val freshPersona = VirtualIdentityCatalog.generateUniquePersona(country = sourceCountry)
        val cloned = source.copy(
            id = 0,
            name = "${source.name} Clone",
            personaFirstName = freshPersona.firstName,
            personaLastName = freshPersona.lastName,
            personaUsername = freshPersona.username,
            personaEmail = freshPersona.email,
            personaPhone = freshPersona.phone,
            personaAddress = freshPersona.streetAddress,
            personaCity = freshPersona.city,
            personaState = freshPersona.state,
            personaPinCode = freshPersona.pinCode,
            personaCountry = freshPersona.country,
            personaDob = freshPersona.dob,
            personaGender = freshPersona.gender,
            personaPassword = freshPersona.defaultPassword,
            gsfId = VirtualIdentityCatalog.generateGsfIdHex(),
            vpnEnabled = false,
            vpnHost = "",
            vpnPort = 0,
            vpnUsername = "",
            vpnPassword = "",
            vpnExitIp = "",
            vpnExitCountry = "",
            vpnLatencyMs = 0,
            vpnStatusLabel = "Auto-assigning ${sourceCountry.code} VPN...",
            createdAt = System.currentTimeMillis(),
            lastBootedAt = 0L
        )
        val newId = dao.insertDevice(cloned)
        seedDefaultVirtualFilesystem(newId, cloned)
        dao.getCustomAppsForVm(source.id).forEach { app ->
            dao.insertCustomApp(app.copy(id = 0, vmId = newId, installedAt = System.currentTimeMillis()))
        }
        ensureSandboxDir(newId)
        return newId
    }

    suspend fun updateVm(device: VirtualDeviceEntity) {
        dao.updateDevice(device)
    }

    suspend fun markVmBooted(device: VirtualDeviceEntity) {
        dao.updateDevice(device.copy(lastBootedAt = System.currentTimeMillis()))
        context.hostPrefsDataStore.edit { it[keyLastVmId] = device.id }
    }

    suspend fun deleteVm(vmId: Long) {
        dao.deleteCustomAppsForVm(vmId)
        dao.deleteDeviceById(vmId)
        val dir = File(context.filesDir, "virtual_vms/vm_$vmId")
        if (dir.exists()) dir.deleteRecursively()
    }

    suspend fun createFolder(vmId: Long, parentPath: String, folderName: String): Boolean {
        val cleanName = folderName.trim().replace("/", "")
        if (cleanName.isEmpty()) return false
        val existing = dao.getFilesInPath(vmId, parentPath).any { it.name == cleanName }
        if (existing) return false
        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = parentPath,
                name = cleanName,
                isDirectory = true,
                category = categoryForPath(parentPath)
            )
        )
        return true
    }

    suspend fun saveTextFile(
        vmId: Long,
        parentPath: String,
        fileName: String,
        content: String,
        existingFileId: Long? = null
    ) {
        val cleanName = fileName.trim().replace("/", "").ifEmpty { "untitled.txt" }
        val bytes = content.toByteArray(Charsets.UTF_8).size.toLong().coerceAtLeast(128L)
        val entity = VirtualFileEntity(
            id = existingFileId ?: 0L,
            vmId = vmId,
            parentPath = parentPath,
            name = cleanName,
            isDirectory = false,
            content = content,
            sizeBytes = bytes,
            category = categoryForPath(parentPath),
            updatedAt = System.currentTimeMillis()
        )
        dao.insertFile(entity)
        syncPhysicalSandboxFile(vmId, parentPath, cleanName, content)
    }

    suspend fun deleteFileOrFolder(file: VirtualFileEntity) {
        if (file.isDirectory) {
            val childPrefix = if (file.parentPath == "/") "/${file.name}" else "${file.parentPath}/${file.name}"
            dao.deleteFilesUnderPath(file.vmId, childPrefix)
        }
        dao.deleteFileById(file.id)
        runCatching {
            val safeRel = file.parentPath.trimStart('/')
            val target = File(context.filesDir, "virtual_vms/vm_${file.vmId}/$safeRel/${file.name}")
            if (target.exists()) target.deleteRecursively()
        }
    }

    suspend fun clearVmCache(vmId: Long) {
        dao.clearCacheFiles(vmId)
        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = "/cache",
                name = "dalvik_clean.log",
                isDirectory = false,
                content = "Cache trimmed cleanly at ${System.currentTimeMillis()}",
                sizeBytes = 2048L,
                category = "CACHE"
            )
        )
    }

    suspend fun installVirtualApp(device: VirtualDeviceEntity, appId: VirtualAppId) {
        val current = device.installedPackages.toMutableSet()
        current.add(appId.packageName)
        dao.updateDevice(device.copy(installedPackagesCsv = current.joinToString(",")))
    }

    suspend fun uninstallVirtualApp(device: VirtualDeviceEntity, appId: VirtualAppId) {
        val spec = VirtualAppCatalog.specFor(appId)
        if (spec.isCoreSystem) return
        val current = device.installedPackages.toMutableSet()
        current.remove(appId.packageName)
        dao.updateDevice(device.copy(installedPackagesCsv = current.joinToString(",")))
    }

    suspend fun installCustomApp(
        vmId: Long,
        appName: String,
        packageName: String,
        launchUrl: String,
        category: String = "Web App",
        versionName: String = "1.0.0",
        storageMb: Int = 64,
        ramMb: Int = 96,
        accentHex: String = "#22D3EE"
    ): Long {
        val cleanUrl = VirtualAppCatalog.normalizeLaunchUrl(launchUrl)
        val cleanName = appName.trim().ifBlank { "Custom App" }
        val cleanPkg = packageName.trim().ifBlank {
            "com.virtual.app.${cleanName.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "web" }}"
        }
        val existing = dao.getCustomAppsForVm(vmId).find {
            it.packageName.equals(cleanPkg, ignoreCase = true) ||
                it.launchUrl.equals(cleanUrl, ignoreCase = true)
        }
        if (existing != null) return existing.id
        return dao.insertCustomApp(
            VirtualInstalledAppEntity(
                vmId = vmId,
                appName = cleanName,
                packageName = cleanPkg,
                launchUrl = cleanUrl,
                category = category,
                versionName = versionName,
                storageMb = storageMb,
                ramMb = ramMb,
                accentHex = accentHex,
                installedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun uninstallCustomApp(appId: Long) {
        dao.deleteCustomAppById(appId)
    }

    fun calculateStorageBreakdown(
        device: VirtualDeviceEntity,
        files: List<VirtualFileEntity>,
        customApps: List<VirtualInstalledAppEntity> = emptyList()
    ): StorageBreakdown {
        val version = VirtualAndroidVersion.fromApi(device.androidVersionApi)
        val baseSystemMb = when {
            version.apiLevel <= 23 -> 980f
            version.apiLevel <= 27 -> 1220f
            version.apiLevel <= 30 -> 1580f
            version.apiLevel == 31 -> 1850f
            version.apiLevel == 33 -> 2040f
            version.apiLevel == 34 -> 2280f
            version.apiLevel == 35 -> 2460f
            else -> 2620f
        }.coerceAtMost(device.systemPartitionMb.toFloat() * 0.85f)

        val systemAndPreinstalledMb = device.installedPackages.sumOf { pkg ->
            VirtualAppId.fromPackage(pkg)?.let { VirtualAppCatalog.specFor(it).storageMb } ?: 0
        }
        val userAppsMb = customApps.sumOf { it.storageMb }
        val appsMb = (systemAndPreinstalledMb + userAppsMb).toFloat()

        var fileDocsMediaMb = 0f
        var cacheMb = 0f
        for (f in files) {
            if (!f.isDirectory) {
                val mb = f.sizeBytes / (1024f * 1024f)
                if (f.category == "CACHE") cacheMb += mb else fileDocsMediaMb += mb
            }
        }
        // Baseline user space metadata + real file sizes
        val totalMediaAndDocs = 180f + fileDocsMediaMb
        val totalCache = 48f + cacheMb
        val totalUsed = baseSystemMb + appsMb + totalMediaAndDocs + totalCache

        return StorageBreakdown(
            systemMb = baseSystemMb,
            appsMb = appsMb,
            mediaAndDocsMb = totalMediaAndDocs,
            cacheMb = totalCache,
            totalUsedMb = totalUsed,
            totalQuotaMb = device.totalQuotaMb.toFloat()
        )
    }

    private suspend fun seedDefaultVirtualFilesystem(vmId: Long, vm: VirtualDeviceEntity) {
        val folders = listOf(
            "/" to "sdcard",
            "/" to "system",
            "/" to "cache",
            "/sdcard" to "Documents",
            "/sdcard" to "Download",
            "/sdcard" to "DCIM",
            "/sdcard" to "Android"
        )
        for ((parent, name) in folders) {
            dao.insertFile(
                VirtualFileEntity(
                    vmId = vmId,
                    parentPath = parent,
                    name = name,
                    isDirectory = true,
                    category = categoryForPath("$parent/$name")
                )
            )
        }

        val buildProp = """
            ro.product.model=${vm.deviceModel}
            ro.product.manufacturer=${vm.manufacturer}
            ro.build.version.sdk=${vm.androidVersionApi}
            ro.build.display.id=${vm.buildNumber}
            ro.sf.lcd_density=${vm.dpiScale}
            ro.com.google.gmsversion=${vm.gmsVersionName}
            persist.gms.enabled=${vm.gmsEnabled}
            persist.gms.gsf_id=${vm.gsfId}
            persist.vending.version=${vm.playStoreVersion}
            dalvik.vm.heapsize=${vm.ramGb * 256}m
            persist.droidspace.storage_gb=${vm.storageQuotaGb}
        """.trimIndent()

        val welcomeNote = """
            # Welcome to ${vm.name}
            Your virtual Android workspace is active and sandboxed.
            - Storage Quota: ${vm.storageQuotaGb} GB
            - Allocated RAM: ${vm.ramGb} GB
            - CPU Cores: ${vm.cpuCores}
            Edit or create files here anytime!
        """.trimIndent()

        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = "/system",
                name = "build.prop",
                isDirectory = false,
                content = buildProp,
                sizeBytes = buildProp.toByteArray().size.toLong() + 1024L,
                category = "SYSTEM"
            )
        )
        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = "/sdcard/Documents",
                name = "readme.md",
                isDirectory = false,
                content = welcomeNote,
                sizeBytes = welcomeNote.toByteArray().size.toLong() + 4096L,
                category = "DOCS"
            )
        )
        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = "/sdcard/Download",
                name = "droidspace_manifest.json",
                isDirectory = false,
                content = """{"vm":"${vm.name}","sandbox":true,"smooth":true}""",
                sizeBytes = 64 * 1024L,
                category = "MEDIA"
            )
        )
        dao.insertFile(
            VirtualFileEntity(
                vmId = vmId,
                parentPath = "/cache",
                name = "shader_cache.bin",
                isDirectory = false,
                content = "Compiled GPU pipeline shaders",
                sizeBytes = 12 * 1024L * 1024L,
                category = "CACHE"
            )
        )
    }

    private fun ensureSandboxDir(vmId: Long) {
        val dir = File(context.filesDir, "virtual_vms/vm_$vmId/sdcard/Documents")
        if (!dir.exists()) dir.mkdirs()
    }

    private fun syncPhysicalSandboxFile(vmId: Long, parentPath: String, name: String, content: String) {
        runCatching {
            val safeRel = parentPath.trimStart('/')
            val targetDir = File(context.filesDir, "virtual_vms/vm_$vmId/$safeRel")
            if (!targetDir.exists()) targetDir.mkdirs()
            File(targetDir, name).writeText(content)
        }
    }

    private fun categoryForPath(path: String): String = when {
        path.startsWith("/system") -> "SYSTEM"
        path.startsWith("/cache") -> "CACHE"
        path.contains("/Android") -> "APP"
        path.contains("/DCIM") || path.contains("/Download") -> "MEDIA"
        else -> "DOCS"
    }
}
