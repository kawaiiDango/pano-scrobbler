package com.arn.scrobble.db

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomMetadataMappingsDao {
    @Query("SELECT count(1) FROM $tableName")
    fun count(): Flow<Int>

    @Query(
        """
        SELECT * FROM $tableName
        WHERE artist = :artist and album = ''
        ORDER BY _id DESC LIMIT 1
    """
    )
    suspend fun searchArtist(artist: String): CustomMetadataMapping?

    @Query(
        """
        SELECT * FROM $tableName
        WHERE artist = :artist and album = :album
        ORDER BY _id DESC LIMIT 1
    """
    )
    suspend fun searchAlbum(artist: String, album: String): CustomMetadataMapping?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(e: List<CustomMetadataMapping>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(e: List<CustomMetadataMapping>)

    @Delete
    suspend fun delete(e: CustomMetadataMapping)

    @Query("DELETE FROM $tableName")
    suspend fun nuke()

    companion object {
        const val tableName = "customMetadataMappings"
    }
}