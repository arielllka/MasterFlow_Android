package com.ariellka.masterflow

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [AppointmentEntity::class, ServiceEntity::class, ClientEntity::class, SyncMetadata::class, BackgroundSyncEntity::class],
    version = 3, exportSchema = true)
abstract class MasterFlowDatabase : RoomDatabase() {
    abstract fun appointmentDao(): AppointmentDao
    abstract fun backgroundSyncDao(): BackgroundSyncDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS background_sync (workId TEXT NOT NULL, status TEXT NOT NULL, progress INTEGER NOT NULL, attempt INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, errorCode TEXT, temporaryError INTEGER NOT NULL, retryNotBefore INTEGER, notified INTEGER NOT NULL, PRIMARY KEY(workId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_background_sync_createdAt ON background_sync(createdAt)")
            }
        }
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            }
        }
        @Volatile private var instance: MasterFlowDatabase? = null

        fun get(context: Context): MasterFlowDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MasterFlowDatabase::class.java,
                "masterflow.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
    }
}
