package app.waymark.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Insert suspend fun insert(t: TrackEntity): Long
    @Update suspend fun update(t: TrackEntity)
    @Insert suspend fun insertPoints(p: List<TrackPointEntity>)
    @Query("SELECT * FROM tracks ORDER BY startedAt DESC") fun all(): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks WHERE id = :id") suspend fun get(id: Long): TrackEntity?
    @Query("SELECT * FROM track_points WHERE trackId = :id ORDER BY id") suspend fun points(id: Long): List<TrackPointEntity>
    @Query("DELETE FROM track_points WHERE trackId = :id") suspend fun deletePoints(id: Long)
    @Query("SELECT * FROM tracks WHERE endedAt IS NULL") suspend fun unfinished(): List<TrackEntity>
    @Query("UPDATE tracks SET name = :name WHERE id = :id") suspend fun rename(id: Long, name: String)
    @Query("DELETE FROM tracks WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface RouteDao {
    @Insert suspend fun insert(r: RouteEntity): Long
    @Update suspend fun update(r: RouteEntity)
    @Insert suspend fun insertPoints(p: List<RoutePointEntity>)
    @Query("SELECT * FROM routes ORDER BY updatedAt DESC") fun all(): Flow<List<RouteEntity>>
    @Query("SELECT * FROM routes WHERE id = :id") suspend fun get(id: Long): RouteEntity?
    @Query("SELECT * FROM route_points WHERE routeId = :id ORDER BY idx") suspend fun points(id: Long): List<RoutePointEntity>
    @Query("DELETE FROM route_points WHERE routeId = :id") suspend fun deletePoints(id: Long)
    @Query("UPDATE routes SET name = :name WHERE id = :id") suspend fun rename(id: Long, name: String)
    @Query("DELETE FROM routes WHERE id = :id") suspend fun delete(id: Long)

    @Transaction
    suspend fun replacePoints(id: Long, pts: List<RoutePointEntity>) { deletePoints(id); insertPoints(pts) }
}

@Dao
interface PinDao {
    @Insert suspend fun insert(p: PinEntity): Long
    @Update suspend fun update(p: PinEntity)
    @Query("SELECT * FROM pins ORDER BY createdAt DESC") fun all(): Flow<List<PinEntity>>
    @Query("SELECT * FROM pins WHERE id = :id") suspend fun get(id: Long): PinEntity?
    @Query("SELECT * FROM pins WHERE name = :name COLLATE NOCASE") suspend fun byName(name: String): List<PinEntity>
    @Query("SELECT * FROM pins WHERE instr(lower(name), lower(:q)) > 0 ORDER BY createdAt DESC LIMIT 6") suspend fun search(q: String): List<PinEntity>
    @Query("SELECT * FROM pins WHERE id IN (:ids) ORDER BY createdAt") suspend fun byIds(ids: List<Long>): List<PinEntity>
    @Query("SELECT * FROM pins ORDER BY createdAt") suspend fun everything(): List<PinEntity>
    @Query("DELETE FROM pins WHERE id = :id") suspend fun delete(id: Long)
}

// Version 2 adds the pins table. The automatic migration keeps every saved track and route.
@Database(
    entities = [TrackEntity::class, TrackPointEntity::class, RouteEntity::class, RoutePointEntity::class, PinEntity::class],
    version = 2, exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao
    abstract fun routes(): RouteDao
    abstract fun pins(): PinDao

    companion object {
        @Volatile private var inst: AppDatabase? = null
        fun get(context: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "waymark.db").build().also { inst = it }
        }
    }
}
