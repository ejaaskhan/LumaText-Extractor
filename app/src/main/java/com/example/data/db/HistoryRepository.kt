package com.example.data.db

import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val dao: ExtractionDao) {

    val allExtractions: Flow<List<ExtractionEntity>> = dao.getAll()

    fun recentExtractions(limit: Int = 5): Flow<List<ExtractionEntity>> = dao.getRecent(limit)

    fun searchExtractions(query: String): Flow<List<ExtractionEntity>> {
        return if (query.isBlank()) dao.getAll() else dao.search(query.trim())
    }

    suspend fun getById(id: Long): ExtractionEntity? = dao.getById(id)

    suspend fun insert(
        text: String,
        language: String,
        durationMs: Long,
        timestampMillis: Long = System.currentTimeMillis()
    ): Long {
        return dao.insert(
            ExtractionEntity(
                text = text,
                language = language,
                timestampMillis = timestampMillis,
                durationMs = durationMs,
                charCount = text.length
            )
        )
    }

    suspend fun updateText(id: Long, newText: String, language: String, durationMs: Long): Long {
        val existing = dao.getById(id)
        return if (existing != null) {
            dao.update(
                existing.copy(
                    text = newText,
                    language = language,
                    charCount = newText.length
                )
            )
            id
        } else {
            insert(text = newText, language = language, durationMs = durationMs)
        }
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}
