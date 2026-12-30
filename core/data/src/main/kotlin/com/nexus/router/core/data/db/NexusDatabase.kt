package com.nexus.router.core.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

enum class DeviceCategory(val label: String) {
    PHONE("Phones"),
    COMPUTER("Computers"),
    TABLET("Tablets"),
    SMART_TV("Smart TVs"),
    GAMING_CONSOLE("Gaming Consoles"),
    IOT("IoT Devices"),
    OTHER("Other");

    companion object {
        fun fromNameOrDefault(raw: String): DeviceCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class DeviceIconKey(val label: String) {
    SMARTPHONE("Phone"),
    LAPTOP("Laptop"),
    DESKTOP("Desktop"),
    TABLET("Tablet"),
    TV("Smart TV"),
    GAMEPAD("Console"),
    IOT_HUB("IoT Sensor"),
    SPEAKER("Speaker"),
    CAMERA("Camera"),
    PRINTER("Printer"),
    SERVER("Server"),
    WATCH("Wearable"),
    GENERIC("Device");

    companion object {
        fun fromNameOrDefault(raw: String): DeviceIconKey =
            entries.firstOrNull { it.name == raw } ?: GENERIC

        fun defaultFor(category: DeviceCategory): DeviceIconKey = when (category) {
            DeviceCategory.PHONE -> SMARTPHONE
            DeviceCategory.COMPUTER -> LAPTOP
            DeviceCategory.TABLET -> TABLET
            DeviceCategory.SMART_TV -> TV
            DeviceCategory.GAMING_CONSOLE -> GAMEPAD
            DeviceCategory.IOT -> IOT_HUB
            DeviceCategory.OTHER -> GENERIC
        }
    }
}

@Entity(tableName = "known_devices")
data class KnownDeviceEntity(
    @PrimaryKey val macAddress: String,
    val customName: String = "",
    val routerHostName: String = "",
    val category: String = DeviceCategory.OTHER.name,
    val iconKey: String = DeviceIconKey.GENERIC.name,
    val description: String = "",
    val trusted: Boolean = false,
    val isNew: Boolean = true,
    val lastIp: String = "",
    val lastMedium: String = "UNKNOWN",
    val firstSeenMs: Long = System.currentTimeMillis(),
    val lastSeenMs: Long = System.currentTimeMillis(),
    val connectionCount: Int = 1
)

@Entity(
    tableName = "connection_events",
    indices = [Index(value = ["macAddress", "timestampMs"])]
)
data class ConnectionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val macAddress: String,
    val eventType: String, // "CONNECTED" or "DISCONNECTED"
    val ipAddress: String,
    val medium: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val action: String,
    val detail: String,
    val success: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

@Dao
interface DeviceDao {
    @Query("SELECT * FROM known_devices ORDER BY lastSeenMs DESC")
    fun observeAllDevices(): Flow<List<KnownDeviceEntity>>

    @Query("SELECT * FROM known_devices")
    suspend fun getAllDevicesOnce(): List<KnownDeviceEntity>

    @Query("SELECT * FROM known_devices WHERE macAddress = :mac LIMIT 1")
    suspend fun getDevice(mac: String): KnownDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: KnownDeviceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevices(devices: List<KnownDeviceEntity>)

    @Query("UPDATE known_devices SET customName = :name, category = :category, iconKey = :iconKey, description = :description, trusted = :trusted, isNew = 0 WHERE macAddress = :mac")
    suspend fun updateMetadata(
        mac: String,
        name: String,
        category: String,
        iconKey: String,
        description: String,
        trusted: Boolean
    )

    @Query("UPDATE known_devices SET trusted = :trusted, isNew = 0 WHERE macAddress = :mac")
    suspend fun setTrusted(mac: String, trusted: Boolean)

    @Query("SELECT * FROM connection_events WHERE macAddress = :mac ORDER BY timestampMs DESC LIMIT 40")
    fun observeHistoryForDevice(mac: String): Flow<List<ConnectionEventEntity>>

    @Insert
    suspend fun insertEvent(event: ConnectionEventEntity)

    @Query("DELETE FROM connection_events WHERE timestampMs < :cutoffMs")
    suspend fun pruneOldEvents(cutoffMs: Long)
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestampMs DESC LIMIT 100")
    fun observeLogs(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(log: AuditLogEntity)
}

@Database(
    entities = [
        KnownDeviceEntity::class,
        ConnectionEventEntity::class,
        AuditLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NexusDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun auditDao(): AuditDao
}
