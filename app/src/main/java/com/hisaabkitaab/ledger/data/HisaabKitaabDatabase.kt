package com.hisaabkitaab.ledger.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CustomerEntity::class,
        TransactionEntity::class,
        CallRecordingEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HisaabKitaabDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun transactionDao(): TransactionDao
    abstract fun callRecordingDao(): CallRecordingDao

    companion object {
        @Volatile
        private var INSTANCE: HisaabKitaabDatabase? = null

        fun getInstance(context: Context): HisaabKitaabDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HisaabKitaabDatabase::class.java,
                    "hisaab_kitaab.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
