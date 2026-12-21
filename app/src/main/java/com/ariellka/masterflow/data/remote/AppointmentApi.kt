package com.ariellka.masterflow.data.remote

import okhttp3.ResponseBody
import retrofit2.http.Streaming
import retrofit2.http.Headers
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Body
import retrofit2.http.Header

interface AppointmentApi {
    @Streaming
    @Headers("Cache-Control: no-cache")
    @GET("appointments/export")
    suspend fun scheduleReport(): Response<ResponseBody>
    @POST("clients")
    suspend fun createClient(@Body client: CreateClientDto,
        @Header("Idempotency-Key") requestId: String): Response<ClientDto>

    @POST("appointments")
    suspend fun createAppointment(@Body appointment: CreateAppointmentDto,
        @Header("Idempotency-Key") requestId: String): Response<AppointmentDto>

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
