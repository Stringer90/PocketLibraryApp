package com.example.pocketlibrary

import android.content.Context
import androidx.room.Room
import com.example.pocketlibrary.data.AppDatabase
import com.example.pocketlibrary.data.BookDao
import com.example.pocketlibrary.data.OpenLibraryApi
import com.example.pocketlibrary.data.Repository
import com.example.pocketlibrary.data.UiStateStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.coroutines.launch
import android.util.Log
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.atomic.AtomicBoolean

object Services {
    private lateinit var appContext: Context
    private val appScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val Context.UiStateStore by preferencesDataStore(name = "uiState")

    val db by lazy {
        Room.databaseBuilder(appContext, AppDatabase::class.java, "pocket.db")
            .fallbackToDestructiveMigration()
            .build()
    }
    val dao: BookDao by lazy { db.bookDao() }

    private val json by lazy {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
    private val http by lazy {
        val logger = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder().addInterceptor(logger).build()
    }
    val openLibrary: OpenLibraryApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://openlibrary.org/")
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OpenLibraryApi::class.java)
    }

    val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val firestore: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    val uiState: UiStateStore by lazy {
        UiStateStore(appContext.UiStateStore)
    }

    val repository: Repository by lazy {
        Repository(dao, openLibrary, firestore, firebaseAuth)
    }

    private var authListener: FirebaseAuth.AuthStateListener? = null
    private val didInitialSync = AtomicBoolean(false)

    fun init(app: Context) {
        appContext = app.applicationContext
        ensureDemoSignIn()
        ensureAuthListener()
    }

    private fun ensureDemoSignIn() {
        val demoEmail = "demo@pocketlibrary.test"
        val demoPassword = "pocket-demo-123"

        val current = firebaseAuth.currentUser
        if (current?.email == demoEmail) return

        if (current != null && current.email != demoEmail) {
            firebaseAuth.signOut()
        }

        firebaseAuth.signInWithEmailAndPassword(demoEmail, demoPassword)
            .addOnFailureListener { _ ->
                firebaseAuth.createUserWithEmailAndPassword(demoEmail, demoPassword)
                    .addOnFailureListener { t ->
                        Log.e("PocketAuth", "Demo account creation failed", t)
                    }
            }
    }

    private fun ensureAuthListener() {
        if (authListener != null) return
        authListener = FirebaseAuth.AuthStateListener { fa ->
            if (fa.currentUser != null && didInitialSync.compareAndSet(false, true)) {
                appScope.launch {
                    try {
                        repository.syncNow()
                    } catch (t: Throwable) {
                        Log.e("PocketSync", "Initial sync failed", t)
                    }
                }
            }
        }
        firebaseAuth.addAuthStateListener(authListener!!)
    }
}
