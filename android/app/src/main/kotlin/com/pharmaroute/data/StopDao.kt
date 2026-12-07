package com.pharmaroute.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StopDao {
    @Query("SELECT * FROM stops")
    fun observeStops(): Flow<List<Stop>>

    @Query("SELECT * FROM stops")
    suspend fun stops(): List<Stop>

    @Query("SELECT * FROM stops WHERE id = :id")
    suspend fun stop(id: String): Stop?

    @Upsert
    suspend fun upsert(stop: Stop)

    @Upsert
    suspend fun upsertAll(stops: List<Stop>)

    @Query("DELETE FROM stops WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE stops SET sequence = sequence + 1 WHERE status = 'PENDING' AND sequence >= :from")
    suspend fun shiftPendingFrom(from: Int)

    @Query("SELECT COUNT(*) FROM stops WHERE status = 'PENDING' AND sequence = :sequence")
    suspend fun pendingAt(sequence: Int): Int

    @Query("SELECT MAX(sequence) FROM stops")
    suspend fun maxSequence(): Int?

    @Query("DELETE FROM stops")
    suspend fun clearStops()

    @Insert
    suspend fun insertEvent(event: StopEvent)

    @Query("SELECT * FROM stop_events ORDER BY at")
    fun observeEvents(): Flow<List<StopEvent>>

    @Query("SELECT * FROM stop_events ORDER BY at")
    suspend fun events(): List<StopEvent>

    @Query("DELETE FROM stop_events")
    suspend fun clearEvents()

    @Insert
    suspend fun enqueue(event: OutboxEvent)

    @Query("SELECT * FROM outbox ORDER BY id LIMIT :limit")
    suspend fun outbox(limit: Int = 50): List<OutboxEvent>

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeOutboxCount(): Flow<Int>

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun dequeue(id: Long)

    @Query("UPDATE outbox SET attempts = attempts + 1 WHERE id = :id")
    suspend fun markAttempt(id: Long)

    @Query("DELETE FROM outbox")
    suspend fun clearOutbox()

    @Query("SELECT * FROM route_meta WHERE id = 0")
    fun observeMeta(): Flow<RouteMeta?>

    @Query("SELECT * FROM route_meta WHERE id = 0")
    suspend fun meta(): RouteMeta?

    @Upsert
    suspend fun upsertMeta(meta: RouteMeta)

    @Query("SELECT * FROM route_geometry ORDER BY segmentIndex")
    fun observeGeometry(): Flow<List<RouteGeometry>>

    @Query("SELECT * FROM route_geometry ORDER BY segmentIndex")
    suspend fun geometry(): List<RouteGeometry>

    @Insert
    suspend fun insertGeometry(rows: List<RouteGeometry>)

    // --- Delivery history ---

    @Query("SELECT * FROM delivery_history ORDER BY completedAt DESC")
    fun observeHistory(): Flow<List<DeliveryRecord>>

    @Query("SELECT * FROM delivery_history ORDER BY completedAt DESC")
    suspend fun history(): List<DeliveryRecord>

    /** Ignore: a record that already exists (same stop) is kept as is, so restoring twice is safe. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistory(rows: List<DeliveryRecord>)

    @Query("DELETE FROM route_geometry")
    suspend fun clearGeometry()
}
