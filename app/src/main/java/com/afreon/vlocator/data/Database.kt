package com.afreon.vlocator.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class Transport { DATA, TEXT }

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    /** Per-pairing keys, encrypted with the Android Keystore master key. */
    val sendKeyWrapped: ByteArray,
    val receiveKeyWrapped: ByteArray,
    val safetyCode: String,
    /** Last counter used for a message to this device. Never reused. */
    val sendCounter: Long = 0,
    val receiveHighest: Long = 0,
    val receiveBitmap: Long = 0,
    /** Consent: this device may locate me. Off until the owner turns it on. */
    val shareWithThem: Boolean = false,
    val transport: Transport = Transport.DATA,
    val pairedAt: Long,
    /** Last time any authenticated message arrived from this device. */
    val lastHeardAt: Long? = null,
    /** The other phone removed the pairing. */
    val removedByPeer: Boolean = false,
    /** Subscription ID of the SIM to send from on dual-SIM phones. Null: the phone's default SMS SIM. */
    val simSubscriptionId: Int? = null,
)

enum class RequestState { SENDING, AWAITING, RECEIVED, TIMED_OUT, FAILED }

/** An outgoing location request and, once it arrives, its result. */
@Entity(
    tableName = "requests",
    foreignKeys = [ForeignKey(DeviceEntity::class, ["id"], ["deviceId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("deviceId", "counter")],
)
data class RequestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: Long,
    val counter: Long = 0,
    val transport: Transport,
    val createdAt: Long,
    val state: RequestState,
    val detail: String? = null,
    val delivered: Boolean = false,
    // Result
    val fixStatus: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyM: Int? = null,
    val fixTimeMs: Long? = null,
    val fixSource: Int? = null,
    val receivedAt: Long? = null,
)

enum class ActivityKind {
    REQUEST_ANSWERED, REQUEST_REFUSED, REQUEST_IGNORED, UNKNOWN_MESSAGE, REPLAY_REJECTED,
    PAIRED, UNPAIRED, PEER_UNPAIRED, SHARING_CHANGED, CONNECTION_TEST,
}

/** The visible record of what the app did on the owner's behalf. */
@Entity(tableName = "activity", indices = [Index("time")])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val deviceId: Long?,
    val deviceName: String,
    val kind: ActivityKind,
    val detail: String,
)

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices")
    suspend fun all(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE id = :id")
    fun observe(id: Long): Flow<DeviceEntity?>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun get(id: Long): DeviceEntity?

    @Insert
    suspend fun insert(device: DeviceEntity): Long

    @Update
    suspend fun update(device: DeviceEntity)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE devices SET sendCounter = sendCounter + 1 WHERE id = :id")
    suspend fun bumpSendCounter(id: Long)

    @Query("SELECT sendCounter FROM devices WHERE id = :id")
    suspend fun sendCounter(id: Long): Long

    /** Reserves the next message counter. Committed before the message is sent, so it is never reused. */
    @Transaction
    suspend fun nextSendCounter(id: Long): Long {
        bumpSendCounter(id)
        return sendCounter(id)
    }

    @Query("UPDATE devices SET receiveHighest = :highest, receiveBitmap = :bitmap, lastHeardAt = :at WHERE id = :id")
    suspend fun updateReceiveWindow(id: Long, highest: Long, bitmap: Long, at: Long)
}

@Dao
interface RequestDao {
    @Insert
    suspend fun insert(request: RequestEntity): Long

    @Update
    suspend fun update(request: RequestEntity)

    @Query("SELECT * FROM requests WHERE id = :id")
    suspend fun get(id: Long): RequestEntity?

    @Query("SELECT * FROM requests WHERE deviceId = :deviceId AND counter = :counter")
    suspend fun byCounter(deviceId: Long, counter: Long): RequestEntity?

    @Query("SELECT * FROM requests WHERE deviceId = :deviceId ORDER BY id DESC LIMIT 1")
    suspend fun latestFor(deviceId: Long): RequestEntity?

    /** Latest request per device, for status display. */
    @Query("SELECT * FROM requests WHERE id IN (SELECT MAX(id) FROM requests GROUP BY deviceId)")
    fun observeLatestPerDevice(): Flow<List<RequestEntity>>

    /** Latest request that brought back a location, per device. */
    @Query("""SELECT * FROM requests WHERE id IN
        (SELECT MAX(id) FROM requests WHERE latitude IS NOT NULL GROUP BY deviceId)""")
    fun observeLatestFixPerDevice(): Flow<List<RequestEntity>>

    @Query("SELECT COUNT(*) FROM requests WHERE deviceId = :deviceId AND createdAt > :since")
    suspend fun countSince(deviceId: Long, since: Long): Int

    @Query("DELETE FROM requests")
    suspend fun deleteAll()
}

@Dao
interface ActivityDao {
    @Insert
    suspend fun insert(entry: ActivityEntity)

    @Query("SELECT * FROM activity ORDER BY time DESC LIMIT 300")
    fun observeRecent(): Flow<List<ActivityEntity>>

    @Query("SELECT COUNT(*) FROM activity WHERE deviceId = :deviceId AND kind = :kind AND time > :since")
    suspend fun countSince(deviceId: Long, kind: ActivityKind, since: Long): Int

    @Query("SELECT MAX(time) FROM activity WHERE deviceId = :deviceId AND kind = :kind")
    suspend fun lastTime(deviceId: Long, kind: ActivityKind): Long?

    @Query("DELETE FROM activity")
    suspend fun deleteAll()
}

@Database(
    entities = [DeviceEntity::class, RequestEntity::class, ActivityEntity::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)], // 2: devices.simSubscriptionId
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
    abstract fun requests(): RequestDao
    abstract fun activity(): ActivityDao

    companion object {
        fun create(context: Context) =
            Room.databaseBuilder(context, AppDatabase::class.java, "vlocator.db").build()
    }
}
