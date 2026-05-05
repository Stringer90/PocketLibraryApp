package com.example.pocketlibrary.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import kotlin.math.abs

class Repository(
    private val dao: BookDao,
    private val api: OpenLibraryApi,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun safeDocId(id: String) = id.replace("/", "_")

    // Remote search (Open Library)
    suspend fun searchRemote(query: String): List<RemoteBook> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        try {
            val titleResp = api.searchByTitleOrAuthor(title = q)
            val authorResp = api.searchByTitleOrAuthor(author = q)
            val merged = (titleResp.docs.map { it to 0 } + authorResp.docs.map { it to 1 })
                .distinctBy { it.first.key }
                .sortedWith(
                    compareBy<Pair<SearchDoc, Int>> { it.second }
                        .thenByDescending { it.first.ratingsCount ?: -1 }
                        .thenByDescending { it.first.editionCount ?: -1 }
                )
                .take(20)
                .map { it.first }
            merged.mapNotNull { it.toRemote() }
        } catch (t: Throwable) {
            Log.w("PocketRepo", "Remote search failed (likely offline)", t)
            emptyList()
        }
    }

    // Local favorites (Room)
    fun favorites(query: String?): Flow<List<BookEntity>> =
        if (query.isNullOrBlank()) dao.observeAll()
        else dao.observeSearch("%${query.trim()}%")

    suspend fun saveFavorite(entity: BookEntity) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        // Reuse existing ID (match by title/author/year) to prevent duplicates
        val existing = dao.findByNormalized(entity.title, entity.author, entity.year)
        val merged = (existing?.let { entity.copy(id = it.id) } ?: entity)
            .copy(updatedAt = now, pendingSync = true)
        dao.upsert(merged)
    }

    suspend fun deleteFavoriteById(id: String) = withContext(Dispatchers.IO) {
        // local first so UI updates immediately
        dao.deleteById(id)
        // remote
        try {
            currentUserUid()?.let { uid ->
                firestore.collection("users").document(uid)
                    .collection("favorites").document(safeDocId(id))
                    .delete()
                    .await()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("PocketRepo", "Remote delete failed for $id", e)
        }
    }

    suspend fun syncNow() = withContext(Dispatchers.IO) {
        val uid = ensureUser() ?: return@withContext
        val col = firestore.collection("users").document(uid).collection("favorites")

        // push remote
        try {
            val remoteSnapshot = col.limit(1).get().await()
            val pushAll = remoteSnapshot.isEmpty
            val toPush = if (pushAll) dao.getAllOnce() else dao.getPendingSync()
            for (b in toPush) {
                val data = mapOf(
                    "id" to b.id,
                    "title" to b.title,
                    "author" to b.author,
                    "year" to b.year,
                    "coverId" to b.coverId,
                    "coverUrl" to b.coverUrl,
                    // "localPhotoPath" to b.localPhotoPath, # device local
                    "createdAt" to b.createdAt,
                    "updatedAt" to b.updatedAt)
                val legacyId = legacyStableId(b.title, b.author, b.year)
                val targetRef =
                    if (b.id == legacyId) col.document(safeDocId(b.id))
                    else {
                        val legacyRef = col.document(safeDocId(legacyId))
                        val legacyExists = try { legacyRef.get().await().exists() } catch (_: Exception) { false }
                        if (legacyExists) legacyRef else col.document(safeDocId(b.id))
                    }
                targetRef.set(data).await()
                col.document(safeDocId(b.id)).set(data).await()
                // Mark as synced locally
                if (!b.pendingSync) {
                    dao.upsert(b.copy(pendingSync = false, updatedAt = System.currentTimeMillis()))
                } else {
                    dao.upsert(b.copy(pendingSync = false))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("PocketSync", "PUSH failed; will retry later", e)
        }

        // pull remote
        try {
            val snapshot = col.get().await()
            val remoteBooks = snapshot.documents.mapNotNull { doc ->
                val id = doc.getString("id") ?: doc.id
                val title = doc.getString("title") ?: return@mapNotNull null
                val author = doc.getString("author") ?: ""
                val year = doc.get("year").asLong()?.toInt()
                val coverId = doc.get("coverId").asLong()
                val coverUrl = doc.get("coverUrl").asString()
                val createdAt = doc.get("createdAt").asLong() ?: System.currentTimeMillis()
                val updatedAt = doc.get("updatedAt").asLong() ?: createdAt

                BookEntity(
                    id = id,
                    title = title,
                    author = author,
                    year = year,
                    coverId = coverId,
                    coverUrl = coverUrl,
                    localPhotoPath = null,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    pendingSync = false
                )
            }
            val localById = dao.getAllOnce().associateBy { it.id }
            for (remote in remoteBooks) {
                val keepLocalPhoto = localById[remote.id]?.localPhotoPath
                val merged = if (!keepLocalPhoto.isNullOrBlank()) {
                    remote.copy(localPhotoPath = keepLocalPhoto)
                } else {
                    remote
                }
                dao.upsert(merged)
            }

            // Delete locally stored books no longer present in remote datastore
            try {
                val remoteIds = remoteBooks.map { it.id }.toSet()
                val localBooks = dao.getAllOnce()
                for (local in localBooks) {
                    if (!remoteIds.contains(local.id)) {
                        dao.deleteById(local.id)
                    }
                }
            } catch (e: Exception) {
                Log.w("PocketSync", "Local prune after pull failed", e)
            }

        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("PocketSync", "PULL failed; will retry later", e)
        }
    }

    private fun currentUserUid(): String? = auth.currentUser?.uid

    private fun ensureUser(): String? {
        val user = auth.currentUser
        return user?.uid
    }

    private fun Any?.asLong(): Long? = when (this) {
        is Number -> this.toLong()
        is String -> this.toLongOrNull()
        else -> null
    }

    private fun Any?.asString(): String? = when (this) {
        is String -> this
        is Number -> this.toString()
        else -> null
    }

    private fun legacyStableId(title: String, author: String, year: Int?): String {
        val text = "${title.trim()}|${author.trim()}|${year ?: ""}"
        val md = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return md.take(8).joinToString("") { "%02x".format(abs(it.toInt())) }
    }
}
