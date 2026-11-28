package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.UserProfile
import com.example.data.network.ApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "upiicsa_auth_session")

data class AuthSession(
    val token: String,
    val profile: UserProfile
)

class SessionPreferences(private val context: Context) {

    private val moshi = ApiClient.moshi
    private val sessionAdapter = moshi.adapter(AuthSession::class.java)

    val sessionFlow: Flow<AuthSession?> = context.sessionDataStore.data.map { prefs ->
        val raw = prefs[KEY_SESSION_JSON] ?: return@map null
        try {
            sessionAdapter.fromJson(raw)?.takeIf {
                it.token.isNotBlank() && it.profile.userId.isNotBlank()
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getCurrentSession(): AuthSession? = sessionFlow.firstOrNull()

    suspend fun saveSession(token: String, profile: UserProfile) {
        val normalizedProfile = if (profile.userId.isBlank() && profile.id.isNotBlank()) {
            profile.copy(userId = profile.id)
        } else if (profile.id.isBlank() && profile.userId.isNotBlank()) {
            profile.copy(id = profile.userId)
        } else {
            profile
        }
        val session = AuthSession(token = token, profile = normalizedProfile)
        context.sessionDataStore.edit { prefs ->
            prefs[KEY_SESSION_JSON] = sessionAdapter.toJson(session)
        }
    }

    suspend fun updateProfile(profile: UserProfile) {
        val current = getCurrentSession() ?: return
        saveSession(current.token, profile)
    }

    suspend fun clearSession() {
        context.sessionDataStore.edit { prefs ->
            prefs.remove(KEY_SESSION_JSON)
        }
    }

    private companion object {
        val KEY_SESSION_JSON = stringPreferencesKey("auth_session_json")
    }
}
