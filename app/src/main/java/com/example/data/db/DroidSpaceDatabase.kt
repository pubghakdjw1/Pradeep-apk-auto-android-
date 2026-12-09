package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [VirtualDeviceEntity::class, VirtualFileEntity::class],
    version = 3,
    exportSchema = false
)
abstract class DroidSpaceDatabase : RoomDatabase() {
    abstract fun virtualDao(): VirtualDao

    companion object {
        @Volatile
        private var INSTANCE: DroidSpaceDatabase? = null

        fun getInstance(context: Context): DroidSpaceDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DroidSpaceDatabase::class.java,
                    "droidspace_vm.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
