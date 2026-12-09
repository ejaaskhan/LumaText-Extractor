package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "extractions")
data class ExtractionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val text: String,
    val language: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val charCount: Int = text.length
)
