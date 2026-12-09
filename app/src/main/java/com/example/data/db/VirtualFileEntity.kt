package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "virtual_files",
    foreignKeys = [
        ForeignKey(
            entity = VirtualDeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["vmId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["vmId", "parentPath"])]
)
data class VirtualFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vmId: Long,
    val parentPath: String,
    val name: String,
    val isDirectory: Boolean,
    val content: String = "",
    val sizeBytes: Long = 0L,
    val category: String = "DOCS", // SYSTEM, APP, MEDIA, DOCS, CACHE
    val updatedAt: Long = System.currentTimeMillis()
)
