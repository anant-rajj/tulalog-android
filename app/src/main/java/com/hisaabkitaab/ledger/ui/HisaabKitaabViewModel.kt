package com.hisaabkitaab.ledger.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hisaabkitaab.ledger.data.CallRecordingEntity
import com.hisaabkitaab.ledger.data.CustomerEntity
import com.hisaabkitaab.ledger.data.TransactionEntity
import com.hisaabkitaab.ledger.data.HisaabKitaabDatabase
import com.hisaabkitaab.ledger.util.CallRecordingScanner
import com.hisaabkitaab.ledger.util.CollectionReminderScheduler
import com.hisaabkitaab.ledger.util.CustomerPhotoHelper
import com.hisaabkitaab.ledger.util.ProfilePrefs
import com.hisaabkitaab.ledger.util.ProfileSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class CustomerSummary(
    val customer: CustomerEntity,
    val balancePaise: Long,
    val lastTxMillis: Long?
)

data class HomeUiState(
    val businessName: String = "My Business",
    val location: String = "Location not set",
    val totalYouWillGetPaise: Long = 0L,
    val totalYouWillGivePaise: Long = 0L,
    val customers: List<CustomerSummary> = emptyList()
)

class HisaabKitaabViewModel(
    application: Application,
    private val db: HisaabKitaabDatabase
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("hisaabkitaab_prefs", Context.MODE_PRIVATE)
    private val _bizName = MutableStateFlow(prefs.getString("biz_name", "My Business") ?: "My Business")
    private val _bizLoc = MutableStateFlow(prefs.getString("biz_loc", "Moradabad, Uttar Pradesh") ?: "Moradabad, Uttar Pradesh")
    private val _safFolderUri = MutableStateFlow(prefs.getString("call_rec_tree_uri", null))
    val safFolderUri: StateFlow<String?> = _safFolderUri
    private val _profile = MutableStateFlow(ProfilePrefs.load(application))
    val profile: StateFlow<ProfileSettings> = _profile

    fun updateProfile(settings: ProfileSettings) {
        ProfilePrefs.save(getApplication(), settings)
        _profile.value = ProfilePrefs.load(getApplication())
        if (settings.ownerName.isNotBlank()) {
            _bizName.value = settings.ownerName.trim()
            prefs.edit().putString("biz_name", settings.ownerName.trim()).apply()
        }
    }

    val homeState: StateFlow<HomeUiState> = combine(
        _bizName,
        _bizLoc,
        db.customerDao().observeAll(),
        db.transactionDao().observeAll()
    ) { biz, loc, customers, txs ->
        val grouped = txs.groupBy { it.customerId }
        var totalGet = 0L
        var totalGive = 0L

        val summaries = customers.map { c ->
            val list = grouped[c.id].orEmpty()
            var bal = 0L
            for (t in list) {
                bal += if (t.type == "GAVE") t.amountPaise else -t.amountPaise
            }
            if (bal > 0) totalGet += bal else if (bal < 0) totalGive += -bal
            CustomerSummary(c, bal, list.maxOfOrNull { it.timestampMillis })
        }.sortedByDescending { it.lastTxMillis ?: it.customer.createdAtMillis }

        HomeUiState(biz, loc, totalGet, totalGive, summaries)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun updateBusiness(name: String, loc: String) {
        val cleanName = name.ifBlank { "My Business" }
        _bizName.value = cleanName
        _bizLoc.value = loc
        prefs.edit().putString("biz_name", cleanName).putString("biz_loc", loc).apply()
    }

    fun observeCustomer(id: String): Flow<CustomerEntity?> = db.customerDao().observeById(id)
    fun observeTransactions(customerId: String): Flow<List<TransactionEntity>> = db.transactionDao().observeForCustomer(customerId)
    fun observeRecordings(customerId: String): Flow<List<CallRecordingEntity>> = db.callRecordingDao().observeForCustomer(customerId)

    fun saveCustomer(
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        extraInfo: String,
        onDone: (String) -> Unit
    ) {
        viewModelScope.launch {
            val id = existingId ?: ("cust_" + UUID.randomUUID().toString().take(8))
            val entity = CustomerEntity(
                id = id,
                name = name.trim(),
                phone = phone.filter { it.isDigit() }.takeLast(10),
                address = address.trim(),
                extraInfo = extraInfo.trim()
            )
            db.customerDao().upsert(entity)
            onDone(id)
        }
    }

    fun setReminderDate(customer: CustomerEntity, dateIso: String?) {
        viewModelScope.launch {
            db.customerDao().upsert(customer.copy(reminderDateIso = dateIso))
        }
    }

    fun deleteCustomer(customer: CustomerEntity) {
        val ctx = getApplication<Application>()
        CollectionReminderScheduler.cancel(ctx, customer.id)
        CustomerPhotoHelper.deletePhoto(ctx, customer.id)
        ProfilePrefs.clearCustomerChannel(ctx, customer.id)
        viewModelScope.launch { db.customerDao().delete(customer) }
    }

    fun saveTransaction(
        customerId: String,
        type: String,
        amountPaise: Long,
        note: String,
        timestampMillis: Long,
        attachmentUrisJoined: String
    ) {
        viewModelScope.launch {
            db.transactionDao().upsert(
                TransactionEntity(
                    id = "tx_" + UUID.randomUUID().toString().take(8),
                    customerId = customerId,
                    type = type,
                    amountPaise = amountPaise,
                    note = note.trim(),
                    timestampMillis = timestampMillis,
                    attachmentUrisJoined = attachmentUrisJoined
                )
            )
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch { db.transactionDao().delete(tx) }
    }

    fun saveSafFolderAndScan(treeUri: Uri, onScanned: (Int) -> Unit) {
        val ctx = getApplication<Application>()
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val uriStr = treeUri.toString()
        _safFolderUri.value = uriStr
        prefs.edit().putString("call_rec_tree_uri", uriStr).apply()
        rescanSafFolder(onScanned)
    }

    fun rescanSafFolder(onScanned: (Int) -> Unit) {
        val uriStr = _safFolderUri.value ?: return onScanned(0)
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val customers = db.customerDao().getAllOnce()
            val existing = db.callRecordingDao().getAllIndexedUris().toSet()
            val found = CallRecordingScanner.scanFolderAndMatch(ctx, Uri.parse(uriStr), customers, existing)
            if (found.isNotEmpty()) {
                db.callRecordingDao().insertAllIgnore(found)
            }
            onScanned(found.size)
        }
    }

    fun autoScanPhoneRecordings(onScanned: (Int) -> Unit) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val customers = db.customerDao().getAllOnce()
            val existing = db.callRecordingDao().getAllIndexedUris().toSet()
            val found = CallRecordingScanner.autoScanMediaStore(ctx, customers, existing)
            if (found.isNotEmpty()) {
                db.callRecordingDao().insertAllIgnore(found)
            }
            onScanned(found.size)
        }
    }

    fun attachManualRecording(customer: CustomerEntity, audioUri: Uri, fileName: String) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    audioUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val dur = CallRecordingScanner.extractDurationSec(ctx, audioUri)
            db.callRecordingDao().upsert(
                CallRecordingEntity(
                    id = "rec_" + UUID.randomUUID().toString().take(8),
                    customerId = customer.id,
                    phone = customer.phone,
                    fileName = fileName,
                    contentUri = audioUri.toString(),
                    recordedAtMillis = System.currentTimeMillis(),
                    durationSec = dur
                )
            )
        }
    }

    fun updateRecordingNote(recording: CallRecordingEntity, note: String) {
        viewModelScope.launch {
            db.callRecordingDao().update(recording.copy(contextNote = note))
        }
    }

    fun setCollectionDate(customer: CustomerEntity, dateIso: String?) {
        viewModelScope.launch {
            db.customerDao().upsert(customer.copy(reminderDateIso = dateIso))
        }
    }

    fun deleteRecording(recording: CallRecordingEntity) {
        viewModelScope.launch { db.callRecordingDao().delete(recording) }
    }

    class Factory(
        private val app: Application,
        private val db: HisaabKitaabDatabase
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HisaabKitaabViewModel(app, db) as T
        }
    }
}
