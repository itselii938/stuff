package com.eli.revenge.data.remote

import com.eli.revenge.data.OtaCheckResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface OtaApi {
    @GET("api/check/{appId}")
    suspend fun checkUpdate(
        @Path("appId") appId: String = "com.yilai.revenge",
        @Query("versionCode") currentVersion: Int
    ): Response<OtaCheckResponse>
}
