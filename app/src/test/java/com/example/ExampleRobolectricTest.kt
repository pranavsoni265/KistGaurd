package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.EnrollmentStatus
import com.example.data.FinancedDeviceRecord
import com.example.data.FirestorePolicyApi
import com.example.data.KistGuardValidators
import com.example.data.PolicyStatus
import com.example.data.RetailerGenerators
import com.example.data.RetailerProfile
import com.example.dpc.QrProvisioningUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches KistGuard DPC`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("KistGuard DPC", appName)
    }

    @Test
    fun `parses Android Enterprise QR provisioning JSON payload`() {
        val qrJson = """
            {
              "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME": "com.aistudio.kistguard.dpcxqm/com.example.dpc.KistGuardDeviceAdminReceiver",
              "android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE": {
                "policyToken": "tok_9f8e7d6c5b4a3210fedcba987654",
                "projectId": "silicon-fx-6pz3c",
                "firestoreDatabaseId": "ai-studio-106a5382-7684-4b28-bf7a-cf568232fda7"
              }
            }
        """.trimIndent()

        val parsed = KistGuardValidators.parseProvisioningInput(qrJson)
        assertNotNull(parsed)
        assertEquals("tok_9f8e7d6c5b4a3210fedcba987654", parsed?.policyToken)
        assertEquals("silicon-fx-6pz3c", parsed?.projectId)
        assertEquals("ai-studio-106a5382-7684-4b28-bf7a-cf568232fda7", parsed?.databaseId)
        assertNull(KistGuardValidators.parseProvisioningInput("too_short"))
    }

    @Test
    fun `parses Firestore REST v1 devicePolicy document`() {
        val sampleResponse = """
            {
              "name": "projects/silicon-fx-6pz3c/databases/ai-studio-106a5382-7684-4b28-bf7a-cf568232fda7/documents/devicePolicies/tok_123456789012345678901234",
              "fields": {
                "ownerId": { "stringValue": "retailer_01" },
                "deviceId": { "stringValue": "dev_1001" },
                "activationKey": { "stringValue": "KG-8842-9910" },
                "policyStatus": { "stringValue": "locked" },
                "lockTitle": { "stringValue": "EMI Overdue" },
                "lockMessage": { "stringValue": "Please pay Rs 2500 via UPI." },
                "shopName": { "stringValue": "Parth Telecom" },
                "supportPhone": { "stringValue": "+91 9876543210" },
                "upiId": { "stringValue": "parthtele@upi" },
                "overdueAmount": { "integerValue": "2500" },
                "nextDueDate": { "stringValue": "2026-12-20" },
                "disableFactoryReset": { "booleanValue": true },
                "disableSafeBoot": { "booleanValue": true },
                "disableUsbTransfer": { "booleanValue": true },
                "disableUninstall": { "booleanValue": true },
                "commandVersion": { "integerValue": "4" }
              }
            }
        """.trimIndent()

        val policy = FirestorePolicyApi().parseFirestoreDocument(sampleResponse)
        assertNotNull(policy)
        assertEquals(PolicyStatus.LOCKED, policy?.policyStatus)
        assertEquals("Parth Telecom", policy?.shopName)
        assertEquals(2500.0, policy?.overdueAmount ?: 0.0, 0.001)
        assertEquals(4, policy?.commandVersion)
        assertTrue(policy?.disableFactoryReset == true)
    }

    @Test
    fun `generates provisioning QR JSON and bitmap from retailer device`() {
        val key = RetailerGenerators.generateActivationKey()
        val token = RetailerGenerators.generatePolicyToken()
        assertTrue(key.startsWith("KG-"))
        assertTrue(KistGuardValidators.isValidPolicyToken(token))

        val device = FinancedDeviceRecord(
            id = "dev_test01",
            activationKey = key,
            policyToken = token,
            customerName = "Ramesh Patel",
            customerPhone = "+91 9876543210",
            deviceBrand = "Samsung",
            deviceModel = "Galaxy A55",
            imei1 = "356938035643809",
            totalPrice = 30000.0,
            downPayment = 6000.0,
            loanAmount = 24000.0,
            tenureMonths = 8,
            monthlyEmi = 3000.0,
            paidInstallments = 0,
            remainingAmount = 24000.0,
            nextDueDate = "2027-01-15",
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.PENDING,
            lockTitle = "EMI Overdue",
            lockMessage = "Please pay your EMI."
        )

        val json = QrProvisioningUtils.buildAndroidEnterpriseProvisioningJson(
            profile = RetailerProfile(),
            device = device
        )
        val parsed = KistGuardValidators.parseProvisioningInput(json)
        assertNotNull(parsed)
        assertEquals(token, parsed?.policyToken)

        val qrBitmap = QrProvisioningUtils.generateQrBitmap(json, 256)
        assertNotNull(qrBitmap)
        assertEquals(256, qrBitmap?.width)
    }

    @Test
    fun `MainActivity launches cleanly without crashing`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        assertNotNull(controller.get())
    }

    @Test
    fun `RetailerViewModel survives missing Firebase without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.RetailerFirestoreRepository(db = null, auth = null)
        val enforcer = com.example.dpc.KistGuardPolicyEnforcer(context)
        val sys = enforcer.getSystemStatus()
        val store = com.example.data.RetailerStore(
            context = context,
            defaultPackageName = sys.packageName,
            defaultChecksum = sys.apkSignatureSha256UrlSafe
        )
        val vm = com.example.ui.RetailerViewModel(
            repository = repo,
            store = store,
            enforcer = enforcer,
            notificationHelper = com.example.dpc.KistGuardNotificationHelper(context),
            auth = null,
            isFirebaseConfigured = false
        )
        assertEquals(false, vm.uiState.value.isFirebaseConfigured)
        assertEquals(false, vm.uiState.value.isCloudSyncActive)
    }

    @Test
    fun `pendingCount and activeCount distinguish unlinked vs enrolled devices`() {
        val pendingDevice = FinancedDeviceRecord(
            id = "dev_pending",
            activationKey = "KG-1111-2222",
            policyToken = "tok_123456789012345678901234",
            customerName = "Ajay",
            customerPhone = "9876543210",
            deviceBrand = "Vivo",
            deviceModel = "V30",
            imei1 = "356938035643809",
            totalPrice = 20000.0,
            downPayment = 5000.0,
            loanAmount = 15000.0,
            tenureMonths = 6,
            monthlyEmi = 2500.0,
            paidInstallments = 0,
            remainingAmount = 15000.0,
            nextDueDate = "2027-01-15",
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.PENDING,
            lockTitle = "Locked",
            lockMessage = "Pay EMI"
        )
        val enrolledDevice = pendingDevice.copy(
            id = "dev_enrolled",
            enrollmentStatus = EnrollmentStatus.ENROLLED
        )
        val state = com.example.ui.RetailerUiState(devices = listOf(pendingDevice, enrolledDevice))
        assertEquals(1, state.pendingCount)
        assertEquals(1, state.activeCount)
    }

    @Test
    fun `migrates redirect-prone GitHub Release APK URL to direct apk-dist raw URL`() {
        val legacyJson = org.json.JSONObject().apply {
            put("dpcApkUrl", "https://github.com/pranavsoni265/KistGaurd/releases/download/latest-dpc/kistguard-dpc.apk")
            put("dpcChecksumSha256", "Unavailable")
        }
        val migrated = RetailerProfile.fromJson(legacyJson, "com.aistudio.kistguard.dpcxqm", "")
        assertEquals(RetailerProfile.DEFAULT_DPC_APK_URL, migrated.dpcApkUrl)
        assertTrue(migrated.dpcApkUrl.startsWith("https://raw.githubusercontent.com/"))

        val device = FinancedDeviceRecord(
            id = "dev_qr",
            activationKey = "KG-3333-4444",
            policyToken = "tok_abcdef1234567890abcdef1234",
            customerName = "Vijay",
            customerPhone = "9876543210",
            deviceBrand = "Oppo",
            deviceModel = "A79",
            imei1 = "356938035643810",
            totalPrice = 18000.0,
            downPayment = 4000.0,
            loanAmount = 14000.0,
            tenureMonths = 7,
            monthlyEmi = 2000.0,
            paidInstallments = 0,
            remainingAmount = 14000.0,
            nextDueDate = "2027-01-15",
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.PENDING,
            lockTitle = "Locked",
            lockMessage = "Pay EMI"
        )
        val qrJson = QrProvisioningUtils.buildAndroidEnterpriseProvisioningJson(migrated, device)
        val parsedObj = org.json.JSONObject(qrJson)
        assertFalse(parsedObj.has("android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM"))
        assertFalse(parsedObj.has("android.app.extra.PROVISIONING_USE_MOBILE_DATA"))
        assertFalse(parsedObj.has("android.app.extra.PROVISIONING_WIFI_SSID"))

        val withWifi = migrated.copy(wifiSsid = "ParthShop5G", wifiPassword = "secret123")
        val wifiQrObj = org.json.JSONObject(
            QrProvisioningUtils.buildAndroidEnterpriseProvisioningJson(withWifi, device)
        )
        assertEquals("ParthShop5G", wifiQrObj.getString("android.app.extra.PROVISIONING_WIFI_SSID"))
        assertEquals("WPA", wifiQrObj.getString("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"))
        assertEquals("secret123", wifiQrObj.getString("android.app.extra.PROVISIONING_WIFI_PASSWORD"))
        assertFalse(wifiQrObj.has("android.app.extra.PROVISIONING_USE_MOBILE_DATA"))
    }

    @Test
    fun `formats heartbeat last-seen intervals and embeds FRP Google ID in QR extras`() {
        val now = 1_760_000_000_000L
        assertEquals("Just now", com.example.ui.screens.formatLastSeenLabel(now - 20_000L, now))
        assertEquals("12m ago", com.example.ui.screens.formatLastSeenLabel(now - 12 * 60_000L, now))
        assertEquals("5h ago", com.example.ui.screens.formatLastSeenLabel(now - 5 * 3_600_000L, now))
        assertEquals("3d ago", com.example.ui.screens.formatLastSeenLabel(now - 3 * 86_400_000L, now))

        val heartbeat = com.example.data.DeviceHeartbeatRecord(
            policyToken = "tok_123456789012345678901234",
            isDeviceOwner = true,
            isDeviceAdmin = true,
            frpEnabled = true,
            frpAccountCount = 1,
            deviceModel = "Samsung SM-A556E",
            androidVersion = "14",
            policyStatus = PolicyStatus.ACTIVE,
            commandVersion = 2,
            lastSeenAtMillis = now
        )
        val uiState = com.example.ui.RetailerUiState(
            heartbeatsByToken = mapOf(heartbeat.policyToken to heartbeat),
            signedInGoogleFrpId = "103456789012345678901"
        )
        assertTrue(uiState.heartbeatsByToken[heartbeat.policyToken]?.frpEnabled == true)

        val profileWithFrp = RetailerProfile(frpAccountIds = "103456789012345678901")
        val device = FinancedDeviceRecord(
            id = "dev_frp",
            activationKey = "KG-4444-5555",
            policyToken = heartbeat.policyToken,
            customerName = "Kiran",
            customerPhone = "9876543210",
            deviceBrand = "Samsung",
            deviceModel = "A55",
            imei1 = "356938035643811",
            totalPrice = 20000.0,
            downPayment = 4000.0,
            loanAmount = 16000.0,
            tenureMonths = 8,
            monthlyEmi = 2000.0,
            paidInstallments = 0,
            remainingAmount = 16000.0,
            nextDueDate = "2027-01-15",
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.ENROLLED,
            lockTitle = "Locked",
            lockMessage = "Pay EMI"
        )
        val qrJson = QrProvisioningUtils.buildAndroidEnterpriseProvisioningJson(profileWithFrp, device)
        val parsed = KistGuardValidators.parseProvisioningInput(qrJson)
        assertEquals("103456789012345678901", parsed?.frpAccountIds)
    }

    @Test
    fun `SecurityPinHelper validates 4 to 6 digits and uses unique salted hashes`() {
        assertTrue(com.example.data.SecurityPinHelper.isValidPin("1234"))
        assertTrue(com.example.data.SecurityPinHelper.isValidPin("123456"))
        assertFalse(com.example.data.SecurityPinHelper.isValidPin("123"))
        assertFalse(com.example.data.SecurityPinHelper.isValidPin("1234567"))
        assertFalse(com.example.data.SecurityPinHelper.isValidPin("12ab"))

        val (salt1, hash1) = com.example.data.SecurityPinHelper.createPinCredentials("4829")
        val (salt2, hash2) = com.example.data.SecurityPinHelper.createPinCredentials("4829")
        assertFalse(salt1 == salt2)
        assertFalse(hash1 == hash2)
        assertTrue(com.example.data.SecurityPinHelper.verifyPin("4829", salt1, hash1))
        assertFalse(com.example.data.SecurityPinHelper.verifyPin("9999", salt1, hash1))
    }

    @Test
    fun `RetailerViewModel registerDevice auto-locks, unlock activates key, and deleteDevice removes any status`() {
        kotlinx.coroutines.runBlocking {
            suspend fun waitUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
                val start = System.currentTimeMillis()
                while (!predicate() && (System.currentTimeMillis() - start) < timeoutMs) {
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                    kotlinx.coroutines.delay(25)
                }
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }

            val context = ApplicationProvider.getApplicationContext<Context>()
            val repo = com.example.data.RetailerFirestoreRepository(db = null, auth = null)
            val enforcer = com.example.dpc.KistGuardPolicyEnforcer(context)
            val sys = enforcer.getSystemStatus()
            val store = com.example.data.RetailerStore(
                context = context,
                defaultPackageName = sys.packageName,
                defaultChecksum = sys.apkSignatureSha256UrlSafe
            )
            val vm = com.example.ui.RetailerViewModel(
                repository = repo,
                store = store,
                enforcer = enforcer,
                notificationHelper = com.example.dpc.KistGuardNotificationHelper(context),
                auth = null,
                isFirebaseConfigured = false
            )
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            var createdId: String? = null
            val err = vm.registerDevice(
                customerName = "Mahesh Solanki",
                customerPhone = "9876543210",
                deviceBrand = "Vivo",
                deviceModel = "V40",
                imei1 = "356938035643899",
                imei2 = "",
                totalPrice = 30000.0,
                downPayment = 6000.0,
                tenureMonths = 8,
                nextDueDate = "2027-02-15"
            ) { id -> createdId = id }
            assertNull(err)

            waitUntil { vm.uiState.value.devices.any { it.id == createdId } }
            val registered = vm.uiState.value.devices.firstOrNull { it.id == createdId }
            assertNotNull(registered)
            assertEquals(PolicyStatus.LOCKED, registered?.policyStatus)
            assertEquals(EnrollmentStatus.PENDING, registered?.enrollmentStatus)

            // Unlock from Retailer turns key ACTIVE + ENROLLED
            vm.issuePolicyCommand(registered!!.id, PolicyStatus.ACTIVE)
            waitUntil {
                vm.uiState.value.devices.firstOrNull { it.id == registered.id }?.policyStatus == PolicyStatus.ACTIVE
            }

            val activated = vm.uiState.value.devices.firstOrNull { it.id == registered.id }
            assertEquals(PolicyStatus.ACTIVE, activated?.policyStatus)
            assertEquals(EnrollmentStatus.ENROLLED, activated?.enrollmentStatus)
            assertEquals(1, vm.uiState.value.activeCount)

            // Delete active customer works cleanly
            vm.deleteDevice(registered.id)
            waitUntil { vm.uiState.value.devices.none { it.id == registered.id } }
            assertFalse(vm.uiState.value.devices.any { it.id == registered.id })

            // Security PIN save / lock / unlock flow
            val pinErr = vm.saveSecurityPin("2580", lockOnAppOpen = true, requirePinForActions = true)
            assertNull(pinErr)
            waitUntil { vm.uiState.value.securityConfig.hasPin }
            assertTrue(vm.uiState.value.securityConfig.hasPin)
            assertTrue(vm.uiState.value.isConsoleUnlocked)

            vm.lockConsoleNow()
            assertFalse(vm.uiState.value.isConsoleUnlocked)
            assertFalse(vm.unlockConsoleWithPin("1111"))
            assertFalse(vm.uiState.value.isConsoleUnlocked)
            assertTrue(vm.unlockConsoleWithPin("2580"))
            assertTrue(vm.uiState.value.isConsoleUnlocked)

            vm.clearSecurityPin()
            waitUntil { !vm.uiState.value.securityConfig.hasPin }
            assertFalse(vm.uiState.value.securityConfig.hasPin)
        }
    }
}
