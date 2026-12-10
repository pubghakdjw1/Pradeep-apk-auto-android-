package com.example

import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.AccentPaletteOption
import com.example.model.DeviceBrandCatalog
import com.example.model.FormFieldCategory
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.SmoothnessMode
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.ui.virtualapps.buildUserAgent
import com.example.viewmodel.BrowserTabState
import com.example.viewmodel.MultiSessionState
import com.example.viewmodel.RuntimeOsState
import com.example.viewmodel.WorkerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    @Test
    fun `multi device worker queue supports 8 plus concurrent vms with paused and error status`() {
        val ids = (1L..10L).toList()
        val runtimes = ids.associateWith { id ->
            when (id) {
                4L -> RuntimeOsState(
                    selectedVmId = id,
                    workerStatus = WorkerStatus.PAUSED,
                    workerActivity = "Paused by user",
                    browserUrl = "https://mydevice.io"
                )
                7L -> RuntimeOsState(
                    selectedVmId = id,
                    workerStatus = WorkerStatus.ERROR,
                    workerActivity = "Error: ERR_TIMED_OUT",
                    workerError = "ERR_TIMED_OUT",
                    browserUrl = "https://mydevice.io"
                )
                else -> RuntimeOsState(
                    selectedVmId = id,
                    workerStatus = WorkerStatus.WORKING,
                    workerActivity = "Loaded https://mydevice.io",
                    browserUrl = "https://mydevice.io"
                )
            }
        }
        val session = MultiSessionState(
            runningVmIds = ids,
            runtimes = runtimes,
            syncAllEnabled = true,
            focusedVmId = 1L,
            masterVmId = 1L
        )
        assertEquals(10, session.runningVmIds.size)
        assertEquals(1L, session.focusedVmId)
        assertEquals(WorkerStatus.PAUSED, session.runtimes[4L]?.workerStatus)
        assertEquals(WorkerStatus.ERROR, session.runtimes[7L]?.workerStatus)
        assertEquals("ERR_TIMED_OUT", session.runtimes[7L]?.workerError)
        assertEquals("https://mydevice.io", session.runtimes[10L]?.browserUrl)
    }

    @Test
    fun `unique persona generator creates distinct emails and phones across 12 devices`() {
        val personas = (1..12).map { idx ->
            VirtualIdentityCatalog.generateUniquePersona(seedOffset = idx * 3)
        }
        val uniqueEmails = personas.map { it.email }.toSet()
        val uniquePhones = personas.map { it.phone }.toSet()
        val uniqueUsernames = personas.map { it.username }.toSet()

        assertEquals(12, uniqueEmails.size)
        assertEquals(12, uniquePhones.size)
        assertEquals(12, uniqueUsernames.size)
        assertTrue(personas.all { it.firstName.isNotBlank() && it.lastName.isNotBlank() && it.pinCode.length == 6 })
    }

    @Test
    fun `smart unique sync sends unique persona identity per vm while mirroring password and otp`() {
        val vm1 = VirtualDeviceEntity(
            id = 1L,
            name = "VM 1",
            personaFirstName = "Ram",
            personaLastName = "Sharma",
            personaEmail = "ram.sharma101@gmail.com",
            personaPhone = "9811111111",
            personaPassword = "Pass@101!"
        )
        val vm2 = VirtualDeviceEntity(
            id = 2L,
            name = "VM 2",
            personaFirstName = "Priya",
            personaLastName = "Patel",
            personaEmail = "priya.patel202@gmail.com",
            personaPhone = "9722222222",
            personaPassword = "Pass@202!"
        )

        // Smart Unique mode: personal fields get target VM's persona; password/OTP copy identically
        val vm2Email = VirtualIdentityCatalog.resolveSyncedInputValue(
            targetVm = vm2,
            sourceVmId = 1L,
            category = FormFieldCategory.EMAIL,
            rawTypedValue = "ram.sharma101@gmail.com",
            syncMode = SyncInputMode.SMART_UNIQUE
        )
        assertEquals("priya.patel202@gmail.com", vm2Email)

        val vm2First = VirtualIdentityCatalog.resolveSyncedInputValue(
            targetVm = vm2,
            sourceVmId = 1L,
            category = FormFieldCategory.FIRST_NAME,
            rawTypedValue = "Ram",
            syncMode = SyncInputMode.SMART_UNIQUE
        )
        assertEquals("Priya", vm2First)

        val vm2Password = VirtualIdentityCatalog.resolveSyncedInputValue(
            targetVm = vm2,
            sourceVmId = 1L,
            category = FormFieldCategory.PASSWORD,
            rawTypedValue = "SecretPass#99",
            syncMode = SyncInputMode.SMART_UNIQUE
        )
        assertEquals("SecretPass#99", vm2Password)

        // Exact Same mode: mirrors raw value to all VMs
        val vm2ExactEmail = VirtualIdentityCatalog.resolveSyncedInputValue(
            targetVm = vm2,
            sourceVmId = 1L,
            category = FormFieldCategory.EMAIL,
            rawTypedValue = "shared@company.com",
            syncMode = SyncInputMode.EXACT_SAME
        )
        assertEquals("shared@company.com", vm2ExactEmail)

        // Per-field override forces unique or same regardless of global mode
        val vm2ForcedUniqueInExactMode = VirtualIdentityCatalog.resolveSyncedInputValue(
            targetVm = vm2,
            sourceVmId = 1L,
            category = FormFieldCategory.EMAIL,
            rawTypedValue = "ram.sharma101@gmail.com",
            syncMode = SyncInputMode.EXACT_SAME,
            perFieldUniqueOverride = true
        )
        assertNotEquals("ram.sharma101@gmail.com", vm2ForcedUniqueInExactMode)
        assertEquals("priya.patel202@gmail.com", vm2ForcedUniqueInExactMode)
    }

    @Test
    fun `every supported country provides at least 100 unique names and localized details`() {
        IdentityCountry.entries.forEach { country ->
            val count = VirtualIdentityCatalog.firstNameCountForCountry(country)
            assertTrue("Expected >= 100 first names for ${country.displayName}, got $count", count >= 100)

            val generated = (1..10).map { offset ->
                VirtualIdentityCatalog.generateUniquePersona(seedOffset = offset, country = country)
            }
            assertTrue(generated.all { it.country == country.displayName })
            assertTrue(generated.all { it.city.isNotBlank() && it.state.isNotBlank() && it.pinCode.isNotBlank() })
            assertEquals(10, generated.map { it.email }.toSet().size)
            assertEquals(10, generated.map { it.phone }.toSet().size)
        }

        val pkPersona = VirtualIdentityCatalog.generateUniquePersona(country = IdentityCountry.PAKISTAN)
        assertEquals("Pakistan", pkPersona.country)
        assertTrue(pkPersona.phone.startsWith("03"))
    }

    @Test
    fun `per device clipboard paste prefers target vm own copied text and falls back safely`() {
        assertEquals(
            "vm2_temp@10minutemail.com",
            VirtualIdentityCatalog.resolveClipboardForPaste(
                targetVmClipboard = "vm2_temp@10minutemail.com",
                fallbackClipboard = "vm1_temp@10minutemail.com"
            )
        )
        assertEquals(
            "vm1_temp@10minutemail.com",
            VirtualIdentityCatalog.resolveClipboardForPaste(
                targetVmClipboard = "",
                fallbackClipboard = "vm1_temp@10minutemail.com"
            )
        )
    }

    @Test
    fun `multi tab state and copy paste sync commands preserve tab ids`() {
        val tab1 = BrowserTabState(tabId = "tab-1", title = "Signup", url = "https://example.com")
        val tab2 = BrowserTabState(tabId = "tab-2", title = "10MinMail", url = "https://10minutemail.com")
        val runtime = RuntimeOsState(
            selectedVmId = 1L,
            browserTabs = listOf(tab1, tab2),
            activeTabId = "tab-2",
            virtualClipboard = "abc@10minutemail.com"
        )
        assertEquals(2, runtime.browserTabs.size)
        assertEquals("tab-2", runtime.activeTabId)
        assertEquals("abc@10minutemail.com", runtime.virtualClipboard)

        val openCmd = MultiSyncCommand.OpenBrowserTab(
            sourceVmId = 1L,
            tabId = "tab-3",
            url = "https://temp-mail.org"
        )
        assertEquals("tab-3", openCmd.tabId)

        val pasteCmd = MultiSyncCommand.SmartPasteSync(
            sourceVmId = 1L,
            selectorHint = "input[name='email']",
            category = FormFieldCategory.EMAIL,
            fallbackClipboard = "fallback@mail.com",
            tabId = "tab-1"
        )
        assertEquals("tab-1", pasteCmd.tabId)
        assertEquals("fallback@mail.com", pasteCmd.fallbackClipboard)
    }
}
