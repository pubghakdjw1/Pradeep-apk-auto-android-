package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [VirtualDeviceEntity::class, VirtualFileEntity::class],
    version = 4,
    exportSchema = false
)
abstract class DroidSpaceDatabase : RoomDatabase() {
    abstract fun virtualDao(): VirtualDao

    companion object {
        @Volatile
        private var INSTANCE: DroidSpaceDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaFirstName TEXT NOT NULL DEFAULT 'Aarav'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaLastName TEXT NOT NULL DEFAULT 'Sharma'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaUsername TEXT NOT NULL DEFAULT 'aarav_sharma91'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaEmail TEXT NOT NULL DEFAULT 'aarav.sharma91@gmail.com'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaPhone TEXT NOT NULL DEFAULT '9876543210'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaAddress TEXT NOT NULL DEFAULT '42, MG Road, Indiranagar'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaCity TEXT NOT NULL DEFAULT 'Bengaluru'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaState TEXT NOT NULL DEFAULT 'Karnataka'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaPinCode TEXT NOT NULL DEFAULT '560038'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaCountry TEXT NOT NULL DEFAULT 'India'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaDob TEXT NOT NULL DEFAULT '1999-06-14'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaGender TEXT NOT NULL DEFAULT 'Male'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN personaPassword TEXT NOT NULL DEFAULT 'Aar#8421!'")
            }
        }

        fun getInstance(context: Context): DroidSpaceDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DroidSpaceDatabase::class.java,
                    "droidspace_vm.db"
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
