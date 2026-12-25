package com.hisaabkitaab.ledger.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String,
    val address: String = "",
    val extraInfo: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val reminderDateIso: String? = null
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("customerId")]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val type: String, // "GAVE" or "GOT"
    val amountPaise: Long,
    val note: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val attachmentUrisJoined: String = "", // pipe-separated "kind::name::uri" (max 4)
    val smsSentLog: String = ""            // newline-separated audit entries
)

@Entity(
    tableName = "call_recordings",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("customerId"), Index("contentUri", unique = true)]
)
data class CallRecordingEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val phone: String,
    val fileName: String,
    val contentUri: String,
    val recordedAtMillis: Long,
    val durationSec: Long = 0L,
    val contextNote: String = ""
)
