package app.brumi.core.data.history

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** A destination the user navigated to. Stored on the device only, never on the server. */
@Entity(tableName = "recent_destination")
data class RecentDestination(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val visitedAtEpochMillis: Long,
    val distanceMeters: Int,
)

@Dao
interface RecentDestinationDao {
    @Query("SELECT * FROM recent_destination ORDER BY visitedAtEpochMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentDestination>>

    @Insert
    suspend fun insert(destination: RecentDestination): Long

    @Query("DELETE FROM recent_destination WHERE name = :name AND address = :address")
    suspend fun deleteSame(
        name: String,
        address: String,
    )

    /** Removes all but the [keep] most recent visits. */
    @Query(
        "DELETE FROM recent_destination WHERE id NOT IN " +
            "(SELECT id FROM recent_destination ORDER BY visitedAtEpochMillis DESC LIMIT :keep)",
    )
    suspend fun keepRecent(keep: Int)

    /**
     * One entry per destination: a new visit replaces the older one. Only the last [KEEP_RECENT] are kept: the history
     * screen never shows more, and older trips have no business staying on the phone.
     */
    @Transaction
    suspend fun upsertVisit(destination: RecentDestination) {
        deleteSame(destination.name, destination.address)
        insert(destination)
        keepRecent(KEEP_RECENT)
    }

    companion object {
        const val KEEP_RECENT = 200
    }

    @Query("DELETE FROM recent_destination")
    suspend fun clear()

    @Query("DELETE FROM recent_destination WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [RecentDestination::class], version = 1, exportSchema = true)
abstract class BrumiDatabase : RoomDatabase() {
    abstract fun recentDestinations(): RecentDestinationDao
}

@Singleton
class HistoryRepository
    @Inject
    constructor(private val dao: RecentDestinationDao) {
        fun recent(limit: Int = 50): Flow<List<RecentDestination>> = dao.observeRecent(limit)

        suspend fun add(destination: RecentDestination) {
            dao.upsertVisit(destination)
        }

        suspend fun clear() = dao.clear()

        suspend fun delete(id: Long) = dao.delete(id)
    }
