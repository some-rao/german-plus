package com.germanflow.app.data.content

import android.content.Context
import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.models.ChapterIndex
import com.germanflow.app.data.content.models.ExamPaper
import com.germanflow.app.data.content.models.Manifest
import com.germanflow.app.data.content.models.Section
import com.germanflow.app.data.content.models.VocabBank
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Reads curriculum content with the tiered-fallback policy:
 *
 *   1. OTA cache   (filesDir/curriculum/ — downloaded updates)
 *   2. Bundled APK assets (guaranteed offline out-of-the-box)
 *
 * Parsing is kotlinx-serialization: a malformed file becomes a typed
 * AppError.Parse, never a crash. The load functions dispatch to
 * Dispatchers.IO internally — call them from any coroutine safely.
 */
object ContentRepository {
    private const val TAG = "Content"
    private const val CACHE_DIR = "curriculum"
    private const val ASSET_BASE = "curriculum"

    /** Lenient: unknown keys from future schema versions are ignored. */
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = false
    }

    private fun readTiered(context: Context, relativePath: String): AppResult<String> {
        val cached = File(context.filesDir, "$CACHE_DIR/$relativePath")
        if (cached.exists()) {
            val text = runCatching { cached.readText() }.getOrNull()
            if (text != null) return AppResult.Success(text)
            Logger.w(TAG, "Cache read failed for $relativePath, falling back to asset")
        }
        return runCatching {
            context.assets.open("$ASSET_BASE/$relativePath").bufferedReader().use { it.readText() }
        }.fold(
            onSuccess = { AppResult.Success<String>(it) },
            onFailure = { AppResult.Failure(AppError.Storage("No content at $relativePath", it)) }
        )
    }

    private inline fun <reified T> parse(context: Context, relativePath: String): AppResult<T> {
        val raw = readTiered(context, relativePath).getOrNull()
            ?: return AppResult.Failure(AppError.Storage("Content missing: $relativePath"))
        return runCatching { json.decodeFromString<T>(raw) }
            .fold(
                onSuccess = { AppResult.Success(it) },
                onFailure = {
                    Logger.e(TAG, "Parse failed: $relativePath", it)
                    AppResult.Failure(AppError.Parse("Bad content file $relativePath: ${it.message}", it))
                }
            )
    }

    suspend fun loadManifest(context: Context): AppResult<Manifest> =
        withContext(Dispatchers.IO) { parse(context, "manifest.json") }

    suspend fun loadIndex(context: Context, chapterId: String): AppResult<ChapterIndex> =
        withContext(Dispatchers.IO) { parse(context, "$chapterId/index.json") }

    suspend fun loadSection(context: Context, chapterId: String, file: String): AppResult<Section> =
        withContext(Dispatchers.IO) { parse(context, "$chapterId/$file") }

    suspend fun loadVocab(context: Context, chapterId: String, file: String = "vocab.json"): AppResult<VocabBank> =
        withContext(Dispatchers.IO) { parse(context, "$chapterId/$file") }

    suspend fun loadExam(context: Context, chapterId: String, file: String = "exam.json"): AppResult<ExamPaper> =
        withContext(Dispatchers.IO) { parse(context, "$chapterId/$file") }
}
