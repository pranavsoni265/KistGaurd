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
}
