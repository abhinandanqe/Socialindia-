package com.example.payments

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.example.utils.UpiPaymentManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lifecycle states tracked persistently on-device for Social India Pay transactions.
 */
enum class LocalTrackedPaymentStatus {
    INITIATED,
    APP_LAUNCHED,
    RETURNED_FROM_UPI,
    UTR_SUBMITTED,
    VERIFIED,
    FAILED
}

/**
 * Structured on-device payment record persisted in the local SharedPreferences JSON ledger.
 */
data class LocalTrackedPayment(
    val orderId: String,
    val title: String,
    val amount: Double,
    val payeeUpi: String,
    val appUsed: String,
    val utrNumber: String = "",
    val status: String = LocalTrackedPaymentStatus.INITIATED.name,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
    val deviceInfo: String = OnDevicePaymentTracker.currentDeviceInfo()
) {
    val statusEnum: LocalTrackedPaymentStatus
        get() = try {
            LocalTrackedPaymentStatus.valueOf(status)
        } catch (_: Exception) {
            LocalTrackedPaymentStatus.INITIATED
        }

    /**
     * Maps status to the 4-step on-device stepper:
     * 0 = Order Created, 1 = UPI App Opened, 2 = Submit UTR / Auto-Verify, 3 = Unlocked
     */
    val stepperIndex: Int
        get() = when (statusEnum) {
            LocalTrackedPaymentStatus.INITIATED -> 0
            LocalTrackedPaymentStatus.APP_LAUNCHED,
            LocalTrackedPaymentStatus.RETURNED_FROM_UPI -> 1
            LocalTrackedPaymentStatus.UTR_SUBMITTED,
            LocalTrackedPaymentStatus.FAILED -> 2
            LocalTrackedPaymentStatus.VERIFIED -> 3
        }
}

/**
 * OnDevicePaymentTracker:
 * Persistent on-device payment ledger for Social India Pay.
 * Tracks every payment locally (up to 100 recent orders) across:
 *   INITIATED -> APP_LAUNCHED -> RETURNED_FROM_UPI -> UTR_SUBMITTED -> VERIFIED / FAILED
 * and emits live updates via [trackedPaymentsFlow] so Compose UI stays synchronized.
 */
object OnDevicePaymentTracker {

    private const val PREFS_NAME = "social_india_pay_ledger"
    private const val KEY_LEDGER_JSON = "tracked_payments_json"
    private const val MAX_LEDGER_RECORDS = 100

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var isLoadedFromPrefs: Boolean = false

    private val _trackedPaymentsFlow = MutableStateFlow<List<LocalTrackedPayment>>(emptyList())
    val trackedPaymentsFlow: StateFlow<List<LocalTrackedPayment>> = _trackedPaymentsFlow.asStateFlow()

    /**
     * Initializes the on-device ledger from SharedPreferences. Safe to call repeatedly.
     */
    fun init(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(lock) {
            if (appContext == null) {
                appContext = appCtx
            }
            if (!isLoadedFromPrefs) {
                val loaded = readLedgerFromPrefs(getPrefs(appCtx))
                // Merge any in-memory entries created before init() was called
                val existingInMemory = _trackedPaymentsFlow.value
                val merged = mergeRecords(existingInMemory, loaded)
                _trackedPaymentsFlow.value = merged
                isLoadedFromPrefs = true
                if (existingInMemory.isNotEmpty()) {
                    writeLedgerToPrefs(getPrefs(appCtx), merged)
                }
            }
        }
    }

    /**
     * Records when a Social India Pay order is created/initiated on-device.
     */
    fun recordInitiated(
        context: Context? = null,
        orderId: String,
        title: String,
        amount: Double,
        payeeUpi: String,
        appUsed: String = SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        return upsertRecord(orderId) { existing ->
            LocalTrackedPayment(
                orderId = orderId,
                title = title.ifBlank { existing?.title ?: "Social India Pay Order" },
                amount = if (amount > 0.0) amount else (existing?.amount ?: 0.0),
                payeeUpi = payeeUpi.ifBlank { existing?.payeeUpi ?: "" },
                appUsed = appUsed.ifBlank { existing?.appUsed ?: SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME },
                utrNumber = existing?.utrNumber ?: "",
                status = existing?.status?.takeIf {
                    it == LocalTrackedPaymentStatus.VERIFIED.name
                } ?: LocalTrackedPaymentStatus.INITIATED.name,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    /**
     * Records when the user taps Pay and launches an external NPCI UPI app intent.
     */
    fun recordAppLaunched(
        context: Context? = null,
        orderId: String,
        appUsed: String,
        title: String = "",
        amount: Double = 0.0,
        payeeUpi: String = ""
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        return upsertRecord(orderId) { existing ->
            LocalTrackedPayment(
                orderId = orderId,
                title = title.ifBlank { existing?.title ?: "Social India Pay Order" },
                amount = if (amount > 0.0) amount else (existing?.amount ?: 0.0),
                payeeUpi = payeeUpi.ifBlank { existing?.payeeUpi ?: "" },
                appUsed = appUsed.ifBlank { existing?.appUsed ?: "UPI App" },
                utrNumber = existing?.utrNumber ?: "",
                status = LocalTrackedPaymentStatus.APP_LAUNCHED.name,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    /**
     * Records when the user returns to the app (onActivityResult or Lifecycle ON_RESUME) after visiting a UPI app.
     */
    fun recordReturnedFromUpi(
        context: Context? = null,
        orderId: String,
        appUsed: String? = null
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        return upsertRecord(orderId) { existing ->
            val currentStatus = existing?.statusEnum
            val nextStatus = when (currentStatus) {
                LocalTrackedPaymentStatus.VERIFIED,
                LocalTrackedPaymentStatus.UTR_SUBMITTED -> existing.status
                else -> LocalTrackedPaymentStatus.RETURNED_FROM_UPI.name
            }
            LocalTrackedPayment(
                orderId = orderId,
                title = existing?.title ?: "Social India Pay Order",
                amount = existing?.amount ?: 0.0,
                payeeUpi = existing?.payeeUpi ?: "",
                appUsed = appUsed?.takeIf { it.isNotBlank() } ?: existing?.appUsed ?: "UPI App",
                utrNumber = existing?.utrNumber ?: "",
                status = nextStatus,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    /**
     * Records when the user submits a 12-digit UTR or uploads a payment screenshot for verification.
     */
    fun recordUtrSubmitted(
        context: Context? = null,
        orderId: String,
        utrNumber: String,
        appUsed: String? = null,
        title: String = "",
        amount: Double = 0.0,
        payeeUpi: String = ""
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        val cleanUtr = utrNumber.trim()
        return upsertRecord(orderId) { existing ->
            LocalTrackedPayment(
                orderId = orderId,
                title = title.ifBlank { existing?.title ?: "Social India Pay Order" },
                amount = if (amount > 0.0) amount else (existing?.amount ?: 0.0),
                payeeUpi = payeeUpi.ifBlank { existing?.payeeUpi ?: "" },
                appUsed = appUsed?.takeIf { it.isNotBlank() } ?: existing?.appUsed ?: "UPI App",
                utrNumber = cleanUtr.ifBlank { existing?.utrNumber ?: "" },
                status = if (existing?.status == LocalTrackedPaymentStatus.VERIFIED.name) {
                    LocalTrackedPaymentStatus.VERIFIED.name
                } else {
                    LocalTrackedPaymentStatus.UTR_SUBMITTED.name
                },
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    /**
     * Records when the payment is verified and entitlement/order is unlocked.
     */
    fun recordVerified(
        context: Context? = null,
        orderId: String,
        utrNumber: String = "",
        appUsed: String? = null,
        title: String = "",
        amount: Double = 0.0,
        payeeUpi: String = ""
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        val cleanUtr = utrNumber.trim()
        return upsertRecord(orderId) { existing ->
            LocalTrackedPayment(
                orderId = orderId,
                title = title.ifBlank { existing?.title ?: "Social India Pay Order" },
                amount = if (amount > 0.0) amount else (existing?.amount ?: 0.0),
                payeeUpi = payeeUpi.ifBlank { existing?.payeeUpi ?: "" },
                appUsed = appUsed?.takeIf { it.isNotBlank() } ?: existing?.appUsed ?: SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME,
                utrNumber = cleanUtr.ifBlank { existing?.utrNumber ?: "" },
                status = LocalTrackedPaymentStatus.VERIFIED.name,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    /**
     * Records a cancelled or failed payment attempt on-device.
     */
    fun recordFailed(
        context: Context? = null,
        orderId: String,
        appUsed: String? = null,
        title: String = "",
        amount: Double = 0.0,
        payeeUpi: String = ""
    ): LocalTrackedPayment {
        ensureContext(context)
        val now = System.currentTimeMillis()
        return upsertRecord(orderId) { existing ->
            LocalTrackedPayment(
                orderId = orderId,
                title = title.ifBlank { existing?.title ?: "Social India Pay Order" },
                amount = if (amount > 0.0) amount else (existing?.amount ?: 0.0),
                payeeUpi = payeeUpi.ifBlank { existing?.payeeUpi ?: "" },
                appUsed = appUsed?.takeIf { it.isNotBlank() } ?: existing?.appUsed ?: "UPI App",
                utrNumber = existing?.utrNumber ?: "",
                status = if (existing?.status == LocalTrackedPaymentStatus.VERIFIED.name) {
                    LocalTrackedPaymentStatus.VERIFIED.name
                } else {
                    LocalTrackedPaymentStatus.FAILED.name
                },
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
                deviceInfo = existing?.deviceInfo?.ifBlank { currentDeviceInfo() } ?: currentDeviceInfo()
            )
        }
    }

    fun getPayment(orderId: String): LocalTrackedPayment? {
        if (orderId.isBlank()) return null
        return _trackedPaymentsFlow.value.firstOrNull { it.orderId == orderId }
    }

    fun observePayment(orderId: String): Flow<LocalTrackedPayment?> {
        return trackedPaymentsFlow.map { list ->
            if (orderId.isBlank()) null else list.firstOrNull { it.orderId == orderId }
        }
    }

    fun getRecentPayments(limit: Int = 20): List<LocalTrackedPayment> {
        return _trackedPaymentsFlow.value.take(limit.coerceAtLeast(1))
    }

    fun clearAll(context: Context? = null) {
        ensureContext(context)
        synchronized(lock) {
            _trackedPaymentsFlow.value = emptyList()
            appContext?.let { ctx ->
                getPrefs(ctx).edit().remove(KEY_LEDGER_JSON).apply()
            }
        }
    }

    /**
     * Maps known Android UPI package names to friendly display labels.
     */
    fun resolveUpiAppLabel(targetPackage: String?): String {
        return when (targetPackage?.trim()) {
            UpiPaymentManager.PKG_GPAY -> "GPay"
            UpiPaymentManager.PKG_PHONEPE -> "PhonePe"
            UpiPaymentManager.PKG_PAYTM -> "Paytm"
            UpiPaymentManager.PKG_BHIM -> "BHIM"
            null, "" -> "UPI App"
            else -> targetPackage.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    internal fun currentDeviceInfo(): String {
        return try {
            val manufacturer = (Build.MANUFACTURER ?: "Android").trim()
            val model = (Build.MODEL ?: "Device").trim()
            val release = (Build.VERSION.RELEASE ?: "").trim()
            val label = if (model.startsWith(manufacturer, ignoreCase = true)) {
                model
            } else {
                "$manufacturer $model"
            }.trim()
            if (release.isNotBlank()) "$label (Android $release)" else label
        } catch (_: Throwable) {
            "Android Device"
        }
    }

    private fun ensureContext(context: Context?) {
        if (context != null) {
            init(context)
        }
    }

    private fun upsertRecord(
        orderId: String,
        transform: (LocalTrackedPayment?) -> LocalTrackedPayment
    ): LocalTrackedPayment {
        val safeOrderId = orderId.ifBlank { "ORD_LOCAL_${System.currentTimeMillis()}" }
        synchronized(lock) {
            val currentList = _trackedPaymentsFlow.value
            val existing = currentList.firstOrNull { it.orderId == safeOrderId }
            val updated = transform(existing)
            val nextList = (listOf(updated) + currentList.filterNot { it.orderId == safeOrderId })
                .sortedByDescending { it.updatedAtMillis }
                .take(MAX_LEDGER_RECORDS)
            _trackedPaymentsFlow.value = nextList
            appContext?.let { ctx ->
                writeLedgerToPrefs(getPrefs(ctx), nextList)
            }
            return updated
        }
    }

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun mergeRecords(
        primary: List<LocalTrackedPayment>,
        secondary: List<LocalTrackedPayment>
    ): List<LocalTrackedPayment> {
        val byId = LinkedHashMap<String, LocalTrackedPayment>()
        for (item in primary + secondary) {
            val prev = byId[item.orderId]
            if (prev == null || item.updatedAtMillis >= prev.updatedAtMillis) {
                byId[item.orderId] = item
            }
        }
        return byId.values
            .sortedByDescending { it.updatedAtMillis }
            .take(MAX_LEDGER_RECORDS)
    }

    private fun readLedgerFromPrefs(prefs: SharedPreferences): List<LocalTrackedPayment> {
        val raw = prefs.getString(KEY_LEDGER_JSON, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = ArrayList<LocalTrackedPayment>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val orderId = obj.optString("orderId", "").trim()
                if (orderId.isBlank()) continue
                list.add(
                    LocalTrackedPayment(
                        orderId = orderId,
                        title = obj.optString("title", "Social India Pay Order"),
                        amount = obj.optDouble("amount", 0.0),
                        payeeUpi = obj.optString("payeeUpi", ""),
                        appUsed = obj.optString("appUsed", SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME),
                        utrNumber = obj.optString("utrNumber", ""),
                        status = obj.optString("status", LocalTrackedPaymentStatus.INITIATED.name),
                        createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                        updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                        deviceInfo = obj.optString("deviceInfo", currentDeviceInfo())
                    )
                )
            }
            list.sortedByDescending { it.updatedAtMillis }.take(MAX_LEDGER_RECORDS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeLedgerToPrefs(prefs: SharedPreferences, records: List<LocalTrackedPayment>) {
        try {
            val array = JSONArray()
            records.take(MAX_LEDGER_RECORDS).forEach { item ->
                val obj = JSONObject().apply {
                    put("orderId", item.orderId)
                    put("title", item.title)
                    put("amount", item.amount)
                    put("payeeUpi", item.payeeUpi)
                    put("appUsed", item.appUsed)
                    put("utrNumber", item.utrNumber)
                    put("status", item.status)
                    put("createdAtMillis", item.createdAtMillis)
                    put("updatedAtMillis", item.updatedAtMillis)
                    put("deviceInfo", item.deviceInfo)
                }
                array.put(obj)
            }
            prefs.edit().putString(KEY_LEDGER_JSON, array.toString()).apply()
        } catch (_: Exception) {
        }
    }
}
