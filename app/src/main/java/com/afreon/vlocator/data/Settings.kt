package com.afreon.vlocator.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

data class Profile(val name: String, val phone: String)

class Settings(private val context: Context) {
    private object Keys {
        val onboarded = booleanPreferencesKey("onboarded")
        val name = stringPreferencesKey("own_name")
        val phone = stringPreferencesKey("own_phone")
        val sharingPaused = booleanPreferencesKey("sharing_paused")
    }

    val onboarded: Flow<Boolean> = context.dataStore.data.map { it[Keys.onboarded] ?: false }
    val profile: Flow<Profile> = context.dataStore.data.map { Profile(it[Keys.name] ?: "", it[Keys.phone] ?: "") }

    /** Master switch: when true, no paired device can locate this phone. */
    val sharingPaused: Flow<Boolean> = context.dataStore.data.map { it[Keys.sharingPaused] ?: false }

    suspend fun isSharingPaused() = sharingPaused.first()

    suspend fun saveProfile(profile: Profile) = context.dataStore.edit {
        it[Keys.name] = profile.name.trim()
        it[Keys.phone] = profile.phone.trim()
        it[Keys.onboarded] = true
    }

    suspend fun setSharingPaused(paused: Boolean) = context.dataStore.edit { it[Keys.sharingPaused] = paused }
}
