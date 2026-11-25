package com.eli.revenge.data.remote

import com.eli.revenge.data.*
import retrofit2.Response
import retrofit2.http.*

interface RevengeApi {
    @GET("revenge/ping")
    suspend fun ping(): Response<GenericResponse>

    @POST("revenge/auth/register")
    suspend fun register(@Body req: AuthRequest): Response<AuthResponse>

    @POST("revenge/auth/login")
    suspend fun login(@Body req: AuthRequest): Response<AuthResponse>

    @POST("revenge/auth/logout")
    suspend fun logout(@Header("Authorization") auth: String): Response<GenericResponse>

    @GET("revenge/state")
    suspend fun getState(@Header("Authorization") auth: String): Response<StateResponse>

    @POST("revenge/heartbeat")
    suspend fun heartbeat(
        @Header("Authorization") auth: String,
        @Body req: HeartbeatRequest
    ): Response<HeartbeatResponse>

    @POST("revenge/command")
    suspend fun updateCommand(
        @Header("Authorization") auth: String,
        @Body req: CommandRequest
    ): Response<CommandResponse>

    @POST("revenge/device/remove")
    suspend fun removeDevice(
        @Header("Authorization") auth: String,
        @Body req: Map<String, String>
    ): Response<GenericResponse>
}
