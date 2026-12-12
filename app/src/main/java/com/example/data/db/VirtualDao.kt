package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VirtualDao {
    @Query("SELECT * FROM virtual_devices ORDER BY lastBootedAt DESC, createdAt DESC")
    fun observeAllDevices(): Flow<List<VirtualDeviceEntity>>

    @Query("SELECT * FROM virtual_devices WHERE id = :vmId")
    fun observeDevice(vmId: Long): Flow<VirtualDeviceEntity?>

    @Query("SELECT * FROM virtual_devices WHERE id = :vmId")
    suspend fun getDeviceById(vmId: Long): VirtualDeviceEntity?

    @Query("SELECT COUNT(*) FROM virtual_devices")
    suspend fun getDeviceCount(): Int

    @Query("SELECT id FROM virtual_devices ORDER BY createdAt ASC")
    suspend fun getAllDeviceIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDevice(device: VirtualDeviceEntity): Long

    @Update
    suspend fun updateDevice(device: VirtualDeviceEntity)

    @Query("DELETE FROM virtual_devices WHERE id = :vmId")
    suspend fun deleteDeviceById(vmId: Long)

    @Query("SELECT * FROM virtual_files WHERE vmId = :vmId AND parentPath = :parentPath ORDER BY isDirectory DESC, name ASC")
    fun observeFilesInPath(vmId: Long, parentPath: String): Flow<List<VirtualFileEntity>>

    @Query("SELECT * FROM virtual_files WHERE vmId = :vmId")
    fun observeAllFilesForVm(vmId: Long): Flow<List<VirtualFileEntity>>

    @Query("SELECT * FROM virtual_files WHERE vmId = :vmId AND parentPath = :parentPath ORDER BY isDirectory DESC, name ASC")
    suspend fun getFilesInPath(vmId: Long, parentPath: String): List<VirtualFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: VirtualFileEntity): Long

    @Update
    suspend fun updateFile(file: VirtualFileEntity)

    @Query("DELETE FROM virtual_files WHERE id = :fileId")
    suspend fun deleteFileById(fileId: Long)

    @Query("DELETE FROM virtual_files WHERE vmId = :vmId AND category = 'CACHE'")
    suspend fun clearCacheFiles(vmId: Long)

    @Query("DELETE FROM virtual_files WHERE vmId = :vmId AND parentPath LIKE :pathPrefix || '%'")
    suspend fun deleteFilesUnderPath(vmId: Long, pathPrefix: String)

    @Query("SELECT * FROM virtual_installed_apps WHERE vmId = :vmId ORDER BY installedAt DESC, id DESC")
    fun observeCustomAppsForVm(vmId: Long): Flow<List<VirtualInstalledAppEntity>>

    @Query("SELECT * FROM virtual_installed_apps WHERE vmId = :vmId ORDER BY installedAt DESC, id DESC")
    suspend fun getCustomAppsForVm(vmId: Long): List<VirtualInstalledAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomApp(app: VirtualInstalledAppEntity): Long

    @Query("DELETE FROM virtual_installed_apps WHERE id = :appId")
    suspend fun deleteCustomAppById(appId: Long)

    @Query("DELETE FROM virtual_installed_apps WHERE vmId = :vmId")
    suspend fun deleteCustomAppsForVm(vmId: Long)
}
