package ru.unifind

import kotlinx.serialization.Serializable

@Serializable
class SavedLogin(
    val email: String,
    val password: String,
    val token: String? = null,
)

interface LoginStore {
    suspend fun load(): SavedLogin?

    suspend fun save(login: SavedLogin)

    suspend fun clear()
}
