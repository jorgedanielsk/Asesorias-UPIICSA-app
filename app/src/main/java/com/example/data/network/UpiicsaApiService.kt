package com.example.data.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface UpiicsaApiService {

    @GET("api/health")
    suspend fun checkHealth(): Response<HealthResponse>

    @POST("api/login")
    suspend fun login(@Body request: LoginApiRequest): Response<AuthApiResponse>

    @POST("api/register")
    suspend fun register(@Body request: RegisterApiRequest): Response<AuthApiResponse>

    @PUT("api/usuarios/{idUsuario}")
    suspend fun updateUser(
        @Path("idUsuario") idUsuario: String,
        @Body request: UpdateUserApiRequest
    ): Response<AuthApiResponse>

    @GET("api/profesores")
    suspend fun getProfesores(): Response<ProfesoresApiResponse>

    @GET("api/profesores/{numEmpleado}/horarios")
    suspend fun getProfessorHorarios(
        @Path("numEmpleado") numEmpleado: String
    ): Response<HorariosApiResponse>

    @POST("api/profesores/{numEmpleado}/horarios")
    suspend fun createProfessorHorarios(
        @Path("numEmpleado") numEmpleado: String,
        @Body request: CreateHorariosApiRequest
    ): Response<HorarioMutationApiResponse>

    @PATCH("api/horarios/{idBloque}")
    suspend fun updateHorario(
        @Path("idBloque") idBloque: Int,
        @Body request: UpdateHorarioApiRequest
    ): Response<HorarioMutationApiResponse>

    @DELETE("api/horarios/{idBloque}")
    suspend fun deleteHorario(
        @Path("idBloque") idBloque: Int
    ): Response<HorarioMutationApiResponse>

    @GET("api/asesorias")
    suspend fun getAdvisories(
        @Query("boleta") boleta: String? = null,
        @Query("numEmpleado") numEmpleado: String? = null
    ): Response<AdvisoriesApiResponse>

    @POST("api/asesorias")
    suspend fun createAdvisory(
        @Body request: CreateAdvisoryApiRequest
    ): Response<CreateAdvisoryApiResponse>

    @PATCH("api/asesorias/{idAsesoria}/estado")
    suspend fun updateAdvisoryStatus(
        @Path("idAsesoria") idAsesoria: String,
        @Body request: UpdateAdvisoryStatusApiRequest
    ): Response<CreateAdvisoryApiResponse>

    @GET("api/notificaciones")
    suspend fun getNotificaciones(
        @Query("idUsuario") idUsuario: String
    ): Response<NotificacionesApiResponse>
}
