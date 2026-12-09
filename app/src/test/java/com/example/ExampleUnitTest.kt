package com.example

import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.AccentPaletteOption
import com.example.model.DeviceBrandCatalog
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.SmoothnessMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualBrowserEngine
import com.example.ui.virtualapps.buildUserAgent
import com.example.viewmodel.MultiSessionState
import com.example.viewmodel.RuntimeOsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `virtual device entity calculates quota and packages accurately`() {
        val device = VirtualDeviceEntity(
            name = "Test VM",
            storageQuotaGb = 64,
            ramGb = 8,
            androidVersionApi = 35
        )
        assertEquals(64L * 1024L, device.totalQuotaMb)
        assertTrue(device.installedPackages.contains(VirtualAppId.FILES.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.SETTINGS.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.TERMINAL.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.BROWSER_CHROME.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.BROWSER_SAMSUNG.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.BROWSER_FIREFOX.packageName))
        assertTrue(device.installedPackages.contains(VirtualAppId.BROWSER_BRAVE.packageName))
    }

    @Test
    fun `storage breakdown computes free space and used fraction safely`() {
        val breakdown = StorageBreakdown(
            systemMb = 2400f,
            appsMb = 400f,
            mediaAndDocsMb = 500f,
            cacheMb = 100f,
            totalUsedMb = 3400f,
            totalQuotaMb = 32768f
        )
        assertEquals(29368f, breakdown.freeMb, 0.1f)
        assertTrue(breakdown.usedFraction in 0.05f..0.20f)
    }

    @Test
    fun `customization enums support android 5 to 16 and brand presets`() {
        assertEquals(VirtualAndroidVersion.ANDROID_5, VirtualAndroidVersion.fromApi(22))
        assertEquals(VirtualAndroidVersion.ANDROID_10, VirtualAndroidVersion.fromApi(29))
        assertEquals(VirtualAndroidVersion.ANDROID_15, VirtualAndroidVersion.fromApi(35))
        assertEquals(VirtualAndroidVersion.ANDROID_16, VirtualAndroidVersion.fromApi(36))
        assertEquals(ResolutionPreset.FHD_1080, ResolutionPreset.fromKey("FHD_1080"))
        assertEquals(AccentPaletteOption.CYAN, AccentPaletteOption.fromKey("UNKNOWN"))
        assertEquals(SmoothnessMode.ECO_LITE, SmoothnessMode.fromKey("ECO_LITE"))
        assertTrue(VirtualAppCatalog.allApps.size >= 12)

        val brandNames = DeviceBrandCatalog.brands.map { it.brand }
        assertTrue("Samsung" in brandNames)
        assertTrue("Oppo" in brandNames)
        assertTrue("Vivo" in brandNames)
    }

    @Test
    fun `browser user agent reflects customized brand model and android version`() {
        val samsungVm = VirtualDeviceEntity(
            name = "My S25",
            manufacturer = "Samsung",
            deviceModel = "Galaxy S25 Ultra",
            deviceModelCode = "SM-S938B",
            androidVersionApi = 28, // Android 9
            buildNumber = "PQ3A.190801.001"
        )
        val ver9 = VirtualAndroidVersion.fromApi(samsungVm.androidVersionApi)
        val chromeUa = buildUserAgent(samsungVm, ver9, VirtualBrowserEngine.CHROME)
        assertTrue(chromeUa.contains("Android 9"))
        assertTrue(chromeUa.contains("SM-S938B"))
        assertTrue(chromeUa.contains("Chrome/"))

        val samsungNetUa = buildUserAgent(samsungVm, ver9, VirtualBrowserEngine.SAMSUNG)
        assertTrue(samsungNetUa.contains("SamsungBrowser/"))

        val firefoxUa = buildUserAgent(samsungVm, ver9, VirtualBrowserEngine.FIREFOX)
        assertTrue(firefoxUa.contains("Firefox/"))

        val braveUa = buildUserAgent(samsungVm, ver9, VirtualBrowserEngine.BRAVE)
        assertTrue(braveUa.contains("Brave/"))
    }

    @Test
    fun `multi device sync state and browser commands carry distinct vm context`() {
        val state = MultiSessionState(
            runningVmIds = listOf(1L, 2L, 3L),
            runtimes = mapOf(
                1L to RuntimeOsState(selectedVmId = 1L),
                2L to RuntimeOsState(selectedVmId = 2L),
                3L to RuntimeOsState(selectedVmId = 3L)
            ),
            syncAllEnabled = true,
            masterVmId = 1L
        )
        assertEquals(3, state.runningVmIds.size)
        assertTrue(state.syncAllEnabled)

        val cmd = MultiSyncCommand.NavigateUrl(sourceVmId = 1L, url = "https://mydevice.io")
        assertEquals(1L, cmd.sourceVmId)
        assertEquals("https://mydevice.io", cmd.url)
    }
}
