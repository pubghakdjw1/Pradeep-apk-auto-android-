package com.example

import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.AccentPaletteOption
import com.example.model.DeviceBrandCatalog
import com.example.model.FormFieldCategory
import com.example.model.GmsVersionPreset
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.PlayStoreVersionPreset
import com.example.model.ResolutionPreset
import com.example.model.SmoothnessMode
import com.example.model.SyncDelayPreset
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.network.ProxyParser
import com.example.network.VmProxyHealthService
import com.example.network.VmProxyNetworkPool
import com.example.network.VmVpnProtocol
import com.example.ui.virtualapps.buildAudioStreamGuardJs
import com.example.ui.virtualapps.buildBrowserClientHints
import com.example.ui.virtualapps.buildFingerprintShimJs
import com.example.ui.virtualapps.buildUserAgent
import com.example.ui.virtualapps.extractPlayStoreAppDetails
import com.example.ui.virtualapps.vmFingerprintSignature
import com.example.viewmodel.BrowserTabState
import com.example.viewmodel.DroidSpaceViewModel
import com.example.viewmodel.MultiSessionState
import com.example.viewmodel.RuntimeOsState
import com.example.viewmodel.WorkerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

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

    @Test
    fun `staggered sync delay produces bounded non-simultaneous random delays per device`() {
        assertEquals(SyncDelayPreset.FAST_2_4, SyncDelayPreset.INSTANT.next())
        assertEquals(SyncDelayPreset.MEDIUM_2_10, SyncDelayPreset.FAST_2_4.next())
        assertEquals(SyncDelayPreset.SLOW_5_15, SyncDelayPreset.MEDIUM_2_10.next())
        assertEquals(SyncDelayPreset.INSTANT, SyncDelayPreset.SLOW_5_15.next())

        // INSTANT always gives 0ms
        assertEquals(0L, DroidSpaceViewModel.computeRandomVmDelayMs(SyncDelayPreset.INSTANT, 0, 8, 1))

        // 2-10s preset distributes 8 devices into distinct staggered buckets within [2000ms, 10000ms]
        val delays = (0 until 8).map { rank ->
            DroidSpaceViewModel.computeRandomVmDelayMs(
                preset = SyncDelayPreset.MEDIUM_2_10,
                rank = rank,
                totalTargets = 8,
                waveSalt = 3
            )
        }
        assertTrue(delays.all { it in 2000L..10000L })
        assertEquals(8, delays.toSet().size)

        // BrowserTap preserves DOM path, text, tag, and targetVmId routing
        val tap = MultiSyncCommand.BrowserTap(
            sourceVmId = 1L,
            normX = 0.45f,
            normY = 0.62f,
            selectorHint = "button[type=\"submit\"]",
            domPath = "#signup-form > div:nth-child(4) > button:nth-child(1)",
            targetText = "Create Account",
            targetTag = "BUTTON"
        )
        val targeted = tap.withTargetVm(7L) as MultiSyncCommand.BrowserTap
        assertEquals(7L, targeted.targetVmId)
        assertEquals("Create Account", targeted.targetText)
        assertEquals("BUTTON", targeted.targetTag)
        assertEquals("#signup-form > div:nth-child(4) > button:nth-child(1)", targeted.domPath)
    }

    @Test
    fun `country selection aligns timezone offset locale headers and gps coordinates per vm`() {
        val usVm = VirtualDeviceEntity(
            id = 1L,
            name = "US Node",
            personaCountry = "United States",
            personaCity = "New York",
            personaState = "NY"
        )
        val usChicagoVm = VirtualDeviceEntity(
            id = 2L,
            name = "US Central",
            personaCountry = "United States",
            personaCity = "Chicago",
            personaState = "IL"
        )
        val inVm1 = VirtualDeviceEntity(
            id = 3L,
            name = "India 1",
            personaCountry = "India",
            personaCity = "Bengaluru",
            personaState = "Karnataka"
        )
        val inVm2 = VirtualDeviceEntity(
            id = 4L,
            name = "India 2",
            personaCountry = "India",
            personaCity = "Bengaluru",
            personaState = "Karnataka"
        )
        val pkVm = VirtualDeviceEntity(
            id = 5L,
            name = "PK Node",
            personaCountry = "Pakistan",
            personaCity = "Lahore",
            personaState = "Punjab"
        )

        val fixedWinterMs = 1768478400000L // Jan 15, 2026 UTC (standard time, deterministic)
        val usGeo = VirtualIdentityCatalog.resolveGeoTimezone(usVm, fixedWinterMs)
        val chicagoGeo = VirtualIdentityCatalog.resolveGeoTimezone(usChicagoVm, fixedWinterMs)
        val inGeo1 = VirtualIdentityCatalog.resolveGeoTimezone(inVm1, fixedWinterMs)
        val inGeo2 = VirtualIdentityCatalog.resolveGeoTimezone(inVm2, fixedWinterMs)
        val pkGeo = VirtualIdentityCatalog.resolveGeoTimezone(pkVm, fixedWinterMs)

        assertEquals("America/New_York", usGeo.timeZoneId)
        assertEquals(-300, usGeo.utcOffsetMinutes)
        assertEquals("UTC-5", usGeo.gmtLabel)
        assertEquals("en-US", usGeo.jsLocaleTag)
        assertTrue(usGeo.latitude in 40.0..41.5 && usGeo.longitude in -74.5..-73.5)

        assertEquals("America/Chicago", chicagoGeo.timeZoneId)
        assertEquals(-360, chicagoGeo.utcOffsetMinutes)

        assertEquals("Asia/Kolkata", inGeo1.timeZoneId)
        assertEquals(330, inGeo1.utcOffsetMinutes)
        assertEquals("UTC+5:30", inGeo1.gmtLabel)
        assertTrue(inGeo1.latitude in 12.5..13.5 && inGeo1.longitude in 77.0..78.0)

        // Two VMs in the same city get slightly distinct GPS coordinates
        assertTrue(inGeo1.latitude != inGeo2.latitude || inGeo1.longitude != inGeo2.longitude)

        assertEquals("Asia/Karachi", pkGeo.timeZoneId)
        assertEquals(300, pkGeo.utcOffsetMinutes)
        assertEquals("UTC+5", pkGeo.gmtLabel)

        val hints = buildBrowserClientHints(pkVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME)
        assertEquals("en-PK,en-GB;q=0.9,en;q=0.8", hints["Accept-Language"])

        val shim = buildFingerprintShimJs(
            vm = pkVm,
            ver = VirtualAndroidVersion.ANDROID_15,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(pkVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME)
        )
        assertTrue(shim.contains("\"Asia/Karachi\""))
        assertTrue(shim.contains("navigator, 'geolocation'"))
        assertTrue(shim.contains("Date.prototype.getTimezoneOffset"))
    }

    @Test
    fun `anti detect shim isolates storage per vm and supports desktop mode ua and client hints`() {
        val vmA = VirtualDeviceEntity(
            id = 3L,
            name = "Worker 3",
            batteryLevel = 74,
            isCharging = true,
            personaCountry = "United Kingdom",
            personaCity = "London"
        )
        val vmB = VirtualDeviceEntity(
            id = 4L,
            name = "Worker 4",
            batteryLevel = 42,
            isCharging = false,
            personaCountry = "India",
            personaCity = "Mumbai"
        )
        val ver = VirtualAndroidVersion.ANDROID_14

        val mobileShim = buildFingerprintShimJs(
            vm = vmA,
            ver = ver,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(vmA, ver, VirtualBrowserEngine.CHROME, desktopMode = false),
            desktopMode = false
        )
        assertTrue(mobileShim.contains("ds_vm_3::"))
        assertTrue(mobileShim.contains("CanvasRenderingContext2D"))
        assertTrue(mobileShim.contains("AudioBuffer"))
        assertTrue(mobileShim.contains("getBattery"))
        assertTrue(mobileShim.contains("iceTransportPolicy = 'relay'"))
        assertTrue(mobileShim.contains("iceServers = []"))
        assertTrue(mobileShim.contains("setConfiguration"))
        assertTrue(mobileShim.contains("drawElements"))
        assertTrue(mobileShim.contains("0x8895"))
        assertTrue(mobileShim.contains("maxTouchPoints', () => 5"))
        val guardedHtml = String(
            VmProxyNetworkPool.injectEarlyWebRtcGuard("<html><head><script>init()</script></head></html>".toByteArray())
        )
        assertTrue(guardedHtml.contains("iceServers:[]"))
        assertTrue(guardedHtml.contains("drawElements"))
        assertTrue(guardedHtml.contains("0x8895"))

        val vmBShim = buildFingerprintShimJs(
            vm = vmB,
            ver = ver,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(vmB, ver, VirtualBrowserEngine.CHROME, desktopMode = false),
            desktopMode = false
        )
        assertTrue(vmBShim.contains("ds_vm_4::"))

        val desktopUa = buildUserAgent(vmA, ver, VirtualBrowserEngine.CHROME, desktopMode = true)
        assertTrue(desktopUa.contains("X11; Linux x86_64"))
        assertTrue(!desktopUa.contains("Mobile Safari"))

        val desktopHints = buildBrowserClientHints(vmA, ver, VirtualBrowserEngine.CHROME, desktopMode = true)
        assertEquals("?0", desktopHints["Sec-CH-UA-Mobile"])
        assertEquals("\"Linux\"", desktopHints["Sec-CH-UA-Platform"])

        val desktopShim = buildFingerprintShimJs(
            vm = vmA,
            ver = ver,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = desktopUa,
            desktopMode = true
        )
        assertTrue(desktopShim.contains("1366"))
        assertTrue(desktopShim.contains("maxTouchPoints', () => 0"))
    }

    @Test
    fun `choice submit otp desktop commands and vault export format preserve vm details`() {
        val choice = MultiSyncCommand.SmartChoiceSync(
            sourceVmId = 1L,
            fieldKey = "COUNTRY::select#country",
            selectorHint = "select#country",
            selectedValue = "PK",
            selectedIndex = 2
        ).withTargetVm(5L) as MultiSyncCommand.SmartChoiceSync
        assertEquals(5L, choice.targetVmId)
        assertEquals("PK", choice.selectedValue)

        val submit = MultiSyncCommand.FormSubmitSync(
            sourceVmId = 1L,
            selectorHint = "form#signup"
        ).withTargetVm(6L) as MultiSyncCommand.FormSubmitSync
        assertEquals(6L, submit.targetVmId)

        val otp = MultiSyncCommand.ExtractOtpSync(
            sourceVmId = 1L,
            tabId = "tab_2"
        ).withTargetVm(8L) as MultiSyncCommand.ExtractOtpSync
        assertEquals(8L, otp.targetVmId)
        assertEquals("tab_2", otp.tabId)

        val vms = listOf(
            VirtualDeviceEntity(
                id = 1L,
                name = "VM Alpha",
                personaFirstName = "Aarav",
                personaLastName = "Sharma",
                personaEmail = "aarav@example.com",
                personaCountry = "India",
                personaCity = "Mumbai",
                personaPassword = "Pass@123"
            )
        )
        val runtimes = mapOf(1L to RuntimeOsState(virtualClipboard = "774920"))
        val export = DroidSpaceViewModel.buildAllVaultExportText(vms, runtimes)
        assertTrue(export.contains("VM Alpha"))
        assertTrue(export.contains("aarav@example.com"))
        assertTrue(export.contains("Asia/Kolkata"))
        assertTrue(export.contains("Pass@123"))
        assertTrue(export.contains("774920"))
    }

    @Test
    fun `audio stream guard blocks background audio streams and caps front audio contexts`() {
        val bgGuard = buildAudioStreamGuardJs(allowAudio = false)
        assertTrue(bgGuard.contains("window.__dsAllowAudio = false;"))
        assertTrue(bgGuard.contains("makeVirtualAudioContext"))
        assertTrue(bgGuard.contains("HTMLMediaElement.prototype.play"))
        assertTrue(bgGuard.contains("window.__dsSyncAudioPolicy(window.__dsAllowAudio)"))

        val frontGuard = buildAudioStreamGuardJs(allowAudio = true)
        assertTrue(frontGuard.contains("window.__dsAllowAudio = true;"))
        assertTrue(frontGuard.contains("while (list.length >= 2)"))
    }

    @Test
    fun `proxy parser per vm vpn routing and js bridge handle http socks4 socks5 and orbot configs`() {
        val raw = """
            # comment line
            198.51.100.10:8080
            socks5://user1:pass1@203.0.113.20:1080
            192.0.2.30:3128:admin:secret99
            https://203.0.113.40:443
            tor://127.0.0.1:9050
            socks4://198.51.100.77:1080
        """.trimIndent()
        val parsed = ProxyParser.parseLines(raw)
        assertEquals(6, parsed.size)
        assertEquals(VmVpnProtocol.HTTP, parsed[0].protocol)
        assertEquals("198.51.100.10", parsed[0].host)
        assertEquals(8080, parsed[0].port)

        assertEquals(VmVpnProtocol.SOCKS5, parsed[1].protocol)
        assertEquals("user1", parsed[1].username)
        assertEquals("pass1", parsed[1].password)

        assertEquals("admin", parsed[2].username)
        assertEquals("secret99", parsed[2].password)
        assertEquals(VmVpnProtocol.HTTPS, parsed[3].protocol)
        assertEquals(VmVpnProtocol.ORBOT_TOR, parsed[4].protocol)
        assertEquals(VmVpnProtocol.SOCKS4, parsed[5].protocol)

        val vmSocks = VirtualDeviceEntity(
            id = 9L,
            name = "Tor Node",
            vpnEnabled = true,
            vpnProtocol = VmVpnProtocol.ORBOT_TOR.key,
            vpnHost = "127.0.0.1",
            vpnPort = 9050,
            vpnUsername = "ds_vm_9",
            vpnPassword = "tor_9",
            vpnExitIp = "185.220.101.4",
            vpnExitCountry = "DE",
            vpnStatusLabel = "Verified"
        )
        assertTrue(vmSocks.hasActiveVpnRoute)
        val client = VmProxyNetworkPool.clientForVm(vmSocks)
        assertTrue(client != null)

        val vmSocks4 = VirtualDeviceEntity(
            id = 10L,
            name = "Socks4 Node",
            vpnEnabled = true,
            vpnProtocol = VmVpnProtocol.SOCKS4.key,
            vpnHost = "198.51.100.77",
            vpnPort = 1080
        )
        val socks4Client = VmProxyNetworkPool.clientForVm(vmSocks4)
        assertTrue(socks4Client != null)

        val bridgeShim = com.example.ui.virtualapps.buildVpnNetworkBridgeJs(vpnActive = true)
        assertTrue(bridgeShim.contains("window.__dsVpnActive = true;"))
        assertTrue(bridgeShim.contains("proxyHttpAsync"))
        assertTrue(bridgeShim.contains("XMLHttpRequest"))
        assertTrue(bridgeShim.contains("serviceWorker"))

        assertEquals("SGVsbG8=", VmProxyNetworkPool.encodeBase64("Hello".toByteArray()))

        val preflightHeaders = VmProxyNetworkPool.buildCorsPreflightHeaders(
            mapOf("Origin" to "https://whatismyipaddress.com", "Access-Control-Request-Headers" to "Content-Type")
        )
        assertEquals("https://whatismyipaddress.com", preflightHeaders["Access-Control-Allow-Origin"])
        assertTrue(preflightHeaders["Access-Control-Allow-Methods"]?.contains("POST") == true)

        val export = DroidSpaceViewModel.buildAllVaultExportText(
            listOf(vmSocks),
            mapOf(9L to RuntimeOsState(virtualClipboard = "991122"))
        )
        assertTrue(export.contains("185.220.101.4"))
        assertTrue(export.contains("ORBOT_TOR"))

        assertEquals("GB", VmProxyHealthService.normalizeCountryIso("uk"))
        assertEquals("US", VmProxyHealthService.normalizeCountryIso("US"))
        val geoJson = """{"data":[{"ip":"104.22.10.5","port":"8080","protocols":["http"]},{"ip":"45.10.20.30","port":1080,"protocols":["socks5"]},{"ip":"198.51.100.88","port":"1080","protocols":["socks4"]}]}"""
        val geoParsed = VmProxyHealthService.parseGeonodeJson(geoJson)
        assertEquals(3, geoParsed.size)
        assertEquals(VmVpnProtocol.HTTP, geoParsed[0].protocol)
        assertEquals(VmVpnProtocol.SOCKS5, geoParsed[1].protocol)
        assertEquals(VmVpnProtocol.SOCKS4, geoParsed[2].protocol)
    }

    @Test
    fun `play store gms core 2020 to 2026 presets gsf id and custom app storage behave accurately`() {
        assertEquals(GmsVersionPreset.GMS_25_08, GmsVersionPreset.recommendedForApi(35))
        assertEquals(GmsVersionPreset.GMS_21_48, GmsVersionPreset.recommendedForApi(25))
        assertEquals(GmsVersionPreset.GMS_20_47, GmsVersionPreset.recommendedForApi(23))
        assertEquals(GmsVersionPreset.GMS_23_48, GmsVersionPreset.fromVersionName("23.48.16"))

        val gsf1 = VirtualIdentityCatalog.generateGsfIdHex()
        val gsf2 = VirtualIdentityCatalog.generateGsfIdHex()
        assertEquals(16, gsf1.length)
        assertEquals(16, gsf2.length)
        assertTrue(gsf1.all { it in '0'..'9' || it in 'A'..'F' })
        assertNotEquals(gsf1, gsf2)

        assertTrue(VirtualAppCatalog.popularCloudApps.size >= 10)
        assertTrue(VirtualAppCatalog.defaultInstalledPackagesCsv.contains(VirtualAppId.PLAY_STORE.packageName))
        assertTrue(VirtualAppCatalog.defaultInstalledPackagesCsv.contains(VirtualAppId.PLAY_SERVICES.packageName))

        assertEquals("https://web.telegram.org", VirtualAppCatalog.normalizeLaunchUrl("web.telegram.org"))
        assertEquals("https://play.google.com/store", VirtualAppCatalog.normalizeLaunchUrl(""))
        assertEquals("https://example.org", VirtualAppCatalog.normalizeLaunchUrl("https://example.org"))

        val customApp = VirtualInstalledAppEntity(
            vmId = 1L,
            appName = "Telegram",
            packageName = "org.telegram.messenger",
            launchUrl = "https://web.telegram.org/k/",
            category = "Social",
            storageMb = 88,
            ramMb = 140
        )
        val device = VirtualDeviceEntity(id = 1L, name = "VM 1", androidVersionApi = 35, storageQuotaGb = 64)
        val baseAppsMb = device.installedPackages.sumOf { pkg ->
            VirtualAppId.fromPackage(pkg)?.let { VirtualAppCatalog.specFor(it).storageMb } ?: 0
        }
        assertEquals(88, customApp.storageMb)
        assertTrue(baseAppsMb > 0)
    }

    @Test
    fun `intent fallback extraction and hardened browser shim support google verification flows`() {
        val intentWithFallback = "intent://check#Intent;scheme=https;package=com.google.android.gms;S.browser_fallback_url=https%3A%2F%2Faccounts.google.com%2Flifecycle%2Ffallback%3Fstep%3D2;end"
        assertEquals(
            "https://accounts.google.com/lifecycle/fallback?step=2",
            com.example.ui.virtualapps.extractIntentFallbackUrl(intentWithFallback)
        )

        val intentNoFallback = "intent://devicecheck#Intent;scheme=gms;package=com.google.android.gms;end"
        assertEquals(null, com.example.ui.virtualapps.extractIntentFallbackUrl(intentNoFallback))

        val vm = VirtualDeviceEntity(id = 2L, name = "Auth VM")
        val shim = buildFingerprintShimJs(
            vm = vm,
            ver = VirtualAndroidVersion.ANDROID_15,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(vm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME, desktopMode = false)
        )
        assertTrue(shim.contains("Not A(Brand"))
        assertTrue(shim.contains("ks.startsWith(pref) ? ks : (pref + ks)"))
        assertTrue(shim.contains("return new OrigDTF('en-US', nextOpts);"))
        assertTrue(shim.contains("__dsGmsConfig"))
    }

    @Test
    fun `gms and play store support 2018 to 2026 presets legacy vms and play details extraction`() {
        // Every year 2018-2026 covered for both GMS Core and Play Store
        assertEquals(9, GmsVersionPreset.entries.size)
        assertEquals(9, PlayStoreVersionPreset.entries.size)
        assertEquals(GmsVersionPreset.GMS_14_7, GmsVersionPreset.recommendedForApi(22))
        assertEquals(GmsVersionPreset.GMS_26_06, GmsVersionPreset.recommendedForApi(36))
        assertEquals("14.7.99", GmsVersionPreset.GMS_14_7.versionName)
        assertEquals("12.9.12-all", PlayStoreVersionPreset.PS_12_9.versionName)
        assertEquals("49.4.21-31", PlayStoreVersionPreset.PS_49_4.versionName)

        // Legacy VM missing vending/gms in CSV still receives Play Store & Play Services
        val legacyVm = VirtualDeviceEntity(
            name = "Legacy VM",
            installedPackagesCsv = "com.virtual.files,com.virtual.settings"
        )
        assertTrue(legacyVm.installedPackages.contains(VirtualAppId.PLAY_STORE.packageName))
        assertTrue(legacyVm.installedPackages.contains(VirtualAppId.PLAY_SERVICES.packageName))

        // market:// URI & Play Store app page extraction
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.whatsapp",
            com.example.ui.virtualapps.extractIntentFallbackUrl("market://details?id=com.whatsapp")
        )
        val detected = extractPlayStoreAppDetails(
            "https://play.google.com/store/apps/details?id=org.telegram.messenger&hl=en",
            "Telegram - Apps on Google Play"
        )
        assertEquals("org.telegram.messenger", detected?.packageName)
        assertEquals("Telegram", detected?.appName)
    }

    @Test
    fun `ipv4 first dns ordering and direct internet signature fallback behave accurately`() {
        val ipv6 = InetAddress.getByAddress(
            "play.google.com",
            byteArrayOf(0x20, 0x01, 0x48, 0x60, 0x48, 0x28, 0x07, 0x00, 0, 0, 0, 0, 0, 0, 0, 0)
        )
        val ipv4 = InetAddress.getByAddress(
            "play.google.com",
            byteArrayOf(142.toByte(), 250.toByte(), 183.toByte(), 46.toByte())
        )
        val sorted = VmProxyNetworkPool.sortAddressesIpv4First(listOf(ipv6, ipv4))
        assertTrue(sorted.first() is Inet4Address)
        assertEquals("142.250.183.46", sorted.first().hostAddress)
        assertEquals("X-DroidSpace-Tunnel-Error", VmProxyNetworkPool.TUNNEL_ERROR_HEADER)

        val orbotVm = VirtualDeviceEntity(
            id = 5L,
            name = "Galaxy S25 Lab",
            vpnEnabled = true,
            vpnProtocol = VmVpnProtocol.ORBOT_TOR.key,
            vpnHost = "127.0.0.1",
            vpnPort = 9050
        )
        val directVm = orbotVm.copy(vpnEnabled = false, vpnStatusLabel = "Direct")
        assertTrue(orbotVm.hasActiveVpnRoute)
        assertFalse(directVm.hasActiveVpnRoute)
        assertNotEquals(
            vmFingerprintSignature(orbotVm, VirtualBrowserEngine.CHROME, false),
            vmFingerprintSignature(directVm, VirtualBrowserEngine.CHROME, false)
        )
    }
}
