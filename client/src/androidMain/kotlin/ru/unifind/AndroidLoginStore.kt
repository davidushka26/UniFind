package ru.unifind

import android.app.Application
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AndroidLoginStore(
    private val application: Application,
) : LoginStore {
    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "ru.unifind.login.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val lock = Mutex()
    }

    private val file by lazy { AtomicFile(File(application.noBackupFilesDir, "login.dat")) }

    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun newKey(): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        return KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }

    private suspend fun <T> access(block: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    override suspend fun load(): SavedLogin? =
        access {
            val data =
                try {
                    file.readFully()
                } catch (_: FileNotFoundException) {
                    return@access null
                }
            require(data.size >= IV_BYTES + TAG_BITS / 8)
            val key = checkNotNull(keyStore().getKey(ALIAS, null) as? SecretKey)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
            val bytes = cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
            try {
                Json.decodeFromString<SavedLogin>(bytes.decodeToString())
            } finally {
                bytes.fill(0)
            }
        }

    override suspend fun save(login: SavedLogin) =
        access {
            val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: newKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            check(iv.size == IV_BYTES)
            val bytes = Json.encodeToString(login).encodeToByteArray()
            val encrypted =
                try {
                    cipher.doFinal(bytes)
                } finally {
                    bytes.fill(0)
                }
            val stream = file.startWrite()
            try {
                stream.write(iv)
                stream.write(encrypted)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }

    override suspend fun clear() =
        access {
            file.delete()
            keyStore().deleteEntry(ALIAS)
        }
}
