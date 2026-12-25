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
import com.example.network.BackgroundPoolSnapshot
import com.example.network.BackgroundProxyPingPool
import com.example.network.LiveExitGeoRegistry
import com.example.network.LiveVmProxyEndpointRegistry
import com.example.network.OpenSourceVpnProvider
import com.example.network.OpenSourceVpnProviders
import com.example.network.OpenVpnProtocolUtils
import com.example.network.ParsedOvpnConfig
import com.example.network.ParsedProxyEndpoint
import com.example.network.ProxyParser
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnStateHolder
import com.example.network.VerifiedIpResult
import com.example.network.VmProxyHealthService
import com.example.network.VmProxyNetworkPool
import com.example.network.VmVpnProtocol
import com.example.network.VpnGateServer
import com.example.network.WireGuardCrypto
import com.example.ui.virtualapps.BrowserFormScripts
import com.example.ui.virtualapps.buildAudioStreamGuardJs
import com.example.ui.virtualapps.buildBrowserClientHints
import com.example.ui.virtualapps.buildFingerprintShimJs
import com.example.ui.virtualapps.buildUserAgent
import com.example.ui.virtualapps.extractPlayStoreAppDetails
import com.example.ui.virtualapps.shouldHardReloadWebView
import com.example.ui.virtualapps.vmFingerprintSignature
import com.example.viewmodel.BrowserTabState
import com.example.viewmodel.DroidSpaceViewModel
import com.example.viewmodel.MultiSessionState
import com.example.viewmodel.RuntimeOsState
import com.example.viewmodel.WorkerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `wireguard rfc7748 x25519 blake2s chacha20poly1305 and warp initiation work accurately`() {
        // RFC 7748 Section 6.1 Curve25519 official test vector:
        // Alice priv = 77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a
        // Alice pub  = 8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a
        fun hexToBytes(hex: String): ByteArray =
            hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        fun bytesToHex(b: ByteArray): String =
            b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        val alicePriv = hexToBytes("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val alicePub = WireGuardCrypto.publicKey(alicePriv)
        assertEquals(
            "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a",
            bytesToHex(alicePub)
        )

        // RFC 7693 Appendix B BLAKE2s("abc") -> 508c5e8c327c14e2e1a72ba34eeb452f37458b209ed63a294d999b4c86675982
        val b2s = WireGuardCrypto.blake2s("abc".toByteArray(Charsets.US_ASCII))
        assertEquals(
            "508c5e8c327c14e2e1a72ba34eeb452f37458b209ed63a294d999b4c86675982",
            bytesToHex(b2s)
        )

        // RFC 8439 ChaCha20-Poly1305 AEAD round-trip + tamper detection
        val key = ByteArray(32) { (it + 1).toByte() }
        val nonce = WireGuardCrypto.wireguardNonce(42L)
        val aad = "wg-aad".toByteArray()
        val msg = "Cloudflare WARP WireGuard payload".toByteArray()
        val sealed = WireGuardCrypto.aeadEncrypt(key, nonce, msg, aad)
        assertEquals(msg.size + 16, sealed.size)
        assertEquals("Cloudflare WARP WireGuard payload", String(WireGuardCrypto.aeadDecrypt(key, nonce, sealed, aad)!!))
        val tampered = sealed.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        assertEquals(null, WireGuardCrypto.aeadDecrypt(key, nonce, tampered, aad))

        // WireGuard initiation packet layout (148 bytes, type 1, 3-byte WARP reserved header)
        val serverPriv = hexToBytes("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val serverPub = WireGuardCrypto.publicKey(serverPriv)
        val reserved = byteArrayOf(0x11, 0x22, 0x33)
        val (pkt, hs) = WireGuardCrypto.createInitiation(
            clientPriv = alicePriv,
            serverPub = serverPub,
            reserved3 = reserved,
            senderIndex = 0x12345678,
            timestamp12 = ByteArray(12) { 1 }
        )
        assertEquals(148, pkt.size)
        assertEquals(0x01.toByte(), pkt[0])
        assertEquals(0x11.toByte(), pkt[1])
        assertEquals(0x22.toByte(), pkt[2])
        assertEquals(0x33.toByte(), pkt[3])
        assertEquals(32, hs.chainingKey.size)
    }

    @Test
    fun `warp json vpngate csv ranking and vpnbook html scraping support auto country failover`() {
        val warpJson = """
            {
              "config": {
                "client_id": "ESIz",
                "interface": { "addresses": { "v4": "172.16.0.2/32" } },
                "peers": [{
                  "public_key": "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=",
                  "endpoint": { "v4": "162.159.193.5:2408" }
                }]
              }
            }
        """.trimIndent()
        val warpConfigs = OpenSourceVpnProviders.parseWarpRegistrationResponse(warpJson, "testPriv==")
        assertTrue(warpConfigs.isNotEmpty())
        assertEquals("172.16.0.2", warpConfigs.first().clientAddressV4)
        assertEquals("162.159.193.5", warpConfigs.first().endpointHost)
        assertEquals(2408, warpConfigs.first().endpointPort)
        assertEquals(0x11.toByte(), warpConfigs.first().reservedBytes[0])

        val sampleOvpn = """
            client
            proto tcp
            remote 203.0.113.50 443
            cipher AES-128-CBC
            auth SHA1
            auth-user-pass
            <ca>
            -----BEGIN CERTIFICATE-----
            MIICdummyCA==
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()
        val parsedOvpn = OpenVpnProtocolUtils.parseOvpnConfig(sampleOvpn)!!
        assertEquals("203.0.113.50", parsedOvpn.remoteHost)
        assertEquals(443, parsedOvpn.remotePort)
        assertTrue(parsedOvpn.useTcp)
        assertTrue(parsedOvpn.requiresUserPass)

        val ovpnB64 = java.util.Base64.getEncoder().encodeToString(sampleOvpn.toByteArray())
        val csv = """
            *vpn_servers
            #HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64
            vpn-jp,198.51.100.1,900000,18,120000000,Japan,JP,12,1000,50,1000,2wk,Admin,,$ovpnB64
            vpn-us,203.0.113.2,800000,45,90000000,United States,US,8,1000,40,1000,2wk,Admin,,$ovpnB64
            vpn-kr,192.0.2.3,700000,22,80000000,Korea Republic of,KR,5,1000,20,1000,2wk,Admin,,$ovpnB64
        """.trimIndent()
        val servers = OpenSourceVpnProviders.parseVpnGateCsv(csv)
        assertEquals(3, servers.size)
        val rankedUs = OpenSourceVpnProviders.rankVpnGateServers(servers, "US")
        assertEquals("US", rankedUs[0].countryShort)
        // Auto-failover keeps other available countries ready behind preferred country
        assertEquals(3, rankedUs.size)
        assertEquals("JP", rankedUs[1].countryShort)

        val rankedAuto = OpenSourceVpnProviders.rankVpnGateServers(servers, null)
        assertEquals("JP", rankedAuto[0].countryShort)

        val vpnBookHtml = """
            <a href="/free-openvpn-account/vpnbook-openvpn-de4.zip">DE4</a>
            <a href="/free-openvpn-account/vpnbook-openvpn-jp99.zip">JP99</a>
            <li>Username: <strong>vpnbook</strong></li>
            <li>Password: <strong>a7b9x2m</strong></li>
        """.trimIndent()
        val bookCatalog = OpenSourceVpnProviders.parseVpnBookHtml(vpnBookHtml)
        assertEquals("a7b9x2m", bookCatalog.detectedPassword)
        assertTrue(bookCatalog.servers.any { it.id == "de4" && it.countryCode == "DE" })
        assertTrue(bookCatalog.servers.any { it.id == "jp99" })

        val push = OpenVpnProtocolUtils.parsePushReply(
            "PUSH_REPLY,route 10.8.0.1,ifconfig 10.211.1.14 255.255.0.0,dhcp-option DNS 1.1.1.1,cipher AES-256-GCM"
        )
        assertEquals("10.211.1.14", push.localIp)
        assertEquals(16, push.prefixLength)
        assertEquals(listOf("1.1.1.1"), push.dnsServers)
        assertEquals("AES-256-GCM", push.negotiatedCipher)

        val prfOut = OpenVpnProtocolUtils.openVpnPrf(
            secret = ByteArray(48) { it.toByte() },
            label = "OpenVPN key expansion",
            clientSeed = ByteArray(32) { 1 },
            serverSeed = ByteArray(32) { 2 },
            clientSid = ByteArray(8) { 3 },
            serverSid = ByteArray(8) { 4 },
            outLen = 256
        )
        assertEquals(256, prfOut.size)
        assertEquals(OpenSourceVpnProvider.CLOUDFLARE_WARP, OpenSourceVpnProvider.fromKey("CLOUDFLARE_WARP"))
    }

    @Test
    fun `ten open source vpn engines parsers and leap config extraction work accurately`() {
        // 10 open-source engines + AUTO_ALL = 11 entries with unique keys
        assertEquals(11, OpenSourceVpnProvider.entries.size)
        assertEquals(11, OpenSourceVpnProvider.entries.map { it.key }.toSet().size)
        assertEquals(OpenSourceVpnProvider.RISEUP_VPN, OpenSourceVpnProvider.fromKey("RISEUP_VPN"))
        assertEquals(OpenSourceVpnProvider.CALYX_VPN, OpenSourceVpnProvider.fromKey("CALYX_VPN"))
        assertEquals(OpenSourceVpnProvider.VPNGATE_MIRROR, OpenSourceVpnProvider.fromKey("VPNGATE_MIRROR"))
        assertEquals(OpenSourceVpnProvider.AUTO_OVPN, OpenSourceVpnProvider.fromKey("AUTO_OVPN"))
        assertEquals(OpenSourceVpnProvider.IPSPEED_VPN, OpenSourceVpnProvider.fromKey("IPSPEED_VPN"))
        assertEquals(OpenSourceVpnProvider.FREE_OPENVPN, OpenSourceVpnProvider.fromKey("FREE_OPENVPN"))
        assertEquals(OpenSourceVpnProvider.VPN_JANTIT, OpenSourceVpnProvider.fromKey("VPN_JANTIT"))

        // LEAP cert/key bundle + EIP JSON parser (RiseupVPN & CalyxVPN)
        val pemBundle = """
            -----BEGIN RSA PRIVATE KEY-----
            MIIEowIBAAKCAQEAtestKey==
            -----END RSA PRIVATE KEY-----
            -----BEGIN CERTIFICATE-----
            MIIDtestCert==
            -----END CERTIFICATE-----
        """.trimIndent()
        val (certPem, keyPem) = OpenSourceVpnProviders.splitPemCertificateAndKey(pemBundle)
        assertTrue(certPem.contains("BEGIN CERTIFICATE"))
        assertTrue(keyPem.contains("BEGIN RSA PRIVATE KEY"))

        val eipJson = """
            {
              "locations": {
                "paris": { "country_code": "FR", "name": "Paris" },
                "nyc": { "country_code": "US", "name": "New York" }
              },
              "openvpn_configuration": { "cipher": "AES-256-GCM", "auth": "SHA512" },
              "gateways": [
                {
                  "host": "gw-us.riseup.net",
                  "ip_address": "198.51.100.41",
                  "location": "nyc",
                  "capabilities": { "transport": [{ "type": "openvpn", "protocols": ["tcp", "udp"], "ports": ["443", "1194"] }] }
                },
                {
                  "host": "gw-fr.riseup.net",
                  "ip_address": "203.0.113.71",
                  "location": "paris",
                  "capabilities": { "transport": [{ "type": "openvpn", "protocols": ["tcp"], "ports": ["443"] }] }
                }
              ]
            }
        """.trimIndent()
        val leapList = OpenSourceVpnProviders.parseLeapEipServiceJson(
            jsonBody = eipJson,
            caPem = "-----BEGIN CERTIFICATE-----\nCA\n-----END CERTIFICATE-----",
            certPem = certPem,
            keyPem = keyPem,
            preferredCountryIso = "FR"
        )
        assertTrue(leapList.isNotEmpty())
        assertEquals("FR", leapList.first().countryCode)
        assertEquals(443, leapList.first().port)
        assertTrue(leapList.first().useTcp)

        // VPN Gate GitHub mirror JSON parser
        val sampleOvpn = "client\nproto tcp\nremote 198.51.100.9 443\n<ca>\n-----BEGIN CERTIFICATE-----\nCA==\n-----END CERTIFICATE-----\n</ca>"
        val b64 = java.util.Base64.getEncoder().encodeToString(sampleOvpn.toByteArray())
        val mirrorJson = """{"data":[{"ip":"198.51.100.9","host_name":"vg-in","country_short":"IN","country_long":"India","score":50000,"ping":22,"speed":90000000,"openvpn_config_data_base64":"$b64"}]}"""
        val mirrorServers = OpenSourceVpnProviders.parseVpnGateMirrorJson(mirrorJson)
        assertEquals(1, mirrorServers.size)
        assertEquals("IN", mirrorServers.first().countryShort)

        // GitHub Auto-OVPN listing parser
        val ghJson = """[{"name":"tokyo-jp.ovpn","download_url":"https://raw.githubusercontent.com/9xN/auto-ovpn/main/tokyo-jp.ovpn"}]"""
        val ghItems = OpenSourceVpnProviders.parseGitHubOvpnListing(ghJson)
        assertEquals(1, ghItems.size)
        assertEquals("JP", ghItems.first().countryCode)

        // IPSpeed, FreeOpenVPN, VPN Jantit HTML scrapers
        val ipSpeed = OpenSourceVpnProviders.parseIpSpeedHtml("""<tr><td>India Mumbai</td><td><a href="/files/in_mumbai.ovpn">DL</a></td></tr>""")
        assertEquals(1, ipSpeed.size)
        assertEquals("IN", ipSpeed.first().countryCode)

        val freeOvpn = OpenSourceVpnProviders.parseFreeOpenVpnHtml("""<div>Username: <b>freeopenvpn</b> Password: <b>981234</b> <a href="ovpn.php?id=de1">Germany</a></div>""")
        assertEquals(1, freeOvpn.size)
        assertEquals("981234", freeOvpn.first().password)
        assertEquals("DE", freeOvpn.first().countryCode)

        val jantit = OpenSourceVpnProviders.parseVpnJantitHtml("""<div>Singapore <a href="/download-ovpn/sg-server.zip">Download</a></div>""")
        assertEquals(1, jantit.size)
        assertEquals("SG", jantit.first().countryCode)
    }

    @Test
    fun `strict country lock rejects wrong country ips across 6 plus concurrent vms`() {
        val in1 = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "103.1.1.1", 1080), "103.1.1.1", "IN", "India", "Mumbai", 45)
        val in2 = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.HTTP, "103.2.2.2", 8080), "103.2.2.2", "IN", "India", "Delhi", 52)
        val id1 = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "103.9.9.9", 1080), "103.9.9.9", "ID", "Indonesia", "Jakarta", 30)
        val us1 = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.5", 1080), "198.51.100.5", "US", "United States", "NYC", 80)
        val jp1 = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "203.0.113.8", 1080), "203.0.113.8", "JP", "Japan", "Tokyo", 40)

        // Strict filter MUST exclude ID and US when IN is requested
        val strictFiltered = VmProxyHealthService.rankAndFilterByCountry(
            enriched = listOf(id1, us1, in1),
            targetIso = "IN",
            neededCount = 6,
            strictCountryOnly = true
        )
        assertEquals(1, strictFiltered.size)
        assertEquals("IN", strictFiltered.first().countryCode)

        // 6 India VMs with only 2 verified IN nodes under strictCountryOnly=true MUST reuse IN nodes, NEVER ID or US!
        val sixIndiaVms = (1L..6L).map { idx ->
            VirtualDeviceEntity(id = idx, name = "IN VM $idx", personaCountry = "India", personaCity = "Mumbai")
        }
        val alloc6 = DroidSpaceViewModel.allocateProxiesForDevices(
            devices = sixIndiaVms,
            poolByCountry = mapOf("IN" to listOf(in1, in2), "*" to listOf(id1, us1)),
            strictCountryOnly = true
        )
        assertEquals(6, alloc6.size)
        assertTrue(alloc6.values.all { it != null && it.result.countryCode == "IN" })
        assertFalse(alloc6[1L]!!.sharedCountryNode)
        assertFalse(alloc6[2L]!!.sharedCountryNode)
        assertTrue(alloc6[3L]!!.sharedCountryNode)

        // If 0 IN nodes exist under strict lock, VMs stay null (Direct) instead of binding ID
        val allocNone = DroidSpaceViewModel.allocateProxiesForDevices(
            devices = sixIndiaVms.take(2),
            poolByCountry = mapOf("IN" to emptyList(), "*" to listOf(id1, us1)),
            strictCountryOnly = true
        )
        assertEquals(null, allocNone[1L])
        assertEquals(null, allocNone[2L])

        // Mixed-country batch aligns each VM strictly to its own persona country
        val mixedVms = listOf(
            VirtualDeviceEntity(id = 11L, name = "IN Node", personaCountry = "India"),
            VirtualDeviceEntity(id = 12L, name = "US Node", personaCountry = "United States"),
            VirtualDeviceEntity(id = 13L, name = "JP Node", personaCountry = "Japan")
        )
        val allocMixed = DroidSpaceViewModel.allocateProxiesForDevices(
            devices = mixedVms,
            poolByCountry = mapOf("IN" to listOf(in1), "US" to listOf(us1), "JP" to listOf(jp1)),
            strictCountryOnly = true
        )
        assertEquals("IN", allocMixed[11L]?.result?.countryCode)
        assertEquals("US", allocMixed[12L]?.result?.countryCode)
        assertEquals("JP", allocMixed[13L]?.result?.countryCode)

        // All 14 countries including UK -> GB isoAlpha2 and new JP/SG/DE/CA/FR/KR/NL resolve accurately
        assertEquals(14, IdentityCountry.entries.size)
        assertEquals("GB", IdentityCountry.UNITED_KINGDOM.isoAlpha2)
        assertEquals("Asia/Tokyo", IdentityCountry.JAPAN.defaultTimeZoneId)
        assertEquals("Asia/Singapore", IdentityCountry.SINGAPORE.defaultTimeZoneId)
        assertEquals("Europe/Berlin", IdentityCountry.GERMANY.defaultTimeZoneId)
    }

    @Test
    fun `remote proxy dns avoids local host lookup and early head shim locks whoer parity`() {
        // Domain name returns synthetic 10.0.0.1 while keeping hostName intact for remote SOCKS5/HTTP DNS
        val domainAddrs = VmProxyNetworkPool.buildUnresolvedDnsResult("abc123.dns.whoer.net")
        assertEquals(1, domainAddrs.size)
        assertEquals("abc123.dns.whoer.net", domainAddrs.first().hostName)
        assertEquals("10.0.0.1", domainAddrs.first().hostAddress)

        // IPv4 literal keeps real address
        val ipAddrs = VmProxyNetworkPool.buildUnresolvedDnsResult("103.21.58.14")
        assertEquals(1, ipAddrs.size)
        assertEquals("103.21.58.14", ipAddrs.first().hostAddress)

        // Early <head> shim injects India timezone, language, WebRTC, webdriver, and dns-prefetch-control
        val inVm = VirtualDeviceEntity(
            id = 21L,
            name = "IN Profile",
            personaCountry = "India",
            personaCity = "Mumbai",
            vpnEnabled = true,
            vpnHost = "103.10.20.30",
            vpnPort = 1080,
            vpnProtocol = "SOCKS5",
            browserSpoofEnabled = true
        )
        val rawHtml = "<!doctype html><html><head><title>Whoer</title></head><body></body></html>".toByteArray()
        val patched = String(VmProxyNetworkPool.injectEarlyHeadShim(rawHtml, inVm))
        assertTrue(patched.contains("x-dns-prefetch-control"))
        assertTrue(patched.contains("Asia/Kolkata"))
        assertTrue(patched.contains("en-IN"))
        assertTrue(patched.contains("webdriver"))
        assertTrue(patched.contains("doNotTrack"))
        assertTrue(patched.contains("iceServers:[]"))
        assertTrue(patched.contains("sendBeacon"))

        // Full fingerprint shim preserves deduplicated languages matching Accept-Language and geolocation patch
        val fullShim = buildFingerprintShimJs(
            vm = inVm,
            ver = VirtualAndroidVersion.ANDROID_14,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(inVm, VirtualAndroidVersion.ANDROID_14, VirtualBrowserEngine.CHROME),
            desktopMode = false
        )
        assertTrue(fullShim.contains("\"en-IN\",\"en-US\",\"en\""))
        assertTrue(fullShim.contains("__dsGeoTzPatched"))
        assertTrue(fullShim.contains("__dsGeoLocPatched"))
        assertTrue(fullShim.contains("'webdriver', () => false"))
        assertTrue(fullShim.contains("'doNotTrack', () => null"))
    }

    @Test
    fun `background proxy ping pool ranks lowest latency first and evicts dead nodes`() {
        BackgroundProxyPingPool.clearForTests()
        val slowIn = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.HTTP, "103.1.1.10", 8080), "103.1.1.10", "IN", "India", "Delhi", 420)
        val fastIn = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "103.1.1.20", 1080), "103.1.1.20", "IN", "India", "Mumbai", 95)
        val midIn = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.HTTPS, "103.1.1.30", 443), "103.1.1.30", "IN", "India", "Bengaluru", 180)
        val usNode = VerifiedIpResult(true, ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.44", 1080), "198.51.100.44", "US", "United States", "NYC", 64)

        BackgroundProxyPingPool.recordVerifiedNodes(listOf(slowIn, fastIn, midIn, usNode))

        val inRanked = BackgroundProxyPingPool.getTopNodesForCountry("IN")
        assertEquals(listOf("103.1.1.20", "103.1.1.30", "103.1.1.10"), inRanked.map { it.exitIp })
        assertEquals(95, BackgroundProxyPingPool.state.value.bestPingByCountry["IN"])
        assertEquals(64, BackgroundProxyPingPool.state.value.bestPingByCountry["US"])
        assertEquals(4, BackgroundProxyPingPool.state.value.totalLiveNodes)

        // Evicting fastest dead node immediately promotes next lowest ping
        BackgroundProxyPingPool.evictNode("103.1.1.20", 1080)
        val inAfterEvict = BackgroundProxyPingPool.getTopNodesForCountry("IN")
        assertEquals(listOf("103.1.1.30", "103.1.1.10"), inAfterEvict.map { it.exitIp })
        assertEquals(180, BackgroundProxyPingPool.state.value.bestPingByCountry["IN"])
        BackgroundProxyPingPool.clearForTests()
    }

    @Test
    fun `pure kotlin base64 decoder and auto cookie consent script work safely`() {
        val sample = "DroidSpace VPN 2026!"
        val encodedStd = java.util.Base64.getEncoder().encodeToString(sample.toByteArray())
        val decodedStd = OpenSourceVpnProviders.decodeBase64Flexible(encodedStd)?.toString(Charsets.UTF_8)
        assertEquals(sample, decodedStd)

        val encodedUrlNoPad = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(sample.toByteArray())
        val decodedUrl = OpenSourceVpnProviders.decodeBase64Flexible("  $encodedUrlNoPad\n ")?.toString(Charsets.UTF_8)
        assertEquals(sample, decodedUrl)

        assertEquals(null, OpenSourceVpnProviders.decodeBase64Flexible("   "))

        val cookieJs = BrowserFormScripts.buildAutoAcceptCookiesJs()
        assertTrue(cookieJs.contains("#onetrust-accept-btn-handler"))
        assertTrue(cookieJs.contains("#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll"))
        assertTrue(cookieJs.contains("#didomi-notice-agree-button"))
        assertTrue(cookieJs.contains(".fc-cta-consent"))
        assertTrue(cookieJs.contains("uc-accept-all-button"))
        assertTrue(cookieJs.contains("MutationObserver"))
        assertTrue(cookieJs.contains("sign in"))
        assertTrue(cookieJs.contains("reject|decline"))
    }

    @Test
    fun `live exit geo registry aligns browser timezone locale and system vpn fallback`() {
        LiveExitGeoRegistry.clearForTests()
        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.DISCONNECTED,
                countryCode = "",
                city = "",
                timeZoneId = "",
                exitIp = ""
            )
        }

        // VM persona is New York, but proxy exits in Los Angeles (America/Los_Angeles)
        val usVm = VirtualDeviceEntity(
            id = 41L,
            name = "US VM",
            personaCountry = "United States",
            personaCity = "New York",
            vpnEnabled = true,
            vpnProtocol = "SOCKS5",
            vpnHost = "45.10.20.30",
            vpnPort = 1080,
            vpnExitIp = "45.10.20.30",
            vpnExitCountry = "US"
        )
        LiveExitGeoRegistry.recordVmGeo(
            vmId = 41L,
            exitIp = "45.10.20.30",
            countryCode = "US",
            countryName = "United States",
            city = "Los Angeles",
            timeZoneId = "America/Los_Angeles",
            latitude = 34.0522,
            longitude = -118.2437
        )
        val resolvedUs = VirtualIdentityCatalog.resolveGeoTimezone(usVm)
        assertEquals("America/Los_Angeles", resolvedUs.timeZoneId)
        assertEquals("Los Angeles", resolvedUs.city)
        assertEquals("en-US", resolvedUs.jsLocaleTag)

        // Switching VM to Direct while System VPN (WARP/OpenVPN) is connected in Germany locks to Berlin
        LiveExitGeoRegistry.clearVm(41L)
        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.CONNECTED,
                countryCode = "DE",
                countryName = "Germany",
                city = "Frankfurt",
                timeZoneId = "Europe/Berlin",
                exitIp = "185.220.10.5"
            )
        }
        val directWithSysVpn = usVm.copy(vpnEnabled = false, vpnExitIp = "", vpnExitCountry = "")
        val resolvedDe = VirtualIdentityCatalog.resolveGeoTimezone(directWithSysVpn)
        assertEquals(IdentityCountry.GERMANY, resolvedDe.country)
        assertEquals("Europe/Berlin", resolvedDe.timeZoneId)
        assertEquals("de-DE", resolvedDe.jsLocaleTag)

        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.DISCONNECTED,
                countryCode = "",
                city = "",
                timeZoneId = "",
                exitIp = ""
            )
        }
        LiveExitGeoRegistry.clearForTests()
    }

    @Test
    fun `early head shim and fingerprint shim harden iframes dst timezone and firefox client hints`() {
        val jpVm = VirtualDeviceEntity(
            id = 55L,
            name = "JP Browser",
            personaCountry = "Japan",
            personaCity = "Tokyo",
            vpnEnabled = true,
            vpnHost = "203.0.113.55",
            vpnPort = 1080,
            vpnProtocol = "SOCKS5",
            browserSpoofEnabled = true
        )
        val html = "<!doctype html><html><head><title>Check</title></head><body></body></html>".toByteArray()
        val headPatched = String(VmProxyNetworkPool.injectEarlyHeadShim(html, jpVm))
        assertTrue(headPatched.contains("HTMLIFrameElement.prototype"))
        assertTrue(headPatched.contains("calcOffsetMin"))
        assertTrue(headPatched.contains("timeZoneName:'long'"))
        assertTrue(headPatched.contains("mozRTCPeerConnection"))

        val ffShim = buildFingerprintShimJs(
            vm = jpVm,
            ver = VirtualAndroidVersion.ANDROID_14,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.FIREFOX,
            ua = buildUserAgent(jpVm, VirtualAndroidVersion.ANDROID_14, VirtualBrowserEngine.FIREFOX),
            desktopMode = false
        )
        assertTrue(ffShim.contains("HTMLIFrameElement.prototype"))
        assertTrue(ffShim.contains("calcOffsetMin"))
        assertTrue(ffShim.contains("'userAgentData', () => undefined"))

        val ffHeaders = buildBrowserClientHints(jpVm, VirtualAndroidVersion.ANDROID_14, VirtualBrowserEngine.FIREFOX)
        assertFalse(ffHeaders.containsKey("Sec-CH-UA"))
        assertTrue(ffHeaders.containsKey("Accept-Language"))

        val chromeHeaders = buildBrowserClientHints(jpVm, VirtualAndroidVersion.ANDROID_14, VirtualBrowserEngine.CHROME)
        assertTrue(chromeHeaders.containsKey("Sec-CH-UA"))

        assertTrue(VmProxyNetworkPool.isInlineScriptAllowedByCsp(null))
        assertTrue(VmProxyNetworkPool.isInlineScriptAllowedByCsp("upgrade-insecure-requests; frame-ancestors 'self'"))
        assertTrue(VmProxyNetworkPool.isInlineScriptAllowedByCsp("script-src 'self' 'unsafe-inline'"))
        assertFalse(VmProxyNetworkPool.isInlineScriptAllowedByCsp("default-src 'self'; script-src 'self'"))
    }

    @Test
    fun `worldwide geo fallback conscrypt blocklist detection csp nonce and sdp scrub work cleanly`() {
        LiveExitGeoRegistry.clearForTests()
        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.DISCONNECTED,
                countryCode = "",
                city = "",
                timeZoneId = "",
                exitIp = ""
            )
        }

        // Non-preset exit countries (e.g. BR, CH, PL) resolve authentic timezone & language instead of falling back to India
        val brVm = VirtualDeviceEntity(
            id = 61L,
            name = "BR Profile",
            personaCountry = "India",
            vpnEnabled = true,
            vpnProtocol = "SOCKS5",
            vpnHost = "177.10.20.30",
            vpnPort = 1080,
            vpnExitIp = "177.10.20.30",
            vpnExitCountry = "BR"
        )
        val brGeo = VirtualIdentityCatalog.resolveGeoTimezone(brVm)
        assertEquals("BR", brGeo.countryCodeIso)
        assertEquals("America/Sao_Paulo", brGeo.timeZoneId)
        assertEquals("pt-BR", brGeo.jsLocaleTag)

        val chGeo = VirtualIdentityCatalog.resolveGeoTimezone(brVm.copy(vpnExitCountry = "CH"))
        assertEquals("CH", chGeo.countryCodeIso)
        assertEquals("Europe/Zurich", chGeo.timeZoneId)
        assertEquals("de-CH", chGeo.jsLocaleTag)

        val plGeo = VirtualIdentityCatalog.resolveGeoTimezone(brVm.copy(vpnExitCountry = "PL"))
        assertEquals("PL", plGeo.countryCodeIso)
        assertEquals("Europe/Warsaw", plGeo.timeZoneId)
        assertEquals("pl-PL", plGeo.jsLocaleTag)

        // Conscrypt blocklist classifier matches only blocklist errors, not generic untrusted CA errors
        val blockErr = javax.net.ssl.SSLHandshakeException(
            "Chain validation failed"
        ).apply {
            initCause(java.security.cert.CertificateException("Certificate blocklisted by public key: EM DV TLS CA - G3B"))
        }
        val untrustedErr = java.security.cert.CertificateException("Trust anchor for certification path not found")
        assertTrue(VmProxyNetworkPool.isConscryptBlocklistException(blockErr))
        assertFalse(VmProxyNetworkPool.isConscryptBlocklistException(untrustedErr))

        // CSP nonce extraction allows safe early <head> script injection on nonce-only CSP pages
        val cspWithNonce = "default-src 'self'; script-src 'nonce-abcDEF123'"
        val detected = VmProxyNetworkPool.extractCspNonce(cspWithNonce, "<html><head></head></html>")
        assertEquals("abcDEF123", detected)
        assertTrue(VmProxyNetworkPool.isInlineScriptAllowedByCsp(cspWithNonce, detected))

        val headWithNonce = String(
            VmProxyNetworkPool.injectEarlyHeadShim(
                rawHtmlBytes = "<!doctype html><html><head><title>Whoer</title></head><body></body></html>".toByteArray(),
                vm = brVm,
                engine = VirtualBrowserEngine.CHROME,
                desktopMode = false,
                cspNonce = detected
            )
        )
        assertTrue(headWithNonce.contains("<script nonce=\"abcDEF123\">"))
        assertTrue(headWithNonce.contains("Linux armv8l"))
        assertFalse(headWithNonce.contains("Linux armv81"))
        assertTrue(headWithNonce.contains("scrubSdp"))

        val chromeHeaders = buildBrowserClientHints(brVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME)
        assertTrue(chromeHeaders["Sec-CH-UA"].orEmpty().contains("\"Not A(Brand\";v=\"99\""))
        assertTrue(chromeHeaders["Accept-Language"].orEmpty().startsWith("pt-BR"))

        val shim = buildFingerprintShimJs(
            vm = brVm,
            ver = VirtualAndroidVersion.ANDROID_15,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(brVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME)
        )
        assertTrue(shim.contains("Linux armv8l"))
        assertFalse(shim.contains("Linux armv81"))
        assertTrue(shim.contains("scrubSdp"))
        assertTrue(shim.contains("__dsWorkerPatched"))
        assertTrue(shim.contains("RTCSessionDescription"))
    }

    @Test
    fun `whoer 100 hardening aligns samsung client hints desktop webgl worker tz shim and clean socks5 sorting`() {
        BackgroundProxyPingPool.clearForTests()
        val leakyHttpFast = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.HTTP, "198.51.100.1", 8080),
            exitIp = "198.51.100.1",
            countryCode = "US",
            isCleanAnonymity = false,
            latencyMs = 22
        )
        val cleanHttp = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.HTTP, "198.51.100.2", 8080),
            exitIp = "198.51.100.2",
            countryCode = "US",
            isCleanAnonymity = true,
            latencyMs = 35
        )
        val cleanSocks5 = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.3", 1080),
            exitIp = "198.51.100.3",
            countryCode = "US",
            isCleanAnonymity = true,
            latencyMs = 88
        )
        BackgroundProxyPingPool.recordVerifiedNodes(listOf(leakyHttpFast, cleanHttp, cleanSocks5))
        val topUs = BackgroundProxyPingPool.getTopNodesForCountry("US")
        // SOCKS5 comes first (clean + encrypted tunnel), then clean HTTP, and leaky Via HTTP is last despite 22ms ping
        assertEquals(listOf("198.51.100.3", "198.51.100.2", "198.51.100.1"), topUs.map { it.exitIp })
        BackgroundProxyPingPool.clearForTests()

        val usVm = VirtualDeviceEntity(
            id = 72L,
            name = "US Galaxy",
            personaCountry = "United States",
            personaCity = "New York",
            vpnEnabled = true,
            vpnProtocol = "SOCKS5",
            vpnHost = "198.51.100.3",
            vpnPort = 1080,
            vpnExitIp = "198.51.100.3",
            vpnExitCountry = "US",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830",
            browserSpoofEnabled = true
        )

        val samsungHeaders = buildBrowserClientHints(usVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.SAMSUNG)
        assertTrue(samsungHeaders["Sec-CH-UA"].orEmpty().contains("\"Chromium\";v=\"125\""))

        // Desktop mode swaps mobile Adreno GPU to Desktop Intel/Mesa WebGL in both early head & runtime shims
        val earlyDesktopHtml = String(
            VmProxyNetworkPool.injectEarlyHeadShim(
                rawHtmlBytes = "<!doctype html><html><head></head><body></body></html>".toByteArray(),
                vm = usVm,
                engine = VirtualBrowserEngine.CHROME,
                desktopMode = true
            )
        )
        assertTrue(earlyDesktopHtml.contains("Mesa Intel(R) Graphics"))
        assertFalse(earlyDesktopHtml.contains("Adreno (TM) 830"))
        assertTrue(earlyDesktopHtml.contains("__dsWorkerPatched"))
        assertTrue(earlyDesktopHtml.contains("hourCycle:'h23'"))
        assertTrue(earlyDesktopHtml.contains("RTCSessionDescription"))

        val runtimeDesktopShim = buildFingerprintShimJs(
            vm = usVm,
            ver = VirtualAndroidVersion.ANDROID_15,
            res = ResolutionPreset.FHD_1080,
            engine = VirtualBrowserEngine.CHROME,
            ua = buildUserAgent(usVm, VirtualAndroidVersion.ANDROID_15, VirtualBrowserEngine.CHROME, desktopMode = true),
            desktopMode = true
        )
        assertTrue(runtimeDesktopShim.contains("Mesa Intel(R) Graphics"))
        assertFalse(runtimeDesktopShim.contains("Adreno (TM) 830"))
        assertTrue(runtimeDesktopShim.contains("__dsWorkerPatched"))
        assertTrue(runtimeDesktopShim.contains("hourCycle: 'h23'"))
    }

    @Test
    fun `composite quality ranking prioritizes mbps speed and stability alongside ping`() {
        BackgroundProxyPingPool.clearForTests()
        val slowUnstable = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.11", 1080),
            exitIp = "198.51.100.11",
            countryCode = "GB",
            latencyMs = 180,
            isCleanAnonymity = true,
            throughputMbps = 0.4,
            stabilityScore = 30,
            consecutivePasses = 1,
            failCount = 3
        )
        val fastStable = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.12", 1080),
            exitIp = "198.51.100.12",
            countryCode = "GB",
            latencyMs = 310,
            isCleanAnonymity = true,
            throughputMbps = 18.5,
            stabilityScore = 94,
            consecutivePasses = 5,
            failCount = 0
        )
        val midStable = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.13", 1080),
            exitIp = "198.51.100.13",
            countryCode = "GB",
            latencyMs = 450,
            isCleanAnonymity = true,
            throughputMbps = 6.2,
            stabilityScore = 80,
            consecutivePasses = 3,
            failCount = 0
        )
        val sorted = BackgroundProxyPingPool.sortByPingAndAnonymity(listOf(slowUnstable, midStable, fastStable))
        assertEquals(listOf("198.51.100.12", "198.51.100.13", "198.51.100.11"), sorted.map { it.exitIp })

        BackgroundProxyPingPool.recordVerifiedNodes(listOf(slowUnstable, fastStable))
        BackgroundProxyPingPool.markNodeFailed("198.51.100.12", 1080, hardDrop = true)
        assertTrue(BackgroundProxyPingPool.isNodeBlacklisted("198.51.100.12", 1080))
        val fallback = BackgroundProxyPingPool.pickBestCachedFallbackForCountry("GB")
        assertEquals("198.51.100.11", fallback?.exitIp)
        // Re-verifying blacklisted node removes it only when explicitly passed again
        assertNull(BackgroundProxyPingPool.pickBestCachedFallbackForCountry("GB", excludeHostPorts = setOf("198.51.100.11:1080")))

        val snap = BackgroundPoolSnapshot(
            isScanning = false,
            totalLiveNodes = 2,
            liveCountByCountry = mapOf("GB" to 2),
            bestPingByCountry = mapOf("GB" to 190),
            bestMbpsByCountry = mapOf("GB" to 18.5)
        )
        assertTrue(snap.summaryBadgeText().contains("18.5Mb"))
        assertTrue(snap.summaryBadgeText().contains("190ms"))
        BackgroundProxyPingPool.clearForTests()
    }

    @Test
    fun `bounded lru client cache prevents unbounded growth and endpoint eviction works`() {
        VmProxyNetworkPool.evictAllConnectionPools()
        for (i in 1..30) {
            val ep = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "203.0.113.$i", 1080)
            VmProxyNetworkPool.clientForEndpoint(ep, timeoutSec = 4L, syncCookies = false)
        }
        assertTrue(VmProxyNetworkPool.cachedClientCountForTests() <= 20)
        VmProxyNetworkPool.evictEndpointClient("203.0.113.30", 1080)
        assertTrue(VmProxyNetworkPool.cachedClientCountForTests() <= 19)
        VmProxyNetworkPool.evictAllConnectionPools()
        assertEquals(0, VmProxyNetworkPool.cachedClientCountForTests())
    }

    @Test
    fun `same country failover signature avoids hard reload while country change reloads`() {
        val baseVm = VirtualDeviceEntity(
            id = 88L,
            name = "UK Test",
            personaCountry = "United Kingdom",
            personaCity = "London",
            vpnEnabled = true,
            vpnProtocol = "SOCKS5",
            vpnHost = "176.35.25.216",
            vpnPort = 1080,
            vpnExitIp = "176.35.25.216",
            vpnExitCountry = "GB"
        )
        val sameCountryBackup = baseVm.copy(
            vpnHost = "185.44.10.22",
            vpnPort = 1085,
            vpnExitIp = "185.44.10.22",
            vpnExitCountry = "GB"
        )
        val differentCountry = baseVm.copy(
            vpnHost = "198.51.100.44",
            vpnPort = 1080,
            vpnExitIp = "198.51.100.44",
            vpnExitCountry = "US"
        )

        val sigBase = vmFingerprintSignature(baseVm, VirtualBrowserEngine.CHROME, desktopMode = false)
        val sigSame = vmFingerprintSignature(sameCountryBackup, VirtualBrowserEngine.CHROME, desktopMode = false)
        val sigDiff = vmFingerprintSignature(differentCountry, VirtualBrowserEngine.CHROME, desktopMode = false)

        // Same-country failover updates endpoint signature softly without triggering full WebView cache clear/reload
        assertTrue(sigBase != sigSame)
        assertFalse(shouldHardReloadWebView(sigBase, sigSame))
        // Changing country still forces a hard reload so timezone/locale headers realign immediately
        assertTrue(shouldHardReloadWebView(sigBase, sigDiff))

        LiveVmProxyEndpointRegistry.clearForTests()
        val backupEp = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "185.44.10.22", 1085)
        LiveVmProxyEndpointRegistry.record(88L, backupEp, "185.44.10.22")
        val resolved = LiveVmProxyEndpointRegistry.resolveEffectiveVm(baseVm)
        assertEquals("185.44.10.22", resolved.vpnHost)
        assertEquals(1085, resolved.vpnPort)
        assertEquals("185.44.10.22", resolved.vpnExitIp)
        assertEquals("United Kingdom", resolved.personaCountry)
        LiveVmProxyEndpointRegistry.clearForTests()
    }

    @Test
    fun `vpngate composite ranking favors high speed and stability over marginally lower ping`() {
        val dummyOvpn = ParsedOvpnConfig("198.51.100.1", 443, true, "AES-256-GCM", "SHA256", "", "", "", false)
        val slowWeak = VpnGateServer(
            hostName = "weak-uk",
            ip = "198.51.100.1",
            score = 5000L,
            pingMs = 60,
            speedMbps = 2,
            countryLong = "United Kingdom",
            countryShort = "GB",
            sessions = 40,
            ovpnBase64 = "",
            parsedConfig = dummyOvpn
        )
        val fastStrong = VpnGateServer(
            hostName = "strong-uk",
            ip = "198.51.100.2",
            score = 800_000L,
            pingMs = 75,
            speedMbps = 120,
            countryLong = "United Kingdom",
            countryShort = "GB",
            sessions = 12,
            ovpnBase64 = "",
            parsedConfig = dummyOvpn
        )
        val ranked = OpenSourceVpnProviders.rankVpnGateServers(listOf(slowWeak, fastStrong), "GB")
        assertEquals("strong-uk", ranked.first().hostName)
    }

    @Test
    fun `active VM OkHttp pool is never evicted by heavy background probe scanning`() {
        VmProxyNetworkPool.evictAllConnectionPools()
        val liveEp = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.250", 1080)
        VmProxyNetworkPool.clientForEndpoint(liveEp, timeoutSec = 10L, syncCookies = true)
        assertEquals(1, VmProxyNetworkPool.cachedActiveClientCountForTests())
        assertTrue(VmProxyNetworkPool.containsActiveClientForTests("198.51.100.250", 1080))

        // Simulate 30 probe endpoints churn (larger than probe LRU max of 16)
        for (i in 1..30) {
            val probeEp = ParsedProxyEndpoint(VmVpnProtocol.HTTP, "203.0.113.$i", 3128)
            VmProxyNetworkPool.clientForEndpoint(probeEp, timeoutSec = 4L, syncCookies = false)
        }

        // Probe cache stays bounded at <= 16 while the active VM client remains untouched!
        assertTrue(VmProxyNetworkPool.cachedProbeClientCountForTests() <= 16)
        assertEquals(1, VmProxyNetworkPool.cachedActiveClientCountForTests())
        assertTrue(VmProxyNetworkPool.containsActiveClientForTests("198.51.100.250", 1080))
        VmProxyNetworkPool.evictAllConnectionPools()
    }

    @Test
    fun `background proxy scanner pause flag toggles cleanly for interactive connect priority`() {
        BackgroundProxyPingPool.setPausedForInteractiveConnect(false)
        assertFalse(BackgroundProxyPingPool.isPausedForInteractiveConnect())
        BackgroundProxyPingPool.setPausedForInteractiveConnect(true)
        assertTrue(BackgroundProxyPingPool.isPausedForInteractiveConnect())
        BackgroundProxyPingPool.setPausedForInteractiveConnect(false)
        assertFalse(BackgroundProxyPingPool.isPausedForInteractiveConnect())
    }

    @Test
    fun `vpn gate default state keeps real-IP kill-switch enabled and blocks direct leak`() {
        val session = MultiSessionState()
        assertFalse(session.allowDirectHostIp)
        assertNull(session.pendingGateUrl)

        val (mainHeaders, mainHtml) = VmProxyNetworkPool.buildVpnGateBlockedPayload(
            lockedIso = "US",
            statusDetail = "Securing US tunnel",
            isMainFrame = true
        )
        assertEquals("waiting:US", mainHeaders[VmProxyNetworkPool.VPN_GATE_HEADER])
        assertTrue(mainHtml.contains("US"))
        assertTrue(mainHtml.contains("REAL-IP KILL-SWITCH ON"))

        val (subHeaders, subHtml) = VmProxyNetworkPool.buildVpnGateBlockedPayload(
            lockedIso = "US",
            statusDetail = "waiting",
            isMainFrame = false
        )
        assertEquals("waiting", subHeaders[VmProxyNetworkPool.VPN_GATE_HEADER])
        assertTrue(subHtml.isEmpty())
    }

    @Test
    fun `background proxy pool persists and restores verified nodes from disk`() {
        BackgroundProxyPingPool.clearForTests()
        val tmpFile = java.io.File.createTempFile("ds_warm_pool_test", ".json")
        try {
            BackgroundProxyPingPool.attachStorage(tmpFile)
            val now = System.currentTimeMillis()
            val usNode = VerifiedIpResult(
                success = true,
                endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.100.40", 1080, "u1", "p1"),
                exitIp = "198.51.100.40",
                countryCode = "US",
                countryName = "United States",
                city = "Dallas",
                timeZoneId = "America/Chicago",
                latitude = 32.7767,
                longitude = -96.7970,
                isCleanAnonymity = true,
                latencyMs = 115,
                throughputMbps = 8.4,
                lastVerifiedMs = now
            )
            val gbNode = VerifiedIpResult(
                success = true,
                endpoint = ParsedProxyEndpoint(VmVpnProtocol.HTTPS, "203.0.113.55", 8443),
                exitIp = "203.0.113.55",
                countryCode = "GB",
                countryName = "United Kingdom",
                city = "London",
                timeZoneId = "Europe/London",
                isCleanAnonymity = true,
                latencyMs = 142,
                lastVerifiedMs = now
            )
            BackgroundProxyPingPool.recordVerifiedNodes(listOf(usNode, gbNode))
            BackgroundProxyPingPool.saveToStorage(force = true)

            // Wipe RAM and reload strictly from disk
            BackgroundProxyPingPool.clearForTests()
            assertEquals(0, BackgroundProxyPingPool.state.value.totalLiveNodes)

            BackgroundProxyPingPool.attachStorage(tmpFile)
            assertEquals(2, BackgroundProxyPingPool.state.value.totalLiveNodes)
            val restoredUs = BackgroundProxyPingPool.getTopNodesForCountry("US").firstOrNull()
            assertTrue(restoredUs != null)
            assertEquals("198.51.100.40", restoredUs?.exitIp)
            assertEquals("Dallas", restoredUs?.city)
            assertEquals("u1", restoredUs?.endpoint?.username)
            assertEquals(115, restoredUs?.latencyMs)
        } finally {
            BackgroundProxyPingPool.clearForTests()
            tmpFile.delete()
        }
    }

    @Test
    fun `background proxy pool holds up to 50 nodes per country and preserves nodes on first transient timeout`() {
        BackgroundProxyPingPool.clearForTests()
        val now = System.currentTimeMillis()
        val nodes = (1..60).map { i ->
            VerifiedIpResult(
                success = true,
                endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.101.$i", 1080),
                exitIp = "198.51.101.$i",
                countryCode = "DE",
                latencyMs = 50 + i * 5,
                lastVerifiedMs = now
            )
        }
        BackgroundProxyPingPool.recordVerifiedNodes(nodes)
        val stored = BackgroundProxyPingPool.getTopNodesForCountry("DE")
        assertEquals(BackgroundProxyPingPool.MAX_NODES_PER_COUNTRY, stored.size)
        assertEquals(50, stored.size)

        // First soft failure must NOT blacklist or evict a healthy node
        val targetHost = "198.51.101.1"
        BackgroundProxyPingPool.markNodeFailed(targetHost, 1080, hardDrop = false)
        assertFalse(BackgroundProxyPingPool.isNodeBlacklisted(targetHost, 1080))
        assertTrue(BackgroundProxyPingPool.getTopNodesForCountry("DE").any { it.endpoint.host == targetHost })

        // 2nd soft failure triggers temporary cooldown; 3rd hard-drops & evicts
        BackgroundProxyPingPool.markNodeFailed(targetHost, 1080, hardDrop = false)
        assertTrue(BackgroundProxyPingPool.isNodeBlacklisted(targetHost, 1080))
        BackgroundProxyPingPool.markNodeFailed(targetHost, 1080, hardDrop = false)
        assertTrue(BackgroundProxyPingPool.isNodeBlacklisted(targetHost, 1080))
        assertFalse(BackgroundProxyPingPool.getTopNodesForCountry("DE").any { it.endpoint.host == targetHost })
        BackgroundProxyPingPool.clearForTests()
    }

    @Test
    fun `isHardProxyFailure and instant freshness distinguish transient timeouts from dead sockets`() {
        assertFalse(VmProxyNetworkPool.isHardProxyFailure(java.net.SocketTimeoutException("Read timed out")))
        assertTrue(VmProxyNetworkPool.isHardProxyFailure(java.net.ConnectException("failed to connect to /176.35.25.216 (port 1080)")))
        assertTrue(VmProxyNetworkPool.isHardProxyFailure(javax.net.ssl.SSLHandshakeException("Certificate blocklisted by public key")))

        val now = System.currentTimeMillis()
        val freshNode = VerifiedIpResult(
            success = true,
            endpoint = ParsedProxyEndpoint(VmVpnProtocol.SOCKS5, "198.51.102.5", 1080),
            exitIp = "198.51.102.5",
            countryCode = "US",
            latencyMs = 90,
            lastVerifiedMs = now - 30_000L
        )
        val staleNode = freshNode.copy(lastVerifiedMs = now - 10 * 60_000L)
        assertTrue(BackgroundProxyPingPool.isNodeFreshForInstantUse(freshNode, nowMs = now))
        assertFalse(BackgroundProxyPingPool.isNodeFreshForInstantUse(staleNode, nowMs = now))
    }
}


