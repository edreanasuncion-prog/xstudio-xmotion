package com.xstudio.app.xmotion.data

import android.content.Context
import com.xstudio.app.data.local.MotionProjectEntity
import com.xstudio.app.data.local.XStudioDatabase
import com.xstudio.app.xmotion.model.XMotionComposition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Persistent Room + backup-file repository for X Motion compositions.
 * Media assets are referenced by URI (never needlessly duplicated) while project JSON
 * is persisted in SQLite and mirrored to app-private backup storage for crash recovery.
 */
class MotionProjectRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = XStudioDatabase.getInstance(appContext).motionProjectDao()
    private val backupDir: File by lazy {
        File(appContext.filesDir, "xmotion_backups").apply { mkdirs() }
    }
    private val thumbDir: File by lazy {
        File(appContext.filesDir, "xmotion_thumbs").apply { mkdirs() }
    }

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        prettyPrint = false
    }

    fun observeProjects(): Flow<List<MotionProjectEntity>> = dao.observeProjects()

    fun observeTemplates(): Flow<List<MotionProjectEntity>> = dao.observeTemplates()

    fun observeRecentProjects(limit: Int = 8): Flow<List<MotionProjectEntity>> =
        dao.observeRecentProjects(limit)

    fun observeCompositions(): Flow<List<XMotionComposition>> =
        dao.observeProjects().map { list -> list.mapNotNull { decodeEntity(it) } }

    fun decodeEntity(entity: MotionProjectEntity): XMotionComposition? = runCatching {
        json.decodeFromString<XMotionComposition>(entity.compositionJson)
            .copy(thumbnailPath = entity.thumbnailPath)
    }.getOrNull()

    suspend fun loadById(id: String): XMotionComposition? = withContext(Dispatchers.IO) {
        dao.getById(id)?.let { decodeEntity(it) } ?: restoreFromBackup(id)
    }

    suspend fun save(composition: XMotionComposition): XMotionComposition = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val stamped = composition.copy(updatedAtMs = now)
        val encoded = json.encodeToString(stamped)
        val entity = MotionProjectEntity(
            id = stamped.id,
            name = stamped.name,
            projectType = stamped.projectType.name,
            width = stamped.width,
            height = stamped.height,
            fps = stamped.fps,
            durationMs = stamped.durationMs,
            layerCount = stamped.layers.size,
            thumbnailPath = stamped.thumbnailPath,
            compositionJson = encoded,
            isTemplate = stamped.isTemplate,
            createdAtEpochMs = stamped.createdAtMs,
            updatedAtEpochMs = now
        )
        dao.upsert(entity)
        writeBackup(stamped.id, encoded)
        stamped
    }

    suspend fun rename(id: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().ifBlank { return@withContext }
        val existing = loadById(id) ?: return@withContext
        save(existing.copy(name = clean))
    }

    suspend fun duplicate(id: String, asTemplate: Boolean = false): XMotionComposition? = withContext(Dispatchers.IO) {
        val existing = loadById(id) ?: return@withContext null
        val now = System.currentTimeMillis()
        val copy = existing.copy(
            id = UUID.randomUUID().toString(),
            name = if (asTemplate) "${existing.name} Template" else "${existing.name} Copy",
            isTemplate = asTemplate,
            createdAtMs = now,
            updatedAtMs = now,
            thumbnailPath = null
        )
        save(copy)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val existing = dao.getById(id)
        dao.deleteById(id)
        runCatching { File(backupDir, "$id.xmotion.json").delete() }
        existing?.thumbnailPath?.let { path ->
            val f = File(path)
            if (f.parentFile?.canonicalPath == thumbDir.canonicalPath) {
                runCatching { f.delete() }
            }
        }
    }

    fun thumbnailFileFor(projectId: String): File = File(thumbDir, "$projectId.jpg")

    fun exportProjectJson(composition: XMotionComposition): String = json.encodeToString(composition)

    fun importProjectJson(rawJson: String): XMotionComposition {
        val parsed = json.decodeFromString<XMotionComposition>(rawJson)
        val now = System.currentTimeMillis()
        return parsed.copy(
            id = UUID.randomUUID().toString(),
            createdAtMs = now,
            updatedAtMs = now,
            thumbnailPath = null
        )
    }

    private fun writeBackup(id: String, encodedJson: String) {
        runCatching {
            val tmp = File(backupDir, "$id.tmp")
            val target = File(backupDir, "$id.xmotion.json")
            tmp.writeText(encodedJson)
            if (!tmp.renameTo(target)) {
                target.writeText(encodedJson)
                tmp.delete()
            }
        }
    }

    private fun restoreFromBackup(id: String): XMotionComposition? {
        val f = File(backupDir, "$id.xmotion.json")
        if (!f.isFile) return null
        return runCatching { json.decodeFromString<XMotionComposition>(f.readText()) }.getOrNull()
    }
}
