package com.ariellka.masterflow.data.preferences

import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.data.remote.SessionToken

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.connectionStore by preferencesDataStore(name = "connection")

@Singleton
class ServerSettings @Inject constructor(@ApplicationContext context: Context,
    private val token: SessionToken, private val mutex: Mutex) {
    private val store = context.connectionStore
    private val key = stringPreferencesKey("server_url")
    val address = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { it[key] ?: NetworkClient.BASE_URL }
    @Volatile private var currentAddress = NetworkClient.BASE_URL.toHttpUrl()

    fun current(): HttpUrl = currentAddress

    suspend fun prepare() {
        currentAddress = normalize(address.first())
    }

    suspend fun update(value: String) {
        val url = normalize(value)
        mutex.withLock {
            store.edit { it[key] = url.toString() }
            currentAddress = url
            token.value = null
        }
    }

    private fun normalize(value: String): HttpUrl {
        val text = value.trim().let { if ("://" in it) it else "http://$it" }
        val url = requireNotNull(text.toHttpUrlOrNull())
        require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null)
        val path = if (url.encodedPath == "/") "/api/" else url.encodedPath.trimEnd('/') + "/"
        return url.newBuilder().encodedPath(path).build()
    }
}
