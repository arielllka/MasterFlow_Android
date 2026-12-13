package com.ariellka.masterflow.data

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface AppointmentApi {
    @POST("session")
    suspend fun authorize(): Response<SessionDto>

    @GET("appointments")
    suspend fun appointments(
        @Query("q") query: String,
        @Query("serviceId") serviceId: Int?,
        @Query("cursor") cursor: String?,
        @Query("limit") limit: Int
    ): Response<AppointmentPageDto>

    @GET("services")
    suspend fun services(): Response<List<ServiceDto>>

    @GET("clients")
    suspend fun clients(): Response<List<ClientDto>>

    @GET("appointments/{id}")
    suspend fun appointment(@Path("id") id: Int): Response<AppointmentDto>
}
