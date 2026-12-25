package com.tulalog.ledger.data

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
abstract class TulaLogDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun transactionDao(): TransactionDao
    abstract fun callRecordingDao(): CallRecordingDao

    companion object {
        @Volatile
        private var INSTANCE: TulaLogDatabase? = null

        fun getInstance(context: Context): TulaLogDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TulaLogDatabase::class.java,
                    "tulalog.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
