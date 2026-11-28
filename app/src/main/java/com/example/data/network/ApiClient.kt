package com.example.data.network

import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    const val API_BASE_URL: String = BuildConfig.API_BASE_URL

    val moshi: Moshi = Moshi.Builder()
        .add(MateriaItemDtoAdapter())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val errorAdapter = moshi.adapter(ApiErrorResponse::class.java)

    fun create(
        tokenProvider: () -> String?,
        baseUrl: String = API_BASE_URL,
        extraInterceptors: List<Interceptor> = emptyList()
    ): UpiicsaApiService {
        val normalizedBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val token = tokenProvider()?.trim().orEmpty()
            val builder = original.newBuilder()
                .header("Accept", "application/json")
            if (token.isNotEmpty() && !token.startsWith("pg-session-")) {
                builder.header("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }

        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)

        extraInterceptors.forEach { clientBuilder.addInterceptor(it) }

        return Retrofit.Builder()
            .baseUrl(normalizedBaseUrl)
            .client(clientBuilder.build())
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(UpiicsaApiService::class.java)
    }

    fun extractErrorMessage(response: Response<*>, fallback: String): String {
        val raw = try {
            response.errorBody()?.string().orEmpty().trim()
        } catch (_: Exception) {
            ""
        }
        if (raw.isNotEmpty()) {
            val parsed = try {
                errorAdapter.fromJson(raw)
            } catch (_: Exception) {
                null
            }
            val msg = parsed?.message?.takeIf { it.isNotBlank() }
                ?: parsed?.error?.takeIf { it.isNotBlank() }
            if (msg != null) return msg
        }
        return when (val code = response.code()) {
            400 -> "Solicitud inválida (HTTP 400). Revisa los datos enviados."
            401 -> "Credenciales incorrectas o sesión no autorizada (HTTP 401)."
            403 -> "Acceso denegado para este recurso (HTTP 403)."
            404 -> "Recurso no encontrado en el servidor (HTTP 404)."
            409 -> "Conflicto: el bloque ya fue reservado o el registro ya existe (HTTP 409)."
            in 500..599 -> "Error interno del servidor Railway/PostgreSQL (HTTP $code). Intenta nuevamente."
            else -> "$fallback (HTTP $code)"
        }
    }
}
