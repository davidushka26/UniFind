package ru.unifind

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout

actual fun networkClient() =
    HttpClient(OkHttp) {
        install(HttpTimeout) { socketTimeoutMillis = 42000 }
        followRedirects = false
        engine { config { retryOnConnectionFailure(false) } }
    }
