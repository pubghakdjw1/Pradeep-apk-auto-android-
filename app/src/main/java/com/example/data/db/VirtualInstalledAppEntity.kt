package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "virtual_installed_apps",
    foreignKeys = [
        ForeignKey(
            entity = VirtualDeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["vmId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("vmId")]
)
data class VirtualInstalledAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vmId: Long,
    val appName: String,
    val packageName: String,
    val launchUrl: String,
    val category: String = "Social",
    val versionName: String = "1.0.0",
    val storageMb: Int = 64,
    val ramMb: Int = 96,
    val accentHex: String = "#22D3EE",
    val installedAt: Long = System.currentTimeMillis()
)
