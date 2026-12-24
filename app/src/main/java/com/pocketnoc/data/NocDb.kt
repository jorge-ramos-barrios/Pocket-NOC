package com.pocketnoc.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(
    tableName = "samples",
    indices = [Index(value = ["endpointId", "ts"])]
)
data class SampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val endpointId: String,
    val ts: Long,
    val latencyMs: Long?,
    val status: String,
    val httpCode: Int?
)

@Dao
interface SampleDao {
    @Insert
    suspend fun insert(sample: SampleEntity)

    @Query(
        "SELECT 100.0 * SUM(CASE WHEN status = 'UP' THEN 1 ELSE 0 END) / COUNT(*) " +
            "FROM samples WHERE endpointId = :id AND ts >= :since"
    )
    suspend fun availability(id: String, since: Long): Double?

    @Query("SELECT * FROM samples WHERE endpointId = :id ORDER BY ts DESC LIMIT :limit")
    suspend fun recent(id: String, limit: Int): List<SampleEntity>

    @Query("SELECT * FROM samples WHERE endpointId = :id AND ts >= :since ORDER BY ts ASC")
    suspend fun rangeForEndpoint(id: String, since: Long): List<SampleEntity>

    @Query("DELETE FROM samples WHERE ts < :limit")
    suspend fun purge(limit: Long)
}

@Database(entities = [SampleEntity::class], version = 1, exportSchema = false)
abstract class NocDb : RoomDatabase() {
    abstract fun samples(): SampleDao

    companion object {
        @Volatile
        private var instance: NocDb? = null

        fun get(context: Context): NocDb {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NocDb::class.java,
                    "pocket_noc.db"
                ).fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
