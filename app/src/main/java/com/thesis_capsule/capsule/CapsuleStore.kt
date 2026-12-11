package com.thesis_capsule.capsule

import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Capsules live only on this phone: one folder each, holding capsule.json and the voice recording. */
class CapsuleStore(private val root: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val _capsules = MutableStateFlow<List<Capsule>?>(null)

    /** All capsules, the next to open first. Null until [load] has run. */
    val capsules = _capsules.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (_capsules.value != null) return@withLock
            publish(
                root.listFiles().orEmpty().mapNotNull { folder ->
                    runCatching { json.decodeFromString<Capsule>(file(folder.name).openRead().use { it.readBytes().decodeToString() }) }
                        .onFailure { Log.e("ThesisCapsule", "could not read capsule ${folder.name}", it) }
                        .getOrNull()
                },
            )
        }
    }

    fun audio(id: String) = root.resolve(id).resolve("note.m4a")

    suspend fun add(capsule: Capsule, recording: File?) = withContext(Dispatchers.IO) {
        lock.withLock {
            root.resolve(capsule.id).mkdirs()
            recording?.copyTo(audio(capsule.id), overwrite = true)
            write(capsule)
        }
    }

    suspend fun update(id: String, change: (Capsule) -> Capsule) = withContext(Dispatchers.IO) {
        lock.withLock { _capsules.value.orEmpty().find { it.id == id }?.let { write(change(it)) } }
    }

    private fun write(capsule: Capsule) {
        val file = file(capsule.id)
        val stream = file.startWrite()
        try {
            stream.write(json.encodeToString(capsule).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        publish(_capsules.value.orEmpty().filter { it.id != capsule.id } + capsule)
    }

    private fun publish(all: List<Capsule>) {
        _capsules.value = all.sortedWith(compareBy({ it.isOpen }, { if (it.isOpen) -it.openedAt!! else it.content.opensAt }))
    }

    private fun file(id: String) = AtomicFile(root.resolve(id).resolve("capsule.json"))
}
