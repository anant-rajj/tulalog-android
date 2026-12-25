package com.hisaabkitaab.ledger.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers")
    suspend fun getAllOnce(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(customer: CustomerEntity)

    @Delete
    suspend fun delete(customer: CustomerEntity)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestampMillis ASC, id ASC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE customerId = :customerId ORDER BY timestampMillis ASC, id ASC")
    fun observeForCustomer(customerId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE customerId = :customerId ORDER BY timestampMillis ASC, id ASC")
    suspend fun getForCustomerOnce(customerId: String): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tx: TransactionEntity)

    @Delete
    suspend fun delete(tx: TransactionEntity)
}

@Dao
interface CallRecordingDao {
    @Query("SELECT * FROM call_recordings WHERE customerId = :customerId ORDER BY recordedAtMillis DESC")
    fun observeForCustomer(customerId: String): Flow<List<CallRecordingEntity>>

    @Query("SELECT * FROM call_recordings WHERE customerId = :customerId ORDER BY recordedAtMillis DESC")
    suspend fun getForCustomerOnce(customerId: String): List<CallRecordingEntity>

    @Query("SELECT contentUri FROM call_recordings")
    suspend fun getAllIndexedUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<CallRecordingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CallRecordingEntity)

    @Update
    suspend fun update(item: CallRecordingEntity)

    @Delete
    suspend fun delete(item: CallRecordingEntity)
}
