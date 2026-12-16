package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RetailerFirestoreRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth?
) {
    constructor(context: Context) : this(
        db = if (ensureFirebaseInitialized(context)) {
            runCatching {
                FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                )
            }.getOrNull()
        } else {
            null
        },
        auth = if (ensureFirebaseInitialized(context)) {
            runCatching { Firebase.auth }.getOrNull()
        } else {
            null
        }
    )

    private fun requireDb(): FirebaseFirestore {
        return db ?: throw IllegalStateException("Firebase is not configured in this APK build.")
    }

    private fun requireUserId(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Sign in with Google before accessing KistGuard Cloud.")
    }

    fun observeDevices(userId: String): Flow<List<FinancedDeviceRecord>> {
        val firestore = db ?: return emptyFlow()
        val firebaseAuth = auth ?: return emptyFlow()
        return flow {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in Google account changed; refusing cross-user query." }
            val path = "devices"
            emitAll(
                firestore.collection(path)
                    .whereEqualTo("ownerId", uid)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.documents
                            .mapNotNull { doc -> parseDeviceDocument(doc) }
                            .sortedByDescending { it.updatedAtMillis }
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && firebaseAuth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                        }
                        throw (firestoreError ?: error)
                    }
            )
        }
    }

    suspend fun fetchDevicesWithHistory(userId: String): Result<List<FinancedDeviceRecord>> {
        val path = "devices"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Signed-in Google account changed; refusing cross-user query." }
            val querySnap = firestore.collection(path)
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            val devices = querySnap.documents.mapNotNull { doc ->
                val base = parseDeviceDocument(doc) ?: return@mapNotNull null
                val payments = fetchPaymentsForDevice(uid, base.id)
                val commands = fetchCommandsForDevice(uid, base.id)
                base.copy(payments = payments, commands = commands)
            }.sortedByDescending { it.updatedAtMillis }
            Result.success(devices)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchDeviceSubcollections(
        userId: String,
        deviceId: String
    ): Result<Pair<List<EmiPaymentRecord>, List<RetailerDeviceCommandRecord>>> {
        val path = "devices/$deviceId"
        return try {
            requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Signed-in Google account changed; refusing cross-user query." }
            val payments = fetchPaymentsForDevice(uid, deviceId)
            val commands = fetchCommandsForDevice(uid, deviceId)
            Result.success(payments to commands)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    private suspend fun fetchPaymentsForDevice(uid: String, deviceId: String): List<EmiPaymentRecord> {
        val path = "devices/$deviceId/payments"
        return try {
            val snap = requireDb().collection("devices")
                .document(deviceId)
                .collection("payments")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            snap.documents.map { doc ->
                val data = doc.data.orEmpty()
                val methodRaw = doc.getString("paymentMethod") ?: "UPI"
                val method = PaymentMethod.entries.firstOrNull {
                    it.label.equals(methodRaw, ignoreCase = true)
                } ?: PaymentMethod.UPI
                val tsMillis = doc.getTimestamp(
                    "paidAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDate()?.time ?: 0L
                EmiPaymentRecord(
                    id = doc.id,
                    installmentNumber = (data["installmentNumber"] as? Number)?.toInt() ?: 1,
                    amount = (data["amount"] as? Number)?.toDouble() ?: 0.0,
                    paymentMethod = method,
                    referenceNo = doc.getString("referenceNo").orEmpty(),
                    notes = doc.getString("notes").orEmpty(),
                    paidAtMillis = tsMillis
                )
            }.sortedByDescending { it.installmentNumber }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    private suspend fun fetchCommandsForDevice(uid: String, deviceId: String): List<RetailerDeviceCommandRecord> {
        val path = "devices/$deviceId/commands"
        return try {
            val snap = requireDb().collection("devices")
                .document(deviceId)
                .collection("commands")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            snap.documents.map { doc ->
                val rawType = doc.getString("commandType").orEmpty()
                val cmdType = RetailerCommandType.entries.firstOrNull {
                    it.label == rawType
                } ?: RetailerCommandType.ENROLL_KEY_CREATED
                val tsMillis = doc.getTimestamp(
                    "issuedAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDate()?.time ?: 0L
                RetailerDeviceCommandRecord(
                    id = doc.id,
                    commandType = cmdType,
                    message = doc.getString("message").orEmpty(),
                    issuedAtMillis = tsMillis
                )
            }.sortedByDescending { it.issuedAtMillis }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun fetchRetailerProfile(
        fallbackPkg: String,
        fallbackChecksum: String
    ): Result<RetailerProfile?> {
        var docPath = "retailers/${auth?.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("retailers").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.success(null)
            }
            val rawUrl = snapshot.getString("dpcApkUrl").orEmpty().trim()
            val resolvedUrl = if (
                rawUrl.isBlank() ||
                rawUrl.contains("kistguard.app", ignoreCase = true) ||
                rawUrl.contains("/releases/download/latest-dpc/kistguard-dpc.apk", ignoreCase = true)
            ) {
                RetailerProfile.DEFAULT_DPC_APK_URL
            } else {
                rawUrl
            }
            Result.success(
                RetailerProfile(
                    shopName = snapshot.getString("shopName").orEmpty().ifBlank { "Parth Telecom & Mobiles" },
                    ownerName = snapshot.getString("ownerName").orEmpty().ifBlank { "Retailer Admin" },
                    supportPhone = snapshot.getString("supportPhone").orEmpty().ifBlank { "+91 98765 43210" },
                    upiId = snapshot.getString("upiId").orEmpty(),
                    dpcPackageName = snapshot.getString("dpcPackageName").orEmpty().ifBlank { fallbackPkg },
                    dpcApkUrl = resolvedUrl,
                    dpcChecksumSha256 = snapshot.getString("dpcChecksumSha256").orEmpty().ifBlank { fallbackChecksum },
                    defaultLockMessage = snapshot.getString("defaultLockMessage").orEmpty()
                        .ifBlank { "Your monthly handset EMI installment is overdue. Please pay via UPI or contact your retailer to unlock this phone immediately." }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertRetailerProfile(
        profile: RetailerProfile,
        isCreate: Boolean
    ): Result<Unit> {
        var docPath = "retailers/${auth?.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("retailers").document(uid)
            docPath = docRef.path
            val cleanShop = sanitizeShopName(profile.shopName)
            val cleanOwner = sanitizeOwnerName(profile.ownerName)
            val cleanPhone = sanitizePhone(profile.supportPhone)
            val cleanUpi = profile.upiId.trim().take(80)
            val cleanPkg = sanitizePackageName(profile.dpcPackageName)
            val cleanApkUrl = profile.dpcApkUrl.trim().take(300)
            val cleanChecksum = profile.dpcChecksumSha256.trim().take(128)
            val cleanMsg = sanitizeLockMessage(profile.defaultLockMessage)

            if (isCreate) {
                val payload = mapOf(
                    "uid" to uid,
                    "shopName" to cleanShop,
                    "ownerName" to cleanOwner,
                    "supportPhone" to cleanPhone,
                    "upiId" to cleanUpi,
                    "dpcPackageName" to cleanPkg,
                    "dpcApkUrl" to cleanApkUrl,
                    "dpcChecksumSha256" to cleanChecksum,
                    "defaultLockMessage" to cleanMsg,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "shopName" to cleanShop,
                    "ownerName" to cleanOwner,
                    "supportPhone" to cleanPhone,
                    "upiId" to cleanUpi,
                    "dpcPackageName" to cleanPkg,
                    "dpcApkUrl" to cleanApkUrl,
                    "dpcChecksumSha256" to cleanChecksum,
                    "defaultLockMessage" to cleanMsg,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createDeviceAtomic(
        profile: RetailerProfile,
        device: FinancedDeviceRecord
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val batch = firestore.batch()

            val deviceRef = firestore.collection("devices").document(device.id)
            val policyRef = firestore.collection("devicePolicies").document(device.policyToken)
            val initialCmd = device.commands.firstOrNull() ?: RetailerDeviceCommandRecord(
                id = RetailerGenerators.generateId("cmd"),
                commandType = RetailerCommandType.ENROLL_KEY_CREATED,
                message = "Generated Activation Key ${device.activationKey}.",
                issuedAtMillis = System.currentTimeMillis()
            )
            val cmdRef = deviceRef.collection("commands").document(initialCmd.id)

            val devicePayload = mapOf(
                "id" to device.id,
                "ownerId" to uid,
                "activationKey" to device.activationKey,
                "policyToken" to device.policyToken,
                "customerName" to sanitizePersonName(device.customerName),
                "customerPhone" to sanitizePhone(device.customerPhone),
                "deviceBrand" to sanitizeShortText(device.deviceBrand, "Android", 2, 40),
                "deviceModel" to sanitizeShortText(device.deviceModel, "Smartphone", 2, 80),
                "imei1" to device.imei1,
                "imei2" to device.imei2,
                "totalPrice" to device.totalPrice.coerceIn(1.0, 500_000.0),
                "downPayment" to device.downPayment.coerceIn(0.0, (device.totalPrice - 0.01).coerceAtLeast(0.0)),
                "loanAmount" to device.loanAmount.coerceIn(1.0, device.totalPrice.coerceIn(1.0, 500_000.0)),
                "tenureMonths" to device.tenureMonths.coerceIn(1, 60),
                "monthlyEmi" to device.monthlyEmi.coerceIn(1.0, 500_000.0),
                "paidInstallments" to device.paidInstallments.coerceIn(0, device.tenureMonths.coerceIn(1, 60)),
                "remainingAmount" to device.remainingAmount.coerceIn(0.0, device.loanAmount.coerceIn(1.0, 500_000.0)),
                "nextDueDate" to device.nextDueDate,
                "policyStatus" to device.policyStatus.rawValue,
                "enrollmentStatus" to device.enrollmentStatus.rawValue,
                "lockMessage" to sanitizeLockMessage(device.lockMessage),
                "disableFactoryReset" to device.disableFactoryReset,
                "disableSafeBoot" to device.disableSafeBoot,
                "disableUsbTransfer" to device.disableUsbTransfer,
                "disableUninstall" to device.disableUninstall,
                "commandVersion" to 1,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val policyView = device.toDevicePolicy(profile)
            val policyPayload = mapOf(
                "ownerId" to uid,
                "deviceId" to device.id,
                "activationKey" to device.activationKey,
                "policyStatus" to device.policyStatus.rawValue,
                "lockTitle" to sanitizeShortText(device.lockTitle, "EMI Status", 2, 100),
                "lockMessage" to sanitizeLockMessage(device.lockMessage),
                "shopName" to sanitizeShopName(profile.shopName),
                "supportPhone" to sanitizePhone(profile.supportPhone),
                "upiId" to profile.upiId.trim().take(80),
                "overdueAmount" to policyView.overdueAmount.coerceIn(0.0, 500_000.0),
                "nextDueDate" to device.nextDueDate,
                "disableFactoryReset" to device.disableFactoryReset,
                "disableSafeBoot" to device.disableSafeBoot,
                "disableUsbTransfer" to device.disableUsbTransfer,
                "disableUninstall" to device.disableUninstall,
                "commandVersion" to 1,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            batch.set(deviceRef, devicePayload)
            batch.set(policyRef, policyPayload)
            batch.set(cmdRef, buildCommandPayload(uid, device.id, initialCmd))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDeviceStatusAtomic(
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val batch = firestore.batch()
            val deviceRef = firestore.collection("devices").document(device.id)
            val policyRef = firestore.collection("devicePolicies").document(device.policyToken)
            val cmdRef = deviceRef.collection("commands").document(command.id)

            batch.update(
                deviceRef,
                mapOf(
                    "policyStatus" to device.policyStatus.rawValue,
                    "enrollmentStatus" to device.enrollmentStatus.rawValue,
                    "lockMessage" to sanitizeLockMessage(device.lockMessage),
                    "commandVersion" to device.commandVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(policyRef, buildPolicyUpdateMap(profile, device))
            batch.set(cmdRef, buildCommandPayload(uid, device.id, command))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateRestrictionsAtomic(
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val batch = firestore.batch()
            val deviceRef = firestore.collection("devices").document(device.id)
            val policyRef = firestore.collection("devicePolicies").document(device.policyToken)
            val cmdRef = deviceRef.collection("commands").document(command.id)

            batch.update(
                deviceRef,
                mapOf(
                    "disableFactoryReset" to device.disableFactoryReset,
                    "disableSafeBoot" to device.disableSafeBoot,
                    "disableUsbTransfer" to device.disableUsbTransfer,
                    "disableUninstall" to device.disableUninstall,
                    "commandVersion" to device.commandVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(policyRef, buildPolicyUpdateMap(profile, device))
            batch.set(cmdRef, buildCommandPayload(uid, device.id, command))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordPaymentAtomic(
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        payment: EmiPaymentRecord,
        unlockCommand: RetailerDeviceCommandRecord?
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val batch = firestore.batch()
            val deviceRef = firestore.collection("devices").document(device.id)
            val policyRef = firestore.collection("devicePolicies").document(device.policyToken)
            val payRef = deviceRef.collection("payments").document(payment.id)

            batch.update(
                deviceRef,
                mapOf(
                    "paidInstallments" to device.paidInstallments.coerceIn(0, device.tenureMonths.coerceIn(1, 60)),
                    "remainingAmount" to device.remainingAmount.coerceIn(0.0, device.loanAmount.coerceAtLeast(0.0)),
                    "nextDueDate" to device.nextDueDate,
                    "policyStatus" to device.policyStatus.rawValue,
                    "commandVersion" to device.commandVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                payRef,
                mapOf(
                    "ownerId" to uid,
                    "deviceId" to device.id,
                    "installmentNumber" to payment.installmentNumber.coerceIn(1, 60),
                    "amount" to payment.amount.coerceIn(1.0, 500_000.0),
                    "paymentMethod" to payment.paymentMethod.label,
                    "referenceNo" to payment.referenceNo.take(64),
                    "notes" to payment.notes.take(200),
                    "paidAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(policyRef, buildPolicyUpdateMap(profile, device))
            if (unlockCommand != null) {
                val cmdRef = deviceRef.collection("commands").document(unlockCommand.id)
                batch.set(cmdRef, buildCommandPayload(uid, device.id, unlockCommand))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun releaseNocAtomic(
        profile: RetailerProfile,
        device: FinancedDeviceRecord,
        command: RetailerDeviceCommandRecord
    ): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val batch = firestore.batch()
            val deviceRef = firestore.collection("devices").document(device.id)
            val policyRef = firestore.collection("devicePolicies").document(device.policyToken)
            val cmdRef = deviceRef.collection("commands").document(command.id)

            batch.update(
                deviceRef,
                mapOf(
                    "policyStatus" to "released",
                    "enrollmentStatus" to "released",
                    "remainingAmount" to 0.0,
                    "paidInstallments" to device.tenureMonths.coerceIn(1, 60),
                    "disableFactoryReset" to false,
                    "disableSafeBoot" to false,
                    "disableUsbTransfer" to false,
                    "disableUninstall" to false,
                    "commandVersion" to device.commandVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(policyRef, buildPolicyUpdateMap(profile, device))
            batch.set(cmdRef, buildCommandPayload(uid, device.id, command))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDeviceAtomic(device: FinancedDeviceRecord): Result<Unit> {
        val docPath = "devices/${device.id}"
        return try {
            val firestore = requireDb()
            requireUserId()
            val deviceRef = firestore.collection("devices").document(device.id)
            val paymentDocs = runCatching { deviceRef.collection("payments").get().await().documents }.getOrDefault(emptyList())
            val commandDocs = runCatching { deviceRef.collection("commands").get().await().documents }.getOrDefault(emptyList())

            val batch = firestore.batch()
            if (KistGuardValidators.isValidPolicyToken(device.policyToken)) {
                batch.delete(firestore.collection("deviceHeartbeats").document(device.policyToken))
                batch.delete(firestore.collection("devicePolicies").document(device.policyToken))
            }
            paymentDocs.forEach { batch.delete(it.reference) }
            commandDocs.forEach { batch.delete(it.reference) }
            batch.delete(deviceRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReleasedDeviceAtomic(device: FinancedDeviceRecord): Result<Unit> {
        return deleteDeviceAtomic(device)
    }

    private fun parseDeviceDocument(doc: DocumentSnapshot): FinancedDeviceRecord? {
        val data = doc.data ?: return null
        val deviceId = (data["id"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id
        if (deviceId.isBlank()) return null

        val createdMillis = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: System.currentTimeMillis()
        val updatedMillis = doc.getTimestamp(
            "updatedAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: createdMillis

        return FinancedDeviceRecord(
            id = deviceId,
            activationKey = (data["activationKey"] as? String).orEmpty(),
            policyToken = (data["policyToken"] as? String).orEmpty(),
            customerName = (data["customerName"] as? String).orEmpty(),
            customerPhone = (data["customerPhone"] as? String).orEmpty(),
            deviceBrand = (data["deviceBrand"] as? String).orEmpty(),
            deviceModel = (data["deviceModel"] as? String).orEmpty(),
            imei1 = (data["imei1"] as? String).orEmpty(),
            imei2 = (data["imei2"] as? String).orEmpty(),
            totalPrice = (data["totalPrice"] as? Number)?.toDouble() ?: 0.0,
            downPayment = (data["downPayment"] as? Number)?.toDouble() ?: 0.0,
            loanAmount = (data["loanAmount"] as? Number)?.toDouble() ?: 0.0,
            tenureMonths = (data["tenureMonths"] as? Number)?.toInt() ?: 6,
            monthlyEmi = (data["monthlyEmi"] as? Number)?.toDouble() ?: 0.0,
            paidInstallments = (data["paidInstallments"] as? Number)?.toInt() ?: 0,
            remainingAmount = (data["remainingAmount"] as? Number)?.toDouble() ?: 0.0,
            nextDueDate = (data["nextDueDate"] as? String).orEmpty(),
            policyStatus = PolicyStatus.fromRaw(data["policyStatus"] as? String),
            enrollmentStatus = EnrollmentStatus.fromRaw(data["enrollmentStatus"] as? String),
            lockTitle = "EMI Payment Overdue — Device Locked",
            lockMessage = (data["lockMessage"] as? String).orEmpty(),
            disableFactoryReset = (data["disableFactoryReset"] as? Boolean) ?: true,
            disableSafeBoot = (data["disableSafeBoot"] as? Boolean) ?: true,
            disableUsbTransfer = (data["disableUsbTransfer"] as? Boolean) ?: true,
            disableUninstall = (data["disableUninstall"] as? Boolean) ?: true,
            commandVersion = (data["commandVersion"] as? Number)?.toInt() ?: 1,
            createdAtMillis = createdMillis,
            updatedAtMillis = updatedMillis
        )
    }

    private fun buildPolicyUpdateMap(
        profile: RetailerProfile,
        device: FinancedDeviceRecord
    ): Map<String, Any> {
        val policyView = device.toDevicePolicy(profile)
        return mapOf(
            "policyStatus" to device.policyStatus.rawValue,
            "lockTitle" to sanitizeShortText(device.lockTitle, "EMI Status", 2, 100),
            "lockMessage" to sanitizeLockMessage(device.lockMessage),
            "shopName" to sanitizeShopName(profile.shopName),
            "supportPhone" to sanitizePhone(profile.supportPhone),
            "upiId" to profile.upiId.trim().take(80),
            "overdueAmount" to policyView.overdueAmount.coerceIn(0.0, 500_000.0),
            "nextDueDate" to device.nextDueDate,
            "disableFactoryReset" to device.disableFactoryReset,
            "disableSafeBoot" to device.disableSafeBoot,
            "disableUsbTransfer" to device.disableUsbTransfer,
            "disableUninstall" to device.disableUninstall,
            "commandVersion" to device.commandVersion,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    private fun buildCommandPayload(
        uid: String,
        deviceId: String,
        cmd: RetailerDeviceCommandRecord
    ): Map<String, Any> = mapOf(
        "ownerId" to uid,
        "deviceId" to deviceId,
        "commandType" to cmd.commandType.label,
        "message" to cmd.message.trim().ifBlank { "Command issued" }.take(280),
        "issuedAt" to FieldValue.serverTimestamp()
    )

    private fun sanitizeShopName(raw: String): String =
        sanitizeShortText(raw, "Parth Telecom", 2, 80)

    private fun sanitizeOwnerName(raw: String): String =
        sanitizeShortText(raw, "Retailer Admin", 2, 80)

    private fun sanitizePersonName(raw: String): String =
        sanitizeShortText(raw, "Customer", 2, 80)

    private fun sanitizeShortText(raw: String, fallback: String, min: Int, max: Int): String {
        val cleaned = raw.trim()
        return if (cleaned.length < min) fallback.take(max) else cleaned.take(max)
    }

    private fun sanitizePhone(phone: String): String {
        val cleaned = phone.trim().filter { it.isDigit() || it == '+' || it == '-' || it == ' ' }
        return if (cleaned.length >= 7) cleaned.take(20) else "+91 9876543210"
    }

    private fun sanitizeLockMessage(msg: String): String {
        val trimmed = msg.trim()
        return if (trimmed.length >= 5) trimmed.take(280) else "EMI payment overdue."
    }

    suspend fun fetchHeartbeatsForTokens(tokens: List<String>): Map<String, DeviceHeartbeatRecord> {
        val firestore = db ?: return emptyMap()
        if (auth?.currentUser?.uid.isNullOrBlank()) return emptyMap()
        val validTokens = tokens.map { it.trim() }
            .filter { KistGuardValidators.isValidPolicyToken(it) }
            .distinct()
        if (validTokens.isEmpty()) return emptyMap()

        return coroutineScope {
            validTokens.map { token ->
                async {
                    runCatching {
                        val snap = firestore.collection("deviceHeartbeats")
                            .document(token)
                            .get()
                            .await()
                        if (!snap.exists()) return@runCatching null
                        val data = snap.data ?: return@runCatching null
                        DeviceHeartbeatRecord(
                            policyToken = token,
                            isDeviceOwner = (data["isDeviceOwner"] as? Boolean) == true,
                            isDeviceAdmin = (data["isDeviceAdmin"] as? Boolean) == true,
                            frpEnabled = (data["frpEnabled"] as? Boolean) == true,
                            frpAccountCount = (data["frpAccountCount"] as? Number)?.toInt() ?: 0,
                            deviceModel = (data["deviceModel"] as? String).orEmpty(),
                            androidVersion = (data["androidVersion"] as? String).orEmpty(),
                            policyStatus = PolicyStatus.fromRaw(data["policyStatus"] as? String),
                            commandVersion = (data["commandVersion"] as? Number)?.toInt() ?: 1,
                            lastSeenAtMillis = (data["lastSeenAtMillis"] as? Number)?.toLong() ?: 0L
                        )
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull().associateBy { it.policyToken }
        }
    }

    private fun sanitizePackageName(pkg: String): String {
        val trimmed = pkg.trim().take(100)
        return if (Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$").matches(trimmed)) {
            trimmed
        } else {
            "com.aistudio.kistguard.dpcxqm"
        }
    }
}
