package ru.kurbanov.weatherlog.data.remote

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/** baseUrl("https://hive.mrdekk.ru/todo/"), пути — без ведущего слеша. */
interface ObservationsApi {

    @GET("objects")
    suspend fun getAll(): ObjectsResponse

    @POST("objects")
    suspend fun create(
        @Header(REVISION_HEADER) revision: Long,
        @Body item: StorageObject,
    ): ObjectResponse

    @PUT("objects/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Header(REVISION_HEADER) revision: Long,
        @Body item: StorageObject,
    ): ObjectResponse

    @DELETE("objects/{id}")
    suspend fun delete(
        @Path("id") id: String,
        @Header(REVISION_HEADER) revision: Long,
    ): ObjectResponse

    /** Синхронизация: клиент присылает полный набор объектов, сервер сливает и возвращает итог. */
    @PATCH("objects")
    suspend fun patch(
        @Header(REVISION_HEADER) revision: Long,
        @Body request: PatchRequest,
    ): PatchResponse

    companion object {
        const val REVISION_HEADER = "X-Last-Known-Revision"
    }
}
