package com.arn.scrobble.db

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Entity(
    tableName = CustomMetadataMappingsDao.tableName,
    indices = [Index(value = ["artist", "album"], unique = true)]
)

@Serializable
data class CustomMetadataMapping(
    @PrimaryKey(autoGenerate = true)
    @Transient
    val _id: Long = 0,

    // SQLite (unlike SQL Server) chose that multiple NULL values do not count towards uniqueness in an index.
    // Use "" for null instead

    val artist: String = "",
    val album: String = "",
    val source: String,
    // file path or deezer/sporify id
    val path: String,
) {
    companion object {
        const val FILE_SOURCE = "file"
    }
}
