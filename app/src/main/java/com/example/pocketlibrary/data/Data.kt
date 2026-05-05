package com.example.pocketlibrary.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val year: Int?,
    val coverId: Long?,
    val coverUrl: String?,
    val localPhotoPath: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val pendingSync: Boolean
)

@Dao
interface BookDao {
    @Query("""
        SELECT * FROM books
        ORDER BY
            title COLLATE NOCASE ASC,
            author COLLATE NOCASE ASC,
            IFNULL(year, 0) ASC,
            id ASC
    """)
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAllOnce(): List<BookEntity>

    @Query("""
        SELECT * FROM books
        WHERE title LIKE :pattern OR author LIKE :pattern
        ORDER BY
            title COLLATE NOCASE ASC,
            author COLLATE NOCASE ASC,
            IFNULL(year, 0) ASC,
            id ASC
    """)
    fun observeSearch(pattern: String): Flow<List<BookEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Delete
    suspend fun delete(book: BookEntity)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM books WHERE pendingSync = 1")
    suspend fun getPendingSync(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BookEntity?

    @Query("""
        SELECT * FROM books
        WHERE LOWER(title) = LOWER(:title)
          AND LOWER(author) = LOWER(:author)
          AND ( (:year IS NULL AND year IS NULL) OR (year = :year) )
        LIMIT 1
    """)
    suspend fun findByNormalized(title: String, author: String, year: Int?): BookEntity?
}

@Database(entities = [BookEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
}