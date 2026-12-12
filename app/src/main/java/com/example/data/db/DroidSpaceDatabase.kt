package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [VirtualDeviceEntity::class, VirtualFileEntity::class, VirtualInstalledAppEntity::class],
    version = 6,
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

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnProtocol TEXT NOT NULL DEFAULT 'HTTP'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnHost TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnPort INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnUsername TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnPassword TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnExitIp TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnExitCountry TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnLatencyMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN vpnStatusLabel TEXT NOT NULL DEFAULT 'Direct'")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN gmsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN gmsVersionName TEXT NOT NULL DEFAULT '25.08.33'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN gmsVersionCode INTEGER NOT NULL DEFAULT 250833038")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN playStoreVersion TEXT NOT NULL DEFAULT '45.1.12-31'")
                db.execSQL("ALTER TABLE virtual_devices ADD COLUMN gsfId TEXT NOT NULL DEFAULT '3A9F82C1D4E07B12'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `virtual_installed_apps` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `vmId` INTEGER NOT NULL,
                        `appName` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `launchUrl` TEXT NOT NULL,
                        `category` TEXT NOT NULL DEFAULT 'Social',
                        `versionName` TEXT NOT NULL DEFAULT '1.0.0',
                        `storageMb` INTEGER NOT NULL DEFAULT 64,
                        `ramMb` INTEGER NOT NULL DEFAULT 96,
                        `accentHex` TEXT NOT NULL DEFAULT '#22D3EE',
                        `installedAt` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`vmId`) REFERENCES `virtual_devices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_virtual_installed_apps_vmId` ON `virtual_installed_apps` (`vmId`)")
            }
        }

        fun getInstance(context: Context): DroidSpaceDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DroidSpaceDatabase::class.java,
                    "droidspace_vm.db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
