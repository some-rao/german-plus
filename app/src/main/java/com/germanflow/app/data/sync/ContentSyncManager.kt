package com.germanflow.app.data.sync

import android.content.Context
import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.content.models.SUPPORTED_SCHEMA_VERSION
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * OTA content sync, v2 — changed-files-only with offline-safe tiers.
 *
 * Flow: fetch manifest (2KB) → skip files whose version matches the
 * local bookkeeping → download only changed chapter indexes → inside
 * each changed index, download only changed sections/vocab/exam →
 * prune cache files no longer referenced (delete flow).
 *
 * Guards: schemaVersion mismatch = skip whole sync (a future-format
 * manifest must never corrupt a working install); every network or
 * parse failure degrades to AppResult.Failure — app keeps using cache.
 */

@Serializable
data class SyncBookkeeping(
    val manifestVersion: Int = 0,
    val files: Map<String, Int> = emptyMap()  // "chapter_01/index.json" → version
)

sealed class SyncOutcome {
    data class Updated(val version: Int, val downloaded: Int) : SyncOutcome()
    object UpToDate : SyncOutcome()
}

object ContentSyncManager {
    private const val TAG = "Sync"
    private const val BOOKKEEPING_FILE = "curriculum_sync.json"
    private const val CONNECT_TIMEOUT_MS = 4000
    private const val READ_TIMEOUT_MS = 5000
    const val DEFAULT_REMOTE_MANIFEST =
        "https://raw.githubusercontent.com/some-rao/curriculum-data/main/manifest.json"

    private fun curriculumDir(context: Context) =
        File(context.filesDir, "curriculum").apply { mkdirs() }

    private fun bookkeepingFile(context: Context) =
        File(context.filesDir, BOOKKEEPING_FILE)

    fun readBookkeeping(context: Context): SyncBookkeeping = runCatching {
        val raw = bookkeepingFile(context).takeIf { it.exists() }?.readText()
        if (raw == null) SyncBookkeeping()
        else ContentRepository.json.decodeFromString<SyncBookkeeping>(raw)
    }.getOrElse {
        Logger.w(TAG, "Bookkeeping unreadable, starting fresh", it)
        SyncBookkeeping()
    }

    private fun writeBookkeeping(context: Context, state: SyncBookkeeping) {
        runCatching {
            bookkeepingFile(context).writeText(ContentRepository.json.encodeToString(state))
        }.onFailure { Logger.w(TAG, "Bookkeeping write failed", it) }
    }

    private fun fetch(url: String): AppResult<String> = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "GET"
        }
        val code = connection.responseCode
        if (code != 200) return AppResult.Failure(AppError.Network("HTTP $code for $url"))
        connection.inputStream.bufferedReader().use { it.readText() }
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Network("Fetch failed: $url — ${it.message}", it)) }
    )

    /**
     * Check remote and download only what changed. Safe to call on every
     * app foreground: the manifest fetch is the only constant cost.
     */
    suspend fun sync(
        context: Context,
        remoteManifestUrl: String = DEFAULT_REMOTE_MANIFEST
    ): AppResult<SyncOutcome> = withContext(Dispatchers.IO) {
        val bookkeeping = readBookkeeping(context)

        val manifestRaw = when (val r = fetch(remoteManifestUrl)) {
            is AppResult.Success -> r.data
            is AppResult.Failure -> return@withContext r
        }

        val manifest = try {
            ContentRepository.json.decodeFromString<com.germanflow.app.data.content.models.Manifest>(manifestRaw)
        } catch (e: Exception) {
            return@withContext AppResult.Failure(AppError.Parse("Remote manifest unparseable", e))
        }

        // Schema guard: a manifest from a future app version is skipped whole —
        // the current install keeps working on its cache/assets.
        if (manifest.schemaVersion > SUPPORTED_SCHEMA_VERSION) {
            Logger.i(TAG, "Remote schema ${manifest.schemaVersion} > supported $SUPPORTED_SCHEMA_VERSION — skipping")
            return@withContext AppResult.Success(SyncOutcome.UpToDate)
        }

        var downloaded = 0
        val newFiles = bookkeeping.files.toMutableMap()
        val dir = curriculumDir(context)

        // Every file the REMOTE says we need — tracked independently of
        // newFiles, because newFiles is seeded from the previous bookkeeping
        // and therefore already contains everything we are trying to prune.
        // Deriving `referenced` from it made the stale set empty by
        // construction, so a restructured chapter never lost its old files.
        val referenced = mutableSetOf<String>()

        fun download(key: String, url: String): Boolean {
            return when (val r = fetch(url)) {
                is AppResult.Success -> {
                    // Write is fallible too: keys are nested ("chapter_01/index.json")
                    // and the per-chapter dir may not exist yet. A failed write must
                    // degrade to "skip this file", never crash the sync coroutine.
                    val written = runCatching {
                        File(dir, key).apply { parentFile?.mkdirs() }.writeText(r.data)
                    }.onFailure {
                        Logger.w(TAG, "Write failed for $key (${it.message})")
                    }.isSuccess
                    if (written) {
                        downloaded++
                        Logger.i(TAG, "Downloaded $key")
                    }
                    written
                }
                is AppResult.Failure -> {
                    Logger.w(TAG, "Skipped $key (${r.error.message})")
                    false
                }
            }
        }

        val baseUrl = manifest.remoteBaseUrl

        for (chapter in manifest.chapters) {
            val indexKey = "${chapter.id}/index.json"
            val indexChanged = (bookkeeping.files[indexKey] ?: 0) < chapter.version

            if (indexChanged || !File(dir, indexKey).exists()) {
                if (download(indexKey, "$baseUrl${chapter.indexFile}")) {
                    newFiles[indexKey] = chapter.version
                } else {
                    // No index: we cannot know what this chapter now
                    // references, so nothing under it may be pruned.
                    bookkeeping.files.keys
                        .filter { it.startsWith("${chapter.id}/") }
                        .forEach { referenced += it }
                    continue
                }
            }

            referenced += indexKey

            // Parse the LOCAL index (cache or asset) to learn section versions.
            val index = ContentRepository.loadIndex(context, chapter.id).getOrNull() ?: continue

            fun syncFile(key: String, version: Int, remoteRelPath: String) {
                referenced += key
                val local = File(dir, key)
                val changed = (bookkeeping.files[key] ?: 0) < version || !local.exists()
                if (changed && download(key, "$baseUrl$remoteRelPath")) {
                    newFiles[key] = version
                }
            }

            for (section in index.sections) {
                syncFile("${chapter.id}/${section.file}", section.version, "${chapter.id}/${section.file}")
            }
            syncFile("${chapter.id}/${index.vocabFile}", chapter.version, "${chapter.id}/${index.vocabFile}")
            syncFile("${chapter.id}/${index.examFile}", chapter.version, "${chapter.id}/${index.examFile}")
        }

        // Prune: cached files no longer referenced by the remote manifest/indexes
        // get deleted from bookkeeping (files stay but are ignored; a full prune
        // only drops files older versions referenced).
        val stale = bookkeeping.files.keys - referenced
        if (stale.isNotEmpty()) {
            Logger.i(TAG, "Pruning stale entries: $stale")
            stale.forEach { key ->
                newFiles.remove(key)
                File(dir, key).delete()
            }
        }

        // Persist the manifest itself. It's the only thing that tells the app
        // which chapters exist — without this, chapters added OTA are
        // downloaded but never shown, because loadManifest() always falls
        // back to the bundled asset manifest. Written last, after every
        // chapter file has landed, so a partial sync can't advertise a
        // chapter whose files are still missing.
        runCatching {
            File(dir, "manifest.json").writeText(manifestRaw)
        }.onFailure { Logger.w(TAG, "Manifest cache write failed (${it.message})") }

        writeBookkeeping(context, SyncBookkeeping(manifest.contentVersion, newFiles))

        if (downloaded > 0) AppResult.Success(SyncOutcome.Updated(manifest.contentVersion, downloaded))
        else AppResult.Success(SyncOutcome.UpToDate)
    }
}
