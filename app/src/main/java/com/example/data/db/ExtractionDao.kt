package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExtractionDao {
    @Query("SELECT * FROM extractions ORDER BY timestampMillis DESC")
    fun getAll(): Flow<List<ExtractionEntity>>

    @Query("SELECT * FROM extractions ORDER BY timestampMillis DESC LIMIT :limit")
    fun getRecent(limit: Int): Flow<List<ExtractionEntity>>

    @Query(
        """
        SELECT * FROM extractions
        WHERE text LIKE '%' || :query || '%' OR language LIKE '%' || :query || '%'
        ORDER BY timestampMillis DESC
        """
    )
    fun search(query: String): Flow<List<ExtractionEntity>>

    @Query("SELECT * FROM extractions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ExtractionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExtractionEntity): Long

    @Update
    suspend fun update(entity: ExtractionEntity)

    @Query("DELETE FROM extractions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM extractions")
    suspend fun clearAll()
}
