package com.example.pocketlibrary.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

interface OpenLibraryApi {
    @GET("search.json")
    suspend fun searchByTitleOrAuthor(
        @Query("title") title: String? = null,
        @Query("author") author: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("fields") fields: String =
            "key,title,author_name,first_publish_year,cover_i,ratings_count,edition_count"
    ): SearchResponse
}

@Serializable
data class SearchResponse(
    @SerialName("docs") val docs: List<SearchDoc> = emptyList()
)

@Serializable
data class SearchDoc(
    @SerialName("key") val key: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("author_name") val authorNames: List<String>? = null,
    @SerialName("first_publish_year") val firstPublishYear: Int? = null,
    @SerialName("cover_i") val coverId: Long? = null,
    @SerialName("ratings_count") val ratingsCount: Int? = null,
    @SerialName("edition_count") val editionCount: Int? = null
)

data class RemoteBook(
    val id: String,
    val title: String,
    val author: String,
    val year: Int?,
    val coverId: Long?,
    val coverUrl: String?
)

fun SearchDoc.toRemote(): RemoteBook? {
    val t = title?.trim().orEmpty()
    if (t.isEmpty()) return null
    val author = authorNames?.firstOrNull()?.trim().orEmpty()
    val id = key?.takeIf { it.isNotBlank() } ?: stableIdFrom("$t|$author|$firstPublishYear")
    return RemoteBook(
        id = id,
        title = t,
        author = author,
        year = firstPublishYear,
        coverId = coverId,
        coverUrl = coverUrl(coverId)
    )
}

fun coverUrl(coverId: Long?): String? =
    coverId?.let { "https://covers.openlibrary.org/b/id/${it}-L.jpg" }

private fun stableIdFrom(text: String): String {
    return text.trim().lowercase().hashCode().toUInt().toString()
}

fun RemoteBook.toEntity(now: Long = System.currentTimeMillis()): BookEntity =
    BookEntity(
        id = id,
        title = title,
        author = author,
        year = year,
        coverId = coverId,
        coverUrl = coverUrl,
        localPhotoPath = null,
        createdAt = now,
        updatedAt = now,
        pendingSync = true
    )