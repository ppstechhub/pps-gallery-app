package com.auragallery.app.data.local

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorites")
data class FavoriteEntity(@PrimaryKey val mediaId: Long)

@Entity(tableName = "album_prefs")
data class AlbumPrefEntity(
    @PrimaryKey val bucketId: String,
    val isPinned: Boolean = false,
    val usageCount: Int = 0
)

@Dao
interface FavoriteDao {
    @Query("SELECT mediaId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaId = :mediaId")
    suspend fun removeFavorite(mediaId: Long)

    @Query("SELECT * FROM album_prefs")
    fun observeAlbumPrefs(): Flow<List<AlbumPrefEntity>>

    @Query("SELECT * FROM album_prefs WHERE bucketId = :bucketId LIMIT 1")
    suspend fun getAlbumPref(bucketId: String): AlbumPrefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbumPref(pref: AlbumPrefEntity)
}

@Database(
    entities = [FavoriteEntity::class, AlbumPrefEntity::class],
    version = 2,
    exportSchema = false
)
abstract class FavoritesDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        @Volatile private var INSTANCE: FavoritesDatabase? = null
        fun getInstance(context: Context): FavoritesDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FavoritesDatabase::class.java,
                    "pps_gallery.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}