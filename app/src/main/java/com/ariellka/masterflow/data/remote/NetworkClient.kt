package com.ariellka.masterflow.data.remote

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class SessionToken {
    @Volatile var value: String? = null
}

class AuthInterceptor(private val token: SessionToken) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder().header("Accept", "application/json")
        if (!chain.request().url.encodedPath.endsWith("/session")) {
            token.value?.let { request.header("Authorization", "Bearer $it") }
        }
        return chain.proceed(request.build())
    }
}

object NetworkClient {
    const val BASE_URL = "http://192.168.1.208:8080/api/"
    val json = Json { ignoreUnknownKeys = true }

    fun create(
        baseUrl: String = BASE_URL,
        token: SessionToken = SessionToken(),
        client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build(),
        maxGetRetries: Int = 2,
        canAccessNetwork: () -> Boolean = { true },
        serverAddress: (() -> HttpUrl)? = null,
        prepareRequest: suspend () -> Unit = {}
    ): AppointmentRemoteDataSource {
        val configuredClient = client.newBuilder()
        if (serverAddress != null) {
            val basePath = baseUrl.toHttpUrl().encodedPath
            configuredClient.addInterceptor { chain ->
                val request = chain.request()
                val server = serverAddress()
                val url = request.url.newBuilder().scheme(server.scheme).host(server.host).port(server.port)
                    .encodedPath(server.encodedPath + request.url.encodedPath.removePrefix(basePath)).build()
                chain.proceed(request.newBuilder().url(url).build())
            }
        }
        val api = Retrofit.Builder().baseUrl(baseUrl)
            .client(configuredClient.addInterceptor(AuthInterceptor(token)).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(AppointmentApi::class.java)
        return AppointmentRemoteDataSource(api, token, maxGetRetries = maxGetRetries,
            canAccessNetwork = canAccessNetwork, prepareRequest = prepareRequest)
    }
}
