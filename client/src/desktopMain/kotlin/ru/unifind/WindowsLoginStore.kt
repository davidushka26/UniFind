package ru.unifind

import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

class WindowsLoginStore(
    private val file: Path,
) : LoginStore {
    companion object {
        fun forCurrentUser(): WindowsLoginStore? {
            if (!System.getProperty("os.name").startsWith("Windows")) return null
            val base = System.getenv("LOCALAPPDATA") ?: return null
            return WindowsLoginStore(Path.of(base, "UniFind", "login.dat"))
        }
    }

    override suspend fun load(): SavedLogin? =
        withContext(Dispatchers.IO) {
            if (Files.notExists(file)) return@withContext null
            val bytes = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file))
            try {
                Json.decodeFromString<SavedLogin>(bytes.decodeToString())
            } finally {
                bytes.fill(0)
            }
        }

    override suspend fun save(login: SavedLogin) {
        withContext(Dispatchers.IO) {
            val bytes = Json.encodeToString(login).encodeToByteArray()
            val protected =
                try {
                    Crypt32Util.cryptProtectData(bytes)
                } finally {
                    bytes.fill(0)
                }
            Files.createDirectories(file.parent)
            val temp = Files.createTempFile(file.parent, "login", ".tmp")
            try {
                Files.write(temp, protected)
                Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { Files.deleteIfExists(file) }
    }
}
