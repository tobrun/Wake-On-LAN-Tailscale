package com.tobrun.machinemanager.data

import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface AgentApi {
    @GET("healthz")
    suspend fun health(): Map<String, String>

    @GET("api/machines")
    suspend fun machines(): List<Machine>

    @POST("api/machines/{id}/wake")
    suspend fun wake(@Path("id") id: String): Machine

    @POST("api/machines/{id}/shutdown")
    suspend fun shutdown(@Path("id") id: String): Machine
}
