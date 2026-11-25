package com.eli.revenge.data.remote

import android.util.Log
import com.eli.revenge.data.*
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class RevengeRepository(
    baseUrl: String = "https://wogongzuo.cloud.run/"
) {
    private val tag = "RevengeRepo"
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    val api: RevengeApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(RevengeApi::class.java)

    suspend fun register(req: AuthRequest): Result<AuthResponse> = runCatching {
        val resp = api.register(req)
        if (resp.isSuccessful && resp.body()?.ok == true) {
            resp.body()!!
        } else {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Registration failed (${resp.code()})"
            throw Exception(err)
        }
    }

    suspend fun login(req: AuthRequest): Result<AuthResponse> = runCatching {
        val resp = api.login(req)
        if (resp.isSuccessful && resp.body()?.ok == true) {
            resp.body()!!
        } else {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Login failed (${resp.code()})"
            throw Exception(err)
        }
    }

    suspend fun logout(token: String): Result<Unit> = runCatching {
        val resp = api.logout("Bearer $token")
        if (!resp.isSuccessful) {
            Log.w(tag, "Logout call returned ${resp.code()}")
        }
    }

    suspend fun getState(token: String): Result<StateResponse> = runCatching {
        val resp = api.getState("Bearer $token")
        if (resp.isSuccessful && resp.body()?.ok == true) {
            resp.body()!!
        } else {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Failed to fetch state (${resp.code()})"
            throw Exception(err)
        }
    }

    suspend fun heartbeat(token: String, req: HeartbeatRequest): Result<HeartbeatResponse> = runCatching {
        val resp = api.heartbeat("Bearer $token", req)
        if (resp.isSuccessful && resp.body()?.ok == true) {
            resp.body()!!
        } else {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Heartbeat failed (${resp.code()})"
            throw Exception(err)
        }
    }

    suspend fun updateCommand(token: String, req: CommandRequest): Result<CommandResponse> = runCatching {
        val resp = api.updateCommand("Bearer $token", req)
        if (resp.isSuccessful && resp.body()?.ok == true) {
            resp.body()!!
        } else {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Command update failed (${resp.code()})"
            throw Exception(err)
        }
    }

    suspend fun removeDevice(token: String, deviceId: String): Result<Unit> = runCatching {
        val resp = api.removeDevice("Bearer $token", mapOf("deviceId" to deviceId))
        if (!resp.isSuccessful || resp.body()?.ok != true) {
            val err = resp.body()?.error ?: resp.errorBody()?.string() ?: "Failed to remove device (${resp.code()})"
            throw Exception(err)
        }
    }
}
