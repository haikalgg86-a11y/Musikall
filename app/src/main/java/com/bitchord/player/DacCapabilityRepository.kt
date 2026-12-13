package com.bitchord.player

import android.content.Context
import android.hardware.usb.UsbDevice
import androidx.room.*
import java.util.concurrent.Executors

@Entity(tableName = "dac_capabilities")
data class DacCapabilityEntity(
    @PrimaryKey val deviceKey: String, val vendorId: Int, val productId: Int,
    val deviceName: String, val uacVersion: Int, val supportedSampleRates: List<Int>,
    val supportedBitDepths: List<Int>, val endpointType: String, val lastSeenAt: Long,
)

class IntListConverter {
    @TypeConverter fun encode(values: List<Int>) = values.joinToString(",")
    @TypeConverter fun decode(value: String) = value.split(',').mapNotNull(String::toIntOrNull)
}

@Dao interface DacCapabilityDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun save(value: DacCapabilityEntity)
    @Query("SELECT * FROM dac_capabilities WHERE deviceKey = :key LIMIT 1") fun find(key: String): DacCapabilityEntity?
    @Query("DELETE FROM dac_capabilities WHERE lastSeenAt < :cutoff") fun invalidate(cutoff: Long)
}

@Database(entities = [DacCapabilityEntity::class], version = 1, exportSchema = false)
@TypeConverters(IntListConverter::class)
abstract class DacCapabilityDatabase : RoomDatabase() { abstract fun dao(): DacCapabilityDao }

class DacCapabilityRepository(context: Context) {
    private val dao = Room.databaseBuilder(context, DacCapabilityDatabase::class.java, "dac-capabilities.db").build().dao()
    private val io = Executors.newSingleThreadExecutor()
    fun save(capability: DacCapabilityEntity) = io.execute { dao.save(capability) }
    fun findByDevice(device: UsbDevice, result: (DacCapabilityEntity?) -> Unit) = io.execute { result(dao.find(key(device.vendorId, device.productId))) }
    fun invalidateStale(days: Int = 30) = io.execute { dao.invalidate(System.currentTimeMillis() - days.coerceAtLeast(0) * 86_400_000L) }
    companion object { fun key(vendorId: Int, productId: Int) = "$vendorId:$productId" }
}
