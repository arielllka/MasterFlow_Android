package com.ariellka.masterflow

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [AppointmentEntity::class, ServiceEntity::class, ClientEntity::class, SyncMetadata::class],
    version = 2, exportSchema = true)
abstract class MasterFlowDatabase : RoomDatabase() {
    abstract fun appointmentDao(): AppointmentDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE clients ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            }
        }
        @Volatile private var instance: MasterFlowDatabase? = null

        fun get(context: Context): MasterFlowDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MasterFlowDatabase::class.java,
                "masterflow.db").addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
