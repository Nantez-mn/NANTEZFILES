package com.example.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.example.data.local.AudioPlaylistEntity
import com.example.data.local.AudioPlaylistTrackEntity
import com.example.data.local.CachedFileDao
import com.example.data.local.CachedFileEntity
import com.example.data.local.ConversionHistoryDao
import com.example.data.local.ConversionRecordEntity
import com.example.data.local.PlaylistDao
import com.example.data.local.TrashDao
import com.example.data.local.TrashItemEntity
import com.example.data.local.UserPreferencesRepository
import com.example.model.AudioPlaylist
import com.example.model.FileCategory
import com.example.model.FileOrigin
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.model.StorageStats
import com.example.util.FileUtils
import com.example.util.StoragePermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.InputStream
import java.util.UUID

class FileRepository(
    private val context: Context,
    private val cachedFileDao: CachedFileDao,
    private val conversionHistoryDao: ConversionHistoryDao,
    private val trashDao: TrashDao,
    private val playlistDao: PlaylistDao,
    private val prefsRepository: UserPreferencesRepository
) {

    private val _scanProgressFlow = MutableStateFlow(0f)
    val scanProgressFlow: StateFlow<Float> = _scanProgressFlow.asStateFlow()

    private val _scanStatusFlow = MutableStateFlow("Preparing storage…")
    val scanStatusFlow: StateFlow<String> = _scanStatusFlow.asStateFlow()

    // Tracks recently deleted or moved IDs/paths to prevent FileObserver/MediaStore races from resurrecting rows while scrolling.
    private val recentlySuppressedKeys = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val inFlightFileIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun markSuppressed(vararg keys: String?) {
        val now = android.os.SystemClock.elapsedRealtime()
        for (key in keys) {
            if (!key.isNullOrBlank()) {
                recentlySuppressedKeys[key] = now
            }
        }
        if (recentlySuppressedKeys.size > 512) {
            val cutoff = now - SUPPRESSION_TTL_MS
            recentlySuppressedKeys.entries.removeIf { it.value < cutoff }
        }
    }

    private fun isSuppressed(vararg keys: String?): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        for (key in keys) {
            if (key.isNullOrBlank()) continue
            val ts = recentlySuppressedKeys[key] ?: continue
            if (now - ts < SUPPRESSION_TTL_MS) return true
            recentlySuppressedKeys.remove(key, ts)
        }
        return false
    }

    private suspend fun deleteCachedByIdsChunked(ids: List<String>) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(SQL_BATCH_SIZE)) {
            runCatching { cachedFileDao.deleteByIds(chunk) }
        }
    }

    private suspend fun deleteTrashByIdsChunked(ids: List<String>) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(SQL_BATCH_SIZE)) {
            runCatching { trashDao.deleteByIds(chunk) }
        }
    }

    private suspend fun removePlaylistTracksChunked(ids: List<String>) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(SQL_BATCH_SIZE)) {
            runCatching { playlistDao.removeTracksForDeletedFiles(chunk) }
        }
    }

    val vaultRoot: File by lazy {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        File(base, "VioletVault").apply {
            if (!exists()) mkdirs()
            listOf("Downloads", "Documents", "Converted", "Images", "Audio", "Videos", "Archives").forEach { sub ->
                File(this, sub).apply { if (!exists()) mkdirs() }
            }
        }
    }

    val safeVaultDir: File by lazy {
        File(context.filesDir, "safe_vault").apply { if (!exists()) mkdirs() }
    }

    val trashDir: File by lazy {
        File(context.filesDir, "nantez_trash").apply { if (!exists()) mkdirs() }
    }

    fun getPrimaryStorageRoot(): File {
        return if (StoragePermissions.hasAllFilesAccess(context)) {
            Environment.getExternalStorageDirectory()
        } else {
            vaultRoot
        }
    }

    val convertedDir: File
        get() {
            return if (StoragePermissions.hasAllFilesAccess(context)) {
                File(Environment.getExternalStorageDirectory(), "NANTEZFILES/Converted").apply {
                    if (!exists()) mkdirs()
                }
            } else {
                File(vaultRoot, "Converted").apply { if (!exists()) mkdirs() }
            }
        }

    val allFilesFlow: Flow<List<ManagedFile>> = cachedFileDao.observeAllFiles().map { list ->
        list.map { it.toDomain() }
    }

    val recentConversionsFlow: Flow<List<ConversionRecordEntity>> = conversionHistoryDao.observeRecentConversions()

    val trashItemsFlow: Flow<List<TrashItemEntity>> = trashDao.observeTrashItems()

    val playlistsFlow: Flow<List<AudioPlaylist>> = combine(
        playlistDao.observePlaylists(),
        playlistDao.observeAllPlaylistTracks()
    ) { playlists, tracks ->
        val byPlaylist = tracks.groupBy { it.playlistId }
        playlists.map { entity ->
            AudioPlaylist(
                id = entity.id,
                name = entity.name,
                createdAt = entity.createdAt,
                trackIds = byPlaylist[entity.id]?.map { it.fileId }.orEmpty()
            )
        }
    }

    suspend fun createPlaylist(name: String): AudioPlaylistEntity = withContext(Dispatchers.IO) {
        val clean = name.trim().ifBlank { "My Playlist" }
        val entity = AudioPlaylistEntity(
            id = UUID.randomUUID().toString(),
            name = clean,
            createdAt = System.currentTimeMillis()
        )
        playlistDao.insertPlaylist(entity)
        entity
    }

    suspend fun renamePlaylist(playlistId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isNotBlank()) {
            playlistDao.renamePlaylist(playlistId, clean)
        }
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun addTracksToPlaylist(playlistId: String, fileIds: List<String>) = withContext(Dispatchers.IO) {
        if (fileIds.isEmpty()) return@withContext
        val baseTime = System.currentTimeMillis()
        val entities = fileIds.distinct().mapIndexed { index, fileId ->
            AudioPlaylistTrackEntity(
                playlistId = playlistId,
                fileId = fileId,
                addedAt = baseTime + index
            )
        }
        playlistDao.insertTracks(entities)
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, fileId: String) = withContext(Dispatchers.IO) {
        playlistDao.removeTrack(playlistId, fileId)
    }

    fun getStorageStats(indexedBytes: Long): StorageStats {
        val root = getPrimaryStorageRoot()
        val statFs = StatFs(root.absolutePath)
        return StorageStats(
            totalBytes = statFs.totalBytes,
            freeBytes = statFs.availableBytes,
            indexedBytes = indexedBytes
        )
    }

    suspend fun getNonSafeCount(): Int = withContext(Dispatchers.IO) {
        cachedFileDao.getNonSafeCount()
    }

    data class TransferResult(
        val transferredCount: Int,
        val alreadyInTargetCount: Int,
        val failedCount: Int,
        val targetLabel: String
    )

    suspend fun purgeZeroByteCachedFiles() = withContext(Dispatchers.IO) {
        val zeroRows = cachedFileDao.getZeroByteFiles()
        if (zeroRows.isEmpty()) return@withContext
        val refreshed = mutableListOf<CachedFileEntity>()
        val stillZeroIds = mutableListOf<String>()
        for (row in zeroRows) {
            val decodedUriPath = row.uriString
                .takeIf { !it.startsWith("content://", ignoreCase = true) && it.isNotBlank() }
                ?.removePrefix("file://")
                ?.let(FileUtils::percentDecodePath)
            val reloadedSize = reloadActualSizeBytes(
                filePath = if (!row.id.startsWith("content://")) row.id else decodedUriPath,
                contentUriStr = row.mediaContentUri.ifBlank { row.uriString.takeIf { it.startsWith("content://") }.orEmpty() }
            )
            if (reloadedSize > 0L) {
                refreshed.add(row.copy(sizeBytes = reloadedSize))
            } else {
                stillZeroIds.add(row.id)
            }
        }
        if (refreshed.isNotEmpty()) {
            cachedFileDao.upsertAll(refreshed)
        }
        if (stillZeroIds.isNotEmpty()) {
            deleteCachedByIdsChunked(stillZeroIds)
        }
    }

    private fun reloadActualSizeBytes(filePath: String?, contentUriStr: String?): Long {
        if (!filePath.isNullOrBlank()) {
            val diskFile = File(filePath)
            if (diskFile.exists() && diskFile.isFile) {
                val len = runCatching { diskFile.length() }.getOrDefault(0L)
                if (len > 0L) return len
            }
        }
        if (!contentUriStr.isNullOrBlank() && contentUriStr.startsWith("content://")) {
            val afdLen = runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(contentUriStr), "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
            if (afdLen > 0L) return afdLen
        }
        return 0L
    }

    /**
     * Background automatic scan:
     * 1. Queries MediaStore API across primary & removable volumes for Images, Videos, Audio, Downloads & Files.
     * 2. Uses prioritized direct java.io.File traversal for Documents, Downloads, ZIPs, and internal storage directories.
     * Streams non-safe batches into Room so files appear immediately while preserving zero-file guard & starred flags.
     * Only runs on startup / permission grant / explicit manual refresh — NEVER on file delete.
     */
    suspend fun performBackgroundScan(): Int = withContext(Dispatchers.IO) {
        _scanProgressFlow.value = 0.04f
        _scanStatusFlow.value = "Preparing storage…"
        prefsRepository.markScanStarted(System.currentTimeMillis())
        cachedFileDao.deleteZeroByteFiles()
        val primaryRootPath = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        val starredRows = cachedFileDao.getStarredKeys()
        val starredIds = HashSet<String>(starredRows.size * 2 + 8).apply {
            for (row in starredRows) {
                add(row.id)
                add(normalizeStoragePath(row.id, primaryRootPath))
                if (row.mediaContentUri.isNotBlank()) add(row.mediaContentUri)
            }
        }
        val pinnedRows = cachedFileDao.getPinnedKeys()
        val pinnedIds = HashSet<String>(pinnedRows.size * 2 + 8).apply {
            for (row in pinnedRows) {
                add(row.id)
                add(normalizeStoragePath(row.id, primaryRootPath))
                if (row.mediaContentUri.isNotBlank()) add(row.mediaContentUri)
            }
        }
        val existingNonSafeIds = HashSet<String>(cachedFileDao.getNonSafeIds())

        val seenDiskPaths = HashSet<String>(4096)
        val seenMediaUris = HashSet<String>(4096)
        val seenEntityIds = HashSet<String>(4096)
        val nonSafeBatch = ArrayList<CachedFileEntity>(FIRST_SCAN_BATCH_SIZE)
        val safeEntries = ArrayList<CachedFileEntity>()
        var flushedFirstBatch = false
        var totalIndexed = 0

        suspend fun flushNonSafeBatch(force: Boolean) {
            if (nonSafeBatch.isEmpty()) return
            val threshold = if (!flushedFirstBatch) FIRST_SCAN_BATCH_SIZE else SCAN_BATCH_SIZE
            if (!force && nonSafeBatch.size < threshold) return
            flushedFirstBatch = true
            cachedFileDao.upsertAll(nonSafeBatch.toList())
            nonSafeBatch.clear()
        }

        suspend fun recordNonSafe(entity: CachedFileEntity) {
            seenEntityIds.add(entity.id)
            nonSafeBatch.add(entity)
            totalIndexed++
            val threshold = if (!flushedFirstBatch) FIRST_SCAN_BATCH_SIZE else SCAN_BATCH_SIZE
            if (nonSafeBatch.size >= threshold) {
                flushNonSafeBatch(force = false)
            }
        }

        val hasAllFiles = StoragePermissions.hasAllFilesAccess(context)

        // 1. MediaStore scan: query fast media & downloads collections first so user sees items immediately, then Files
        val fastCollections = buildList {
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to FileCategory.IMAGES)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to FileCategory.VIDEOS)
            add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to FileCategory.AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI to null)
            }
        }
        val extraCollections = buildList {
            add(MediaStore.Files.getContentUri("external") to null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val volumes = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrNull().orEmpty()
                for (vol in volumes) {
                    if (vol == "external" || vol == "external_primary") continue
                    add(MediaStore.Images.Media.getContentUri(vol) to FileCategory.IMAGES)
                    add(MediaStore.Video.Media.getContentUri(vol) to FileCategory.VIDEOS)
                    add(MediaStore.Audio.Media.getContentUri(vol) to FileCategory.AUDIO)
                    add(MediaStore.Downloads.getContentUri(vol) to null)
                    add(MediaStore.Files.getContentUri(vol) to null)
                }
            }
        }

        val fastCount = fastCollections.size.coerceAtLeast(1)
        fastCollections.forEachIndexed { idx, (collectionUri, fixedCategory) ->
            _scanStatusFlow.value = when (fixedCategory) {
                FileCategory.IMAGES -> "Loading photos…"
                FileCategory.VIDEOS -> "Loading videos…"
                FileCategory.AUDIO -> "Loading audio tracks…"
                else -> "Loading downloads…"
            }
            val startP = 0.06f + (0.44f * idx / fastCount)
            val endP = 0.06f + (0.44f * (idx + 1) / fastCount)
            scanMediaStoreCollection(
                collectionUri = collectionUri,
                fixedCategory = fixedCategory,
                hasAllFiles = hasAllFiles,
                primaryRootPath = primaryRootPath,
                starredIds = starredIds,
                pinnedIds = pinnedIds,
                seenDiskPaths = seenDiskPaths,
                seenMediaUris = seenMediaUris,
                onEntity = { entity -> recordNonSafe(entity) },
                onProgress = { frac ->
                    _scanProgressFlow.value = (startP + (endP - startP) * frac).coerceIn(0.05f, 0.99f)
                }
            )
        }

        // Flush Photos/Videos/Audio/Downloads right away so UI populates almost instantaneously
        flushNonSafeBatch(force = true)
        _scanProgressFlow.value = 0.52f
        _scanStatusFlow.value = "Indexing documents & folders…"
        if (totalIndexed > 0) {
            prefsRepository.markScanCompleted(System.currentTimeMillis())
        }

        val extraCount = extraCollections.size.coerceAtLeast(1)
        extraCollections.forEachIndexed { idx, (collectionUri, fixedCategory) ->
            val startP = 0.52f + (0.22f * idx / extraCount)
            val endP = 0.52f + (0.22f * (idx + 1) / extraCount)
            scanMediaStoreCollection(
                collectionUri = collectionUri,
                fixedCategory = fixedCategory,
                hasAllFiles = hasAllFiles,
                primaryRootPath = primaryRootPath,
                starredIds = starredIds,
                pinnedIds = pinnedIds,
                seenDiskPaths = seenDiskPaths,
                seenMediaUris = seenMediaUris,
                onEntity = { entity -> recordNonSafe(entity) },
                onProgress = { frac ->
                    _scanProgressFlow.value = (startP + (endP - startP) * frac).coerceIn(0.52f, 0.74f)
                }
            )
        }
        flushNonSafeBatch(force = true)
        _scanProgressFlow.value = 0.75f

        // 2. Direct File API traversal across primary external storage and any SD/external volumes
        if (hasAllFiles) {
            _scanStatusFlow.value = "Scanning storage folders…"
            val storageRoots = getAllMountedStorageRoots()
            val visitedDirs = HashSet<String>(1024)
            val rootCount = storageRoots.size.coerceAtLeast(1)
            storageRoots.forEachIndexed { idx, rootDir ->
                val startP = 0.75f + (0.20f * idx / rootCount)
                val endP = 0.75f + (0.20f * (idx + 1) / rootCount)
                traverseExternalDirectory(
                    dir = rootDir,
                    root = rootDir,
                    primaryRootPath = primaryRootPath,
                    starredIds = starredIds,
                    pinnedIds = pinnedIds,
                    seenDiskPaths = seenDiskPaths,
                    visitedDirs = visitedDirs,
                    onEntity = { entity -> recordNonSafe(entity) },
                    onRootProgress = { frac ->
                        _scanProgressFlow.value = (startP + (endP - startP) * frac).coerceIn(0.75f, 0.95f)
                    }
                )
            }
        }

        // 3. Also scan app-private vaultRoot & Safe Folder
        _scanProgressFlow.value = 0.96f
        _scanStatusFlow.value = "Finalizing library…"
        val vaultVisitedDirs = HashSet<String>(64)
        traverseAppVaultDirectory(
            dir = vaultRoot,
            root = vaultRoot,
            origin = FileOrigin.APP_VAULT,
            isSafe = false,
            primaryRootPath = primaryRootPath,
            starredIds = starredIds,
            pinnedIds = pinnedIds,
            seenDiskPaths = seenDiskPaths,
            visitedDirs = vaultVisitedDirs,
            onEntity = { entity -> recordNonSafe(entity) }
        )
        traverseAppVaultDirectory(
            dir = safeVaultDir,
            root = safeVaultDir,
            origin = FileOrigin.SAFE_FOLDER,
            isSafe = true,
            primaryRootPath = primaryRootPath,
            starredIds = starredIds,
            pinnedIds = pinnedIds,
            seenDiskPaths = seenDiskPaths,
            visitedDirs = vaultVisitedDirs,
            onEntity = { entity ->
                safeEntries.add(entity)
                totalIndexed++
            }
        )

        flushNonSafeBatch(force = true)
        if (seenEntityIds.isNotEmpty() && existingNonSafeIds.isNotEmpty()) {
            val staleIds = existingNonSafeIds.filterNot { seenEntityIds.contains(it) }
            staleIds.chunked(500).forEach { chunk ->
                cachedFileDao.deleteByIds(chunk)
            }
        }

        if (safeEntries.isNotEmpty()) {
            safeEntries.chunked(500).forEach { chunk ->
                cachedFileDao.upsertAll(chunk)
            }
        }
        prefsRepository.markScanCompleted(System.currentTimeMillis())
        _scanProgressFlow.value = 1f
        _scanStatusFlow.value = "Library ready"
        totalIndexed
    }

    private fun getAllMountedStorageRoots(): List<File> {
        val roots = linkedSetOf<File>()
        val seenRoots = HashSet<String>()
        fun addRootIfValid(dir: File?) {
            if (dir != null && dir.exists() && dir.isDirectory && dir.canRead()) {
                val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (seenRoots.add(canon)) {
                    roots.add(dir)
                }
            }
        }
        addRootIfValid(Environment.getExternalStorageDirectory())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? android.os.storage.StorageManager
                sm?.storageVolumes?.forEach { vol ->
                    addRootIfValid(vol.directory)
                }
            }
        }
        return roots.toList()
    }

    /**
     * Soft-delete to Trash (48-hour retention) without triggering any full-storage rescan.
     * Copies payload to nantez_trash/, removes physical source + ONLY its Room row.
     */
    suspend fun moveFilesToTrashWithoutRescan(files: List<ManagedFile>): Int = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext 0
        val movedIds = mutableListOf<String>()
        val trashEntities = mutableListOf<TrashItemEntity>()
        val now = System.currentTimeMillis()
        val expiresAt = now + TRASH_TTL_MS

        for (file in files.distinctBy { it.id }) {
            if (!inFlightFileIds.add(file.id)) continue
            try {
                val trashId = UUID.randomUUID().toString()
                val safeFileName = "${trashId}_${file.name.replace('/', '_')}"
                val trashTarget = File(trashDir, safeFileName)
                val copied = runCatching {
                    openInputStream(file)?.use { input ->
                        trashTarget.outputStream().buffered(32 * 1024).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var bytesRead = input.read(buffer)
                            while (bytesRead >= 0) {
                                if (bytesRead > 0) output.write(buffer, 0, bytesRead)
                                bytesRead = input.read(buffer)
                            }
                            output.flush()
                        }
                        true
                    } ?: false
                }.getOrDefault(false)

                if (!copied || !trashTarget.exists() || trashTarget.length() <= 0L) {
                    runCatching { trashTarget.delete() }
                    continue
                }

                val originalPath = FileUtils.resolveExistingLocalFile(file)?.absolutePath
                    ?: FileUtils.candidateLocalPaths(file).firstOrNull().orEmpty()
                markSuppressed(file.id, originalPath, file.mediaContentUri, file.uriString)
                val removed = runCatching { deletePhysicalFile(file) }.getOrDefault(false)
                if (removed) {
                    movedIds.add(file.id)
                    trashEntities.add(
                        TrashItemEntity(
                            id = trashId,
                            name = file.name,
                            extension = file.extension,
                            mimeType = file.mimeType,
                            sizeBytes = trashTarget.length().coerceAtLeast(file.sizeBytes),
                            originalPath = originalPath,
                            trashFilePath = trashTarget.absolutePath,
                            parentFolder = file.parentFolder,
                            categoryName = file.category.name,
                            deletedAt = now,
                            expiresAt = expiresAt
                        )
                    )
                } else {
                    runCatching { trashTarget.delete() }
                }
            } finally {
                inFlightFileIds.remove(file.id)
            }
        }

        if (trashEntities.isNotEmpty()) {
            runCatching { trashDao.upsertAll(trashEntities) }
        }
        if (movedIds.isNotEmpty()) {
            deleteCachedByIdsChunked(movedIds)
            removePlaylistTracksChunked(movedIds)
        }
        movedIds.size
    }

    suspend fun restoreFromTrash(items: List<TrashItemEntity>): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        val restoredIds = mutableListOf<String>()
        val root = getPrimaryStorageRoot()
        val restoredEntities = mutableListOf<CachedFileEntity>()

        for (item in items) {
            val src = File(item.trashFilePath)
            if (!src.exists()) {
                restoredIds.add(item.id)
                continue
            }
            val desiredFile = if (item.originalPath.isNotBlank() && !item.originalPath.startsWith(safeVaultDir.absolutePath)) {
                val origParent = File(item.originalPath).parentFile
                if (origParent != null && (origParent.exists() || origParent.mkdirs())) {
                    uniqueTargetFile(origParent, item.name)
                } else {
                    uniqueTargetFile(File(root, "Download").apply { mkdirs() }, item.name)
                }
            } else {
                uniqueTargetFile(File(root, "Download").apply { mkdirs() }, item.name)
            }

            val ok = runCatching {
                src.inputStream().use { input ->
                    desiredFile.outputStream().use { out -> input.copyTo(out) }
                }
                src.delete()
                true
            }.getOrDefault(false)

            if (ok && desiredFile.exists()) {
                restoredIds.add(item.id)
                restoredEntities.add(
                    buildEntityFromFile(
                        file = desiredFile,
                        root = if (desiredFile.absolutePath.startsWith(root.absolutePath)) root else vaultRoot,
                        origin = if (StoragePermissions.hasAllFilesAccess(context)) FileOrigin.EXTERNAL_STORAGE else FileOrigin.APP_VAULT,
                        isSafe = false,
                        isStarred = false,
                        existingMediaUri = ""
                    )
                )
            }
        }

        if (restoredEntities.isNotEmpty()) {
            cachedFileDao.upsertAll(restoredEntities)
        }
        if (restoredIds.isNotEmpty()) {
            deleteTrashByIdsChunked(restoredIds)
        }
        restoredEntities.size
    }

    suspend fun deleteTrashPermanently(items: List<TrashItemEntity>): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        val ids = mutableListOf<String>()
        for (item in items) {
            runCatching { File(item.trashFilePath).delete() }
            ids.add(item.id)
        }
        deleteTrashByIdsChunked(ids)
        ids.size
    }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val all = trashDao.getAllSnapshot()
        deleteTrashPermanently(all)
    }

    suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        val expired = trashDao.getExpired(System.currentTimeMillis())
        if (expired.isEmpty()) return@withContext 0
        deleteTrashPermanently(expired)
    }

    /**
     * Surgical delete: removes file(s) from disk / MediaStore and deletes ONLY their rows from Room.
     * ZERO full-storage rescan!
     */
    suspend fun deleteFilesWithoutRescan(files: List<ManagedFile>): Int = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext 0
        val deletedIds = mutableListOf<String>()

        for (file in files.distinctBy { it.id }) {
            if (!inFlightFileIds.add(file.id)) continue
            try {
                markSuppressed(file.id, file.mediaContentUri, file.uriString)
                val removed = deletePhysicalFile(file)
                if (removed) {
                    deletedIds.add(file.id)
                }
            } finally {
                inFlightFileIds.remove(file.id)
            }
        }

        if (deletedIds.isNotEmpty()) {
            deleteCachedByIdsChunked(deletedIds)
            removePlaylistTracksChunked(deletedIds)
        }
        deletedIds.size
    }

    /**
     * Removes a single stale Room cache entry when the underlying file no longer exists on disk.
     */
    suspend fun deleteStaleCacheEntry(fileId: String) = withContext(Dispatchers.IO) {
        if (fileId.isNotBlank()) {
            cachedFileDao.deleteById(fileId)
        }
    }

    private fun deletePhysicalFile(file: ManagedFile): Boolean {
        return try {
            var fileDeleted = true
            val diskPath = FileUtils.resolveExistingLocalFile(file)?.absolutePath
                ?: FileUtils.candidateLocalPaths(file).firstOrNull()

            if (diskPath != null) {
                val target = File(diskPath)
                if (target.exists()) {
                    fileDeleted = target.delete()
                }
            }

            // Also remove MediaStore row if backed by MediaStore
            if (file.mediaContentUri.startsWith("content://")) {
                runCatching {
                    context.contentResolver.delete(Uri.parse(file.mediaContentUri), null, null)
                }
            } else if (file.uriString.startsWith("content://")) {
                val count = runCatching {
                    context.contentResolver.delete(Uri.parse(file.uriString), null, null)
                }.getOrDefault(0)
                if (diskPath == null) fileDeleted = count > 0
            }

            fileDeleted
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Called by FileObserver on CREATE / CLOSE_WRITE / MOVED_TO for a single file.
     * Indexes ONLY that single item with zero full rescan.
     */
    suspend fun upsertSingleFileFromPath(file: File) = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) return@withContext
        if (isIgnoredSystemPath(file.absolutePath)) return@withContext
        if (isSuppressed(file.absolutePath)) return@withContext

        runCatching {
            val existing = cachedFileDao.getById(file.absolutePath)
            val root = getPrimaryStorageRoot()
            val entity = buildEntityFromFile(
                file = file,
                root = if (file.absolutePath.startsWith(root.absolutePath)) root else vaultRoot,
                origin = if (file.absolutePath.startsWith(vaultRoot.absolutePath)) FileOrigin.APP_VAULT else FileOrigin.EXTERNAL_STORAGE,
                isSafe = false,
                isStarred = existing?.isStarred ?: false,
                isPinned = existing?.isPinned ?: false,
                existingMediaUri = existing?.mediaContentUri ?: ""
            )
            cachedFileDao.upsert(entity)
        }
    }

    /**
     * Called by FileObserver on DELETE / MOVED_FROM for a single file path.
     * Deletes ONLY that single item from Room with zero full rescan.
     */
    suspend fun deleteSingleFileByPath(path: String) = withContext(Dispatchers.IO) {
        runCatching { cachedFileDao.deleteById(path) }
    }

    /**
     * Called by ContentObserver on MediaStore change for a specific item URI.
     * Queries ONLY that URI and either upserts or deletes that single entry.
     */
    suspend fun syncSingleMediaUri(uri: Uri) = withContext(Dispatchers.IO) {
        val uriStr = uri.toString()
        val fixedCategory: FileCategory? = when {
            uriStr.contains("/images/") -> FileCategory.IMAGES
            uriStr.contains("/video/") -> FileCategory.VIDEOS
            uriStr.contains("/audio/") -> FileCategory.AUDIO
            uriStr.contains("/downloads/") || uriStr.contains("/file/") -> null
            else -> return@withContext
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )

        var foundEntity: CachedFileEntity? = null
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)) ?: return@use
                    val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) ?: "" else ""
                    val mime = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE))
                        ?: FileUtils.inferMimeType(name)
                    val size = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
                    val modSec = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED))

                    val realSize = when {
                        size > 0L -> size
                        dataPath.isNotBlank() -> File(dataPath).length().coerceAtLeast(0L)
                        else -> 0L
                    }
                    val diskFile = if (dataPath.isNotBlank()) File(dataPath) else null
                    val notDirectory = diskFile == null || !diskFile.isDirectory
                    if (realSize > 0L && notDirectory && (dataPath.isBlank() || !isIgnoredSystemPath(dataPath))) {
                        val canonicalId = dataPath.ifBlank { uriStr }
                        if (isSuppressed(canonicalId, dataPath, uriStr)) return@use
                        val existing = cachedFileDao.getById(canonicalId)
                        val ext = FileUtils.getExtension(name)
                        val parentName = if (dataPath.isNotBlank()) File(dataPath).parentFile?.name ?: "" else ""
                        val resolvedCategory = fixedCategory ?: FileUtils.classifyCategory(ext, mime, parentName)
                        foundEntity = buildMediaStoreEntity(
                            id = canonicalId,
                            name = name,
                            dataPath = dataPath,
                            contentUriStr = uriStr,
                            mimeType = mime,
                            sizeBytes = realSize,
                            lastModified = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis(),
                            category = resolvedCategory,
                            isStarred = existing?.isStarred ?: false,
                            isPinned = existing?.isPinned ?: false
                        )
                    }
                }
            }
        }

        val entityToUpsert = foundEntity
        runCatching {
            if (entityToUpsert != null) {
                cachedFileDao.upsert(entityToUpsert)
            } else {
                // Item no longer exists in MediaStore -> remove just this item!
                cachedFileDao.deleteByMediaUri(uriStr)
            }
        }
    }

    /**
     * Ultra-fast incremental delta sync querying ONLY MediaStore rows added or modified since
     * [sinceEpochSec] (plus a small safety buffer), avoiding full rescans of thousands of files.
     */
    suspend fun syncIncrementalMediaChanges(sinceEpochSec: Long): Int = withContext(Dispatchers.IO) {
        val safeSince = (sinceEpochSec - 8L).coerceAtLeast(0L)
        if (safeSince <= 0L) return@withContext 0
        val hasAllFiles = StoragePermissions.hasAllFilesAccess(context)
        val primaryRootPath = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        val starredRows = cachedFileDao.getStarredKeys()
        val starredIds = HashSet<String>(starredRows.size * 2 + 4).apply {
            for (row in starredRows) {
                add(row.id)
                add(normalizeStoragePath(row.id, primaryRootPath))
                if (row.mediaContentUri.isNotBlank()) add(row.mediaContentUri)
            }
        }
        val pinnedRows = cachedFileDao.getPinnedKeys()
        val pinnedIds = HashSet<String>(pinnedRows.size * 2 + 4).apply {
            for (row in pinnedRows) {
                add(row.id)
                add(normalizeStoragePath(row.id, primaryRootPath))
                if (row.mediaContentUri.isNotBlank()) add(row.mediaContentUri)
            }
        }

        val deltaCollections = buildList {
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to FileCategory.IMAGES)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to FileCategory.VIDEOS)
            add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to FileCategory.AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI to null)
            }
            add(MediaStore.Files.getContentUri("external") to null)
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        val upserts = ArrayList<CachedFileEntity>(32)
        val seenIds = HashSet<String>(64)

        for ((collectionUri, fixedCategory) in deltaCollections) {
            runCatching {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} >= ?",
                    arrayOf(safeSince.toString()),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        val rowId = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) ?: "" else ""
                        if (dataPath.isNotBlank() && isIgnoredSystemPath(dataPath)) continue
                        val normalized = if (dataPath.isNotBlank()) normalizeStoragePath(dataPath, primaryRootPath) else ""
                        val mime = cursor.getString(mimeIdx) ?: FileUtils.inferMimeType(name)
                        val rawSize = cursor.getLong(sizeIdx)
                        val realSize = when {
                            rawSize > 0L -> rawSize
                            dataPath.isNotBlank() -> File(dataPath).length().coerceAtLeast(0L)
                            else -> 0L
                        }
                        if (realSize <= 0L) continue
                        if (dataPath.isNotBlank()) {
                            val diskFile = File(dataPath)
                            if (diskFile.isDirectory) continue
                        }
                        val contentUriStr = android.content.ContentUris.withAppendedId(collectionUri, rowId).toString()
                        val canonicalId = normalized.ifBlank { dataPath.ifBlank { contentUriStr } }
                        if (isSuppressed(canonicalId, dataPath, normalized, contentUriStr)) continue
                        if (!seenIds.add(canonicalId)) continue
                        val modSec = cursor.getLong(modIdx)
                        val ext = FileUtils.getExtension(name)
                        val parentName = if (normalized.isNotBlank()) normalized.substringBeforeLast('/', "").substringAfterLast('/', "") else ""
                        val resolvedCategory = fixedCategory ?: FileUtils.classifyCategory(ext, mime, parentName)
                        val starred = starredIds.contains(canonicalId) ||
                            (dataPath.isNotBlank() && starredIds.contains(dataPath)) ||
                            starredIds.contains(contentUriStr)
                        val pinned = pinnedIds.contains(canonicalId) ||
                            (dataPath.isNotBlank() && pinnedIds.contains(dataPath)) ||
                            pinnedIds.contains(contentUriStr)

                        upserts.add(
                            buildMediaStoreEntity(
                                id = canonicalId,
                                name = name,
                                dataPath = normalized.ifBlank { dataPath },
                                contentUriStr = contentUriStr,
                                mimeType = mime,
                                sizeBytes = realSize,
                                lastModified = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis(),
                                category = resolvedCategory,
                                isStarred = starred,
                                isPinned = pinned,
                                hasAllFiles = hasAllFiles,
                                primaryRootPath = primaryRootPath
                            )
                        )
                    }
                }
            }
        }

        if (upserts.isNotEmpty()) {
            cachedFileDao.upsertAll(upserts)
        }
        upserts.size
    }

    suspend fun toggleStarred(file: ManagedFile) = withContext(Dispatchers.IO) {
        cachedFileDao.setStarred(file.id, !file.isStarred)
    }

    suspend fun togglePinned(file: ManagedFile) = withContext(Dispatchers.IO) {
        cachedFileDao.setPinned(file.id, !file.isPinned)
    }

    suspend fun moveFilesToSafeFolder(files: List<ManagedFile>): Pair<Int, String?> = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext 0 to null
        val oldIds = ArrayList<String>(files.size)
        val newEntities = ArrayList<CachedFileEntity>(files.size)
        var lastError: String? = null
        val copyBuf = ByteArray(64 * 1024)

        for (file in files.distinctBy { it.id }) {
            if (file.isInSafeFolder) continue
            if (!inFlightFileIds.add(file.id)) continue
            try {
                val res = runCatching {
                    val destFile = uniqueTargetFile(safeVaultDir, file.name)
                    var copiedBytes = 0L
                    openInputStream(file)?.buffered(copyBuf.size)?.use { input ->
                        destFile.outputStream().buffered(copyBuf.size).use { output ->
                            while (true) {
                                val n = input.read(copyBuf)
                                if (n <= 0) break
                                output.write(copyBuf, 0, n)
                                copiedBytes += n
                            }
                        }
                    } ?: error("Cannot read source file")
                    if (!destFile.exists() || (file.sizeBytes > 0L && copiedBytes == 0L)) {
                        runCatching { destFile.delete() }
                        error("Failed to copy file into Safe Folder")
                    }
                    val origPath = FileUtils.resolveExistingLocalFile(file)?.absolutePath
                    markSuppressed(file.id, origPath, file.mediaContentUri, file.uriString)
                    deletePhysicalFile(file)
                    CachedFileEntity(
                        id = destFile.absolutePath,
                        name = destFile.name,
                        extension = FileUtils.getExtension(destFile.name),
                        mimeType = file.mimeType,
                        sizeBytes = destFile.length(),
                        lastModified = destFile.lastModified(),
                        uriString = Uri.fromFile(destFile).toString(),
                        mediaContentUri = "",
                        parentFolder = "Safe folder",
                        relativePath = "Safe folder/${destFile.name}",
                        categoryName = file.category.name,
                        originName = FileOrigin.SAFE_FOLDER.name,
                        isInDownloads = false,
                        isStarred = file.isStarred,
                        isPinned = file.isPinned,
                        isInSafeFolder = true,
                        sourceTag = "Safe Folder"
                    )
                }
                res.onSuccess { entity ->
                    oldIds.add(file.id)
                    newEntities.add(entity)
                }.onFailure { err ->
                    lastError = err.message
                }
            } finally {
                inFlightFileIds.remove(file.id)
            }
        }

        if (oldIds.isNotEmpty()) {
            deleteCachedByIdsChunked(oldIds)
            removePlaylistTracksChunked(oldIds)
        }
        if (newEntities.isNotEmpty()) {
            runCatching { cachedFileDao.upsertAll(newEntities) }
        }
        newEntities.size to lastError
    }

    suspend fun moveToSafeFolder(file: ManagedFile): Result<ManagedFile> = withContext(Dispatchers.IO) {
        val (moved, err) = moveFilesToSafeFolder(listOf(file))
        if (moved > 0) {
            runCatching {
                cachedFileDao.getAllSnapshot()
                    .firstOrNull { it.isInSafeFolder && it.name.startsWith(file.name.substringBeforeLast('.')) }
                    ?.toDomain()
                    ?: error("File moved to Safe Folder")
            }
        } else {
            Result.failure(IllegalStateException(err ?: "Failed to move file into Safe Folder"))
        }
    }

    suspend fun removeFromSafeFolder(file: ManagedFile): Result<ManagedFile> = withContext(Dispatchers.IO) {
        runCatching {
            val targetSubfolder = when (file.category) {
                FileCategory.IMAGES -> "Pictures"
                FileCategory.VIDEOS -> "Movies"
                FileCategory.AUDIO -> "Music"
                FileCategory.DOWNLOADS -> "Download"
                FileCategory.ARCHIVES -> "NANTEZFILES/Converted"
                FileCategory.DOCUMENTS -> "Documents"
            }
            val baseRoot = getPrimaryStorageRoot()
            val destDir = File(baseRoot, targetSubfolder).apply { mkdirs() }
            val destFile = uniqueTargetFile(destDir, file.name)

            val copyBuf = ByteArray(64 * 1024)
            var copiedBytes = 0L
            openInputStream(file)?.buffered(copyBuf.size)?.use { input ->
                destFile.outputStream().buffered(copyBuf.size).use { output ->
                    while (true) {
                        val n = input.read(copyBuf)
                        if (n <= 0) break
                        output.write(copyBuf, 0, n)
                        copiedBytes += n
                    }
                }
            } ?: error("Cannot read safe file")
            if (!destFile.exists() || (file.sizeBytes > 0L && copiedBytes == 0L)) {
                runCatching { destFile.delete() }
                error("Failed to restore file from Safe Folder")
            }

            deletePhysicalFile(file)
            cachedFileDao.deleteById(file.id)

            val newEntity = buildEntityFromFile(
                file = destFile,
                root = baseRoot,
                origin = if (StoragePermissions.hasAllFilesAccess(context)) FileOrigin.EXTERNAL_STORAGE else FileOrigin.APP_VAULT,
                isSafe = false,
                isStarred = file.isStarred,
                isPinned = file.isPinned,
                existingMediaUri = ""
            )
            cachedFileDao.upsert(newEntity)
            newEntity.toDomain()
        }
    }

    private fun resolveSourceDiskFile(file: ManagedFile): File? {
        FileUtils.resolveExistingLocalFile(file)?.let { return it }
        val primaryRoot = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        for (path in FileUtils.candidateLocalPaths(file)) {
            val normalized = File(normalizeStoragePath(path, primaryRoot))
            if (normalized.exists() && normalized.isFile) return normalized
        }
        return null
    }

    private fun resolveDestinationDir(targetRelativeDir: String): File? {
        val cleanRel = targetRelativeDir.trim().trim('/')
        val primaryRoot = getPrimaryStorageRoot()
        val directDest = if (cleanRel.isBlank()) primaryRoot else File(primaryRoot, cleanRel)
        if (!directDest.exists()) {
            runCatching { directDest.mkdirs() }
        }
        if (directDest.exists() && directDest.isDirectory && directDest.canWrite()) {
            return directDest
        }
        // Fallback when All Files Access isn't granted: map target inside app-writable vaultRoot
        if (!StoragePermissions.hasAllFilesAccess(context)) {
            val vaultDest = if (cleanRel.isBlank()) vaultRoot else File(vaultRoot, cleanRel)
            if (!vaultDest.exists()) runCatching { vaultDest.mkdirs() }
            if (vaultDest.exists() && vaultDest.isDirectory && vaultDest.canWrite()) {
                return vaultDest
            }
        }
        return null
    }

    private fun writeViaMediaStorePublic(file: ManagedFile, targetRelativeDir: String): CachedFileEntity? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cleanRel = targetRelativeDir.trim().trim('/')
        val relPath = when {
            cleanRel.isBlank() -> Environment.DIRECTORY_DOWNLOADS + "/NANTEZFILES"
            cleanRel.startsWith(Environment.DIRECTORY_DOWNLOADS, ignoreCase = true) ||
                cleanRel.startsWith(Environment.DIRECTORY_DOCUMENTS, ignoreCase = true) -> cleanRel
            else -> "${Environment.DIRECTORY_DOWNLOADS}/$cleanRel"
        }
        return runCatching {
            val mime = file.mimeType.ifBlank { FileUtils.inferMimeType(file.name) }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            val bytesCopied = resolver.openOutputStream(destUri)?.use { out ->
                openInputStream(file)?.use { input -> input.copyTo(out) } ?: -1L
            } ?: -1L
            if (bytesCopied <= 0L) {
                runCatching { resolver.delete(destUri, null, null) }
                return@runCatching null
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(destUri, values, null, null)

            buildMediaStoreEntity(
                id = destUri.toString(),
                name = file.name,
                dataPath = "",
                contentUriStr = destUri.toString(),
                mimeType = mime,
                sizeBytes = bytesCopied,
                lastModified = System.currentTimeMillis(),
                category = FileUtils.classifyCategory(file.extension, mime, relPath.substringAfterLast('/')),
                isStarred = file.isStarred,
                isPinned = file.isPinned
            )
        }.getOrNull()
    }

    suspend fun moveFilesToFolder(
        files: List<ManagedFile>,
        targetRelativeDir: String
    ): TransferResult = withContext(Dispatchers.IO) {
        val cleanRel = targetRelativeDir.trim().trim('/')
        val targetLabel = cleanRel.ifBlank { "Root storage" }
        if (files.isEmpty()) return@withContext TransferResult(0, 0, 0, targetLabel)

        val baseRoot = getPrimaryStorageRoot()
        val destDir = resolveDestinationDir(cleanRel)
        val usePublicMediaStore = destDir == null && !StoragePermissions.hasAllFilesAccess(context)
        if (destDir == null && !usePublicMediaStore) {
            return@withContext TransferResult(0, 0, files.size, targetLabel)
        }

        val movedOldIds = mutableListOf<String>()
        val upserted = mutableListOf<CachedFileEntity>()
        val newMediaPaths = mutableListOf<String>()
        var alreadyCount = 0
        var failedCount = 0

        for (file in files) {
            val sourceFile = resolveSourceDiskFile(file)
            if (destDir != null) {
                val srcParentCanon = sourceFile?.parentFile?.let { p ->
                    runCatching { p.canonicalPath }.getOrDefault(p.absolutePath)
                }
                val dstDirCanon = runCatching { destDir.canonicalPath }.getOrDefault(destDir.absolutePath)
                if (srcParentCanon != null && srcParentCanon == dstDirCanon) {
                    alreadyCount++
                    continue
                }

                val destFile = uniqueTargetFile(destDir, file.name)
                var movedOk = false
                if (sourceFile != null && runCatching { sourceFile.renameTo(destFile) }.getOrDefault(false) && destFile.exists()) {
                    if (file.mediaContentUri.startsWith("content://")) {
                        runCatching { context.contentResolver.delete(Uri.parse(file.mediaContentUri), null, null) }
                    }
                    movedOk = true
                } else {
                    val copied = runCatching {
                        val stream = openInputStream(file) ?: sourceFile?.inputStream()
                        stream?.use { input ->
                            destFile.outputStream().use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                                output.flush()
                            }
                            true
                        } ?: false
                    }.getOrDefault(false)
                    if (copied && destFile.exists() && destFile.length() > 0L) {
                        val deletedSource = if (sourceFile != null) {
                            runCatching { sourceFile.delete() }.getOrDefault(false) || deletePhysicalFile(file)
                        } else {
                            deletePhysicalFile(file)
                        }
                        if (deletedSource || !(sourceFile?.exists() ?: false)) {
                            movedOk = true
                        } else {
                            // Remove duplicate copy if source could not be deleted (e.g., read-only MediaStore URI)
                            runCatching { destFile.delete() }
                        }
                    } else {
                        runCatching { destFile.delete() }
                    }
                }

                if (movedOk && destFile.exists()) {
                    val entityOrigin = if (destFile.absolutePath.startsWith(vaultRoot.absolutePath)) {
                        FileOrigin.APP_VAULT
                    } else if (StoragePermissions.hasAllFilesAccess(context)) {
                        FileOrigin.EXTERNAL_STORAGE
                    } else {
                        FileOrigin.APP_VAULT
                    }
                    val entityRoot = if (destFile.absolutePath.startsWith(baseRoot.absolutePath)) baseRoot else vaultRoot
                    val preservedTag = if (file.sourceTag.startsWith("Converted", ignoreCase = true)) file.sourceTag else null
                    val entity = buildEntityFromFile(
                        file = destFile,
                        root = entityRoot,
                        origin = entityOrigin,
                        isSafe = false,
                        isStarred = file.isStarred,
                        isPinned = file.isPinned,
                        existingMediaUri = "",
                        overrideSourceTag = preservedTag
                    )
                    movedOldIds.add(file.id)
                    upserted.add(entity)
                    newMediaPaths.add(destFile.absolutePath)
                    if (entity.id != file.id) {
                        runCatching { playlistDao.reassignTrackFileId(file.id, entity.id) }
                    }
                } else {
                    failedCount++
                }
            } else {
                val entity = writeViaMediaStorePublic(file, cleanRel)
                if (entity != null) {
                    deletePhysicalFile(file)
                    movedOldIds.add(file.id)
                    upserted.add(entity)
                    if (entity.id != file.id) {
                        runCatching { playlistDao.reassignTrackFileId(file.id, entity.id) }
                    }
                } else {
                    failedCount++
                }
            }
        }

        if (movedOldIds.isNotEmpty()) {
            deleteCachedByIdsChunked(movedOldIds)
        }
        if (upserted.isNotEmpty()) {
            cachedFileDao.upsertAll(upserted)
        }
        if (newMediaPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, newMediaPaths.toTypedArray(), null, null)
            }
        }
        TransferResult(
            transferredCount = upserted.size,
            alreadyInTargetCount = alreadyCount,
            failedCount = failedCount,
            targetLabel = targetLabel
        )
    }

    suspend fun copyFilesToFolder(
        files: List<ManagedFile>,
        targetRelativeDir: String
    ): TransferResult = withContext(Dispatchers.IO) {
        val cleanRel = targetRelativeDir.trim().trim('/')
        val targetLabel = cleanRel.ifBlank { "Root storage" }
        if (files.isEmpty()) return@withContext TransferResult(0, 0, 0, targetLabel)

        val baseRoot = getPrimaryStorageRoot()
        val destDir = resolveDestinationDir(cleanRel)
        val usePublicMediaStore = destDir == null && !StoragePermissions.hasAllFilesAccess(context)
        if (destDir == null && !usePublicMediaStore) {
            return@withContext TransferResult(0, 0, files.size, targetLabel)
        }

        val upserted = mutableListOf<CachedFileEntity>()
        val newMediaPaths = mutableListOf<String>()
        var failedCount = 0

        for (file in files) {
            val sourceFile = resolveSourceDiskFile(file)
            if (destDir != null) {
                val destFile = uniqueTargetFile(destDir, file.name)
                val copied = runCatching {
                    val stream = openInputStream(file) ?: sourceFile?.inputStream()
                    stream?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                            output.flush()
                        }
                        true
                    } ?: false
                }.getOrDefault(false)

                if (copied && destFile.exists() && destFile.length() > 0L) {
                    val entityOrigin = if (destFile.absolutePath.startsWith(vaultRoot.absolutePath)) {
                        FileOrigin.APP_VAULT
                    } else if (StoragePermissions.hasAllFilesAccess(context)) {
                        FileOrigin.EXTERNAL_STORAGE
                    } else {
                        FileOrigin.APP_VAULT
                    }
                    val entityRoot = if (destFile.absolutePath.startsWith(baseRoot.absolutePath)) baseRoot else vaultRoot
                    val preservedTag = if (file.sourceTag.startsWith("Converted", ignoreCase = true)) file.sourceTag else null
                    upserted.add(
                        buildEntityFromFile(
                            file = destFile,
                            root = entityRoot,
                            origin = entityOrigin,
                            isSafe = false,
                            isStarred = false,
                            existingMediaUri = "",
                            overrideSourceTag = preservedTag
                        )
                    )
                    newMediaPaths.add(destFile.absolutePath)
                } else {
                    runCatching { destFile.delete() }
                    failedCount++
                }
            } else {
                val entity = writeViaMediaStorePublic(file, cleanRel)
                if (entity != null) {
                    upserted.add(entity.copy(isStarred = false))
                } else {
                    failedCount++
                }
            }
        }

        if (upserted.isNotEmpty()) {
            cachedFileDao.upsertAll(upserted)
        }
        if (newMediaPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, newMediaPaths.toTypedArray(), null, null)
            }
        }
        TransferResult(
            transferredCount = upserted.size,
            alreadyInTargetCount = 0,
            failedCount = failedCount,
            targetLabel = targetLabel
        )
    }

    suspend fun renameFile(file: ManagedFile, newNameRaw: String): Result<ManagedFile> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = newNameRaw.trim().replace("/", "_")
            require(sanitized.isNotBlank()) { "Filename cannot be empty" }
            val finalName = if (FileUtils.getExtension(sanitized).isEmpty() && file.extension.isNotEmpty()) {
                "$sanitized.${file.extension}"
            } else {
                sanitized
            }

            val oldFile = FileUtils.resolveExistingLocalFile(file)
                ?: FileUtils.candidateLocalPaths(file).firstOrNull()?.let(::File)
                ?: error("Source file no longer exists on disk")
            require(oldFile.exists()) { "Source file no longer exists on disk" }
            val target = File(oldFile.parentFile, finalName)
            require(!target.exists()) { "A file named '$finalName' already exists" }
            require(oldFile.renameTo(target)) { "Failed to rename file" }

            cachedFileDao.deleteById(file.id)
            val updated = buildEntityFromFile(
                file = target,
                root = getPrimaryStorageRoot(),
                origin = file.origin,
                isSafe = file.isInSafeFolder,
                isStarred = file.isStarred,
                isPinned = file.isPinned,
                existingMediaUri = ""
            )
            cachedFileDao.upsert(updated)
            updated.toDomain()
        }
    }

    suspend fun createQuickTextDocument(
        fileName: String,
        content: String,
        folderName: String = "Documents"
    ): Result<ManagedFile> = withContext(Dispatchers.IO) {
        runCatching {
            val root = getPrimaryStorageRoot()
            val destDir = File(root, folderName).apply { mkdirs() }
            val destFile = uniqueTargetFile(destDir, fileName)
            destFile.writeText(content)
            val entity = buildEntityFromFile(
                file = destFile,
                root = root,
                origin = if (StoragePermissions.hasAllFilesAccess(context)) FileOrigin.EXTERNAL_STORAGE else FileOrigin.APP_VAULT,
                isSafe = false,
                isStarred = false,
                existingMediaUri = ""
            )
            cachedFileDao.upsert(entity)
            entity.toDomain()
        }
    }

    suspend fun createFolder(parentRelativePath: String, folderName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = folderName.trim().replace("/", "_")
            require(cleanName.isNotBlank()) { "Folder name cannot be empty" }
            val root = getPrimaryStorageRoot()
            val base = if (parentRelativePath.isBlank()) root else File(root, parentRelativePath)
            val newDir = File(base, cleanName)
            require(!newDir.exists()) { "Folder '$cleanName' already exists" }
            require(newDir.mkdirs()) { "Unable to create folder" }
            newDir
        }
    }

    fun listInternalDirectories(relativePath: String): List<FolderItem> {
        val root = getPrimaryStorageRoot()
        val dir = if (relativePath.isBlank()) root else File(root, relativePath)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return emptyList()
        return runCatching { dir.listFiles() }.getOrNull()
            ?.filter { it.isDirectory && it.canRead() && !isIgnoredSystemPath(it.absolutePath) }
            ?.map { sub ->
                val rel = runCatching { sub.relativeTo(root).path }.getOrDefault(sub.name)
                val count = runCatching {
                    sub.list()?.count { name ->
                        !name.equals(".\$Trash\$", ignoreCase = true) &&
                            !name.startsWith(".trash", ignoreCase = true) &&
                            !name.equals(".thumbnails", ignoreCase = true)
                    } ?: 0
                }.getOrDefault(0)
                FolderItem(
                    name = sub.name,
                    relativePath = rel,
                    absolutePath = sub.absolutePath,
                    childCount = count
                )
            }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    suspend fun registerConvertedFile(
        outputFile: File,
        sourceName: String,
        sourceExt: String,
        targetExt: String,
        notes: String
    ): ManagedFile = withContext(Dispatchers.IO) {
        val root = getPrimaryStorageRoot()
        val normalizedFile = File(normalizeStoragePath(outputFile.absolutePath, root.absolutePath))
        val effectiveFile = if (normalizedFile.exists()) normalizedFile else outputFile
        val now = System.currentTimeMillis()
        runCatching { effectiveFile.setLastModified(now) }
        val entity = buildEntityFromFile(
            file = effectiveFile,
            root = if (effectiveFile.absolutePath.startsWith(root.absolutePath)) root else vaultRoot,
            origin = if (StoragePermissions.hasAllFilesAccess(context)) FileOrigin.EXTERNAL_STORAGE else FileOrigin.APP_VAULT,
            isSafe = false,
            isStarred = false,
            existingMediaUri = "",
            overrideSourceTag = "Converted · ${sourceExt.uppercase()}→${targetExt.uppercase()}",
            overrideLastModified = now
        )
        cachedFileDao.upsert(entity)
        runCatching {
            MediaScannerConnection.scanFile(context, arrayOf(effectiveFile.absolutePath), null, null)
        }
        conversionHistoryDao.insertRecord(
            ConversionRecordEntity(
                sourceName = sourceName,
                sourceFormat = sourceExt.uppercase(),
                targetFormat = targetExt.uppercase(),
                outputName = outputFile.name,
                outputUriString = entity.uriString,
                outputSizeBytes = outputFile.length(),
                timestamp = now,
                notes = notes
            )
        )
        entity.toDomain()
    }

    /**
     * Batch-registers multiple extracted or converted output files using a single Room upsertAll,
     * one MediaScanner call, and one history summary row — avoids lag and SQLite thrashing on
     * multi-file ZIP archives.
     */
    suspend fun registerConvertedFilesBatch(
        outputFiles: List<File>,
        sourceName: String,
        sourceExt: String,
        targetExt: String,
        notes: String
    ): List<ManagedFile> = withContext(Dispatchers.IO) {
        val valid = outputFiles.filter { it.isFile }
        if (valid.isEmpty()) return@withContext emptyList()
        if (valid.size == 1) {
            return@withContext listOf(registerConvertedFile(valid.first(), sourceName, sourceExt, targetExt, notes))
        }
        val root = getPrimaryStorageRoot()
        val hasAllFiles = StoragePermissions.hasAllFilesAccess(context)
        val now = System.currentTimeMillis()
        val entities = ArrayList<CachedFileEntity>(valid.size)
        val paths = ArrayList<String>(valid.size)
        for (rawFile in valid) {
            val normalized = File(normalizeStoragePath(rawFile.absolutePath, root.absolutePath))
            val f = if (normalized.exists()) normalized else rawFile
            runCatching { f.setLastModified(now) }
            entities.add(
                buildEntityFromFile(
                    file = f,
                    root = if (f.absolutePath.startsWith(root.absolutePath)) root else vaultRoot,
                    origin = if (hasAllFiles) FileOrigin.EXTERNAL_STORAGE else FileOrigin.APP_VAULT,
                    isSafe = false,
                    isStarred = false,
                    existingMediaUri = "",
                    overrideSourceTag = "Converted · ${sourceExt.uppercase()}→${targetExt.uppercase()}",
                    overrideLastModified = now
                )
            )
            paths.add(f.absolutePath)
        }
        cachedFileDao.upsertAll(entities)
        runCatching {
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        }
        val first = entities.first()
        conversionHistoryDao.insertRecord(
            ConversionRecordEntity(
                sourceName = sourceName,
                sourceFormat = sourceExt.uppercase(),
                targetFormat = targetExt.uppercase(),
                outputName = "${valid.size} files (${valid.first().name}…)",
                outputUriString = first.uriString,
                outputSizeBytes = valid.sumOf { it.length() },
                timestamp = now,
                notes = notes
            )
        )
        entities.map { it.toDomain() }
    }

    suspend fun exportToPublicDownloads(file: ManagedFile): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (StoragePermissions.hasAllFilesAccess(context)) {
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(downloadsDir, "NANTEZFILES").apply { mkdirs() }
                val destFile = uniqueTargetFile(targetDir, file.name)
                openInputStream(file)?.use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Failed to read source file")
                upsertSingleFileFromPath(destFile)
                "Saved to Download/NANTEZFILES/${destFile.name}"
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, file.mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NANTEZFILES")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create entry in Downloads")
                resolver.openOutputStream(destUri)?.use { out ->
                    openInputStream(file)?.use { input -> input.copyTo(out) }
                        ?: error("Failed to read source file")
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(destUri, values, null, null)
                "Saved to Downloads/NANTEZFILES/${file.name}"
            } else {
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(downloads, "NANTEZFILES").apply { mkdirs() }
                val destFile = uniqueTargetFile(targetDir, file.name)
                openInputStream(file)?.use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Failed to read source file")
                "Saved to ${destFile.absolutePath}"
            }
        }
    }

    fun openInputStream(file: ManagedFile): InputStream? {
        FileUtils.resolveExistingLocalFile(file)?.let { disk ->
            runCatching { return disk.inputStream() }
        }
        if (file.uriString.startsWith("content://")) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(file.uriString))?.let { return it }
            }
        }
        if (file.mediaContentUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(file.mediaContentUri))?.let { return it }
            }
        }
        return null
    }

    fun resolveLocalTempCopy(file: ManagedFile): File {
        FileUtils.resolveExistingLocalFile(file)?.let { disk ->
            if (runCatching { disk.inputStream().close(); true }.getOrDefault(false)) {
                return disk
            }
        }
        val cacheDir = File(context.cacheDir, "converter_tmp").apply { mkdirs() }
        val cleanName = file.name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_").take(120)
        val safeName = "${file.id.hashCode()}_$cleanName"
        val temp = File(cacheDir, safeName)
        val buf = ByteArray(64 * 1024)
        try {
            val stream = openInputStream(file) ?: error("Unable to open ${file.name}")
            stream.buffered(buf.size).use { input ->
                temp.outputStream().buffered(buf.size).use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            return temp
        } catch (t: Throwable) {
            runCatching { if (temp.exists()) temp.delete() }
            throw t
        }
    }

    fun uniqueTargetFile(directory: File, desiredName: String): File {
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = FileUtils.getExtension(desiredName)
        var candidate = File(directory, desiredName)
        var counter = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_($counter).$ext" else "${base}_($counter)"
            candidate = File(directory, nextName)
            counter++
        }
        return candidate
    }

    // --- MediaStore Scanner (Images, Videos, Audio, Downloads & Files) ---
    private suspend fun scanMediaStoreCollection(
        collectionUri: Uri,
        fixedCategory: FileCategory?,
        hasAllFiles: Boolean,
        primaryRootPath: String,
        starredIds: Set<String>,
        pinnedIds: Set<String>,
        seenDiskPaths: MutableSet<String>,
        seenMediaUris: MutableSet<String>,
        onEntity: suspend (CachedFileEntity) -> Unit,
        onProgress: (Float) -> Unit = {}
    ) {
        val fullProjection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
        }.toTypedArray()

        val minimalProjection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )

        val selection: String? = null
        val cursor = try {
            context.contentResolver.query(
                collectionUri,
                fullProjection,
                selection,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )
        } catch (_: SecurityException) {
            return
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            runCatching {
                context.contentResolver.query(collectionUri, minimalProjection, null, null, null)
            }.getOrNull()
        } ?: return

        try {
            cursor.use { c ->
                val idCol = c.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val dataCol = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val mimeCol = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                } else -1
                val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                } else -1

                val rowCount = c.count.coerceAtLeast(1)
                var scannedInCollection = 0
                while (c.moveToNext()) {
                    scannedInCollection++
                    if (scannedInCollection % 60 == 0) {
                        onProgress((scannedInCollection.toFloat() / rowCount.toFloat()).coerceIn(0f, 1f))
                    }
                    if (scannedInCollection % 500 == 0) yield()
                    if (idCol < 0 || nameCol < 0) continue
                    val rowId = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: continue
                    if (name.isBlank()) continue
                    if (pendingCol >= 0 && c.getInt(pendingCol) == 1) continue
                    if (trashedCol >= 0 && c.getInt(trashedCol) == 1) continue

                    val dataPath = if (dataCol >= 0) c.getString(dataCol) ?: "" else ""
                    if (dataPath.isNotBlank() && isIgnoredSystemPath(dataPath)) continue

                    // Fast deduplication BEFORE any File() allocations or disk stat syscalls
                    val contentUriStr = ContentUris.withAppendedId(collectionUri, rowId).toString()
                    if (!seenMediaUris.add(contentUriStr)) continue
                    val normalizedPath = if (dataPath.isNotBlank()) normalizeStoragePath(dataPath, primaryRootPath) else ""
                    if (normalizedPath.isNotBlank() && !seenDiskPaths.add(normalizedPath)) continue

                    val rawSize = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                    val modSec = if (modCol >= 0) c.getLong(modCol) else 0L
                    val rawMime = if (mimeCol >= 0) c.getString(mimeCol) else null

                    // Only stat disk when MediaStore lacks size or MIME type (avoids 10k+ redundant stat() syscalls)
                    if ((rawSize <= 0L || rawMime.isNullOrBlank()) && normalizedPath.isNotBlank()) {
                        val fileOnDisk = File(normalizedPath)
                        if (fileOnDisk.isDirectory) continue
                        if (hasAllFiles && !fileOnDisk.exists()) continue
                    }

                    val size = when {
                        rawSize > 0L -> rawSize
                        else -> reloadActualSizeBytes(
                            filePath = normalizedPath.ifBlank { null },
                            contentUriStr = contentUriStr
                        )
                    }
                    if (isZeroByteFile(size)) continue

                    val mime = rawMime ?: FileUtils.inferMimeType(name)
                    val canonicalId = normalizedPath.ifBlank { contentUriStr }
                    val ext = FileUtils.getExtension(name)
                    val parentName = if (normalizedPath.isNotBlank()) {
                        normalizedPath.substringBeforeLast('/', "").substringAfterLast('/', "")
                    } else ""
                    val resolvedCategory = fixedCategory ?: FileUtils.classifyCategory(ext, mime, parentName)
                    val starred = starredIds.contains(canonicalId) ||
                        (dataPath.isNotBlank() && starredIds.contains(dataPath)) ||
                        starredIds.contains(contentUriStr)
                    val pinned = pinnedIds.contains(canonicalId) ||
                        (dataPath.isNotBlank() && pinnedIds.contains(dataPath)) ||
                        pinnedIds.contains(contentUriStr)
                    val lastModMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis()

                    val entity = buildMediaStoreEntity(
                        id = canonicalId,
                        name = name,
                        dataPath = normalizedPath.ifBlank { dataPath },
                        contentUriStr = contentUriStr,
                        mimeType = mime,
                        sizeBytes = size,
                        lastModified = lastModMs,
                        category = resolvedCategory,
                        isStarred = starred,
                        isPinned = pinned,
                        hasAllFiles = hasAllFiles,
                        primaryRootPath = primaryRootPath
                    )
                    onEntity(entity)
                }
                onProgress(1f)
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
        }
    }

    private fun buildMediaStoreEntity(
        id: String,
        name: String,
        dataPath: String,
        contentUriStr: String,
        mimeType: String,
        sizeBytes: Long,
        lastModified: Long,
        category: FileCategory,
        isStarred: Boolean,
        isPinned: Boolean = false,
        hasAllFiles: Boolean = StoragePermissions.hasAllFilesAccess(context),
        primaryRootPath: String = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
    ): CachedFileEntity {
        val ext = FileUtils.getExtension(name)
        val normalizedDataPath = if (dataPath.isNotBlank()) normalizeStoragePath(dataPath, primaryRootPath) else ""
        val parent = if (normalizedDataPath.isNotBlank()) {
            normalizedDataPath.substringBeforeLast('/', "").substringAfterLast('/', category.label)
        } else {
            category.label
        }
        val rel = if (normalizedDataPath.startsWith("$primaryRootPath/")) {
            normalizedDataPath.removePrefix("$primaryRootPath/")
        } else {
            "$parent/$name"
        }
        val inDownloads = normalizedDataPath.contains("/Download/", ignoreCase = true)
        val playableUri = if (hasAllFiles && normalizedDataPath.isNotBlank()) {
            Uri.fromFile(File(normalizedDataPath)).toString()
        } else {
            contentUriStr
        }

        return CachedFileEntity(
            id = id,
            name = name,
            extension = ext,
            mimeType = FileUtils.inferMimeType(name, mimeType),
            sizeBytes = sizeBytes,
            lastModified = lastModified,
            uriString = playableUri,
            mediaContentUri = contentUriStr,
            parentFolder = parent,
            relativePath = rel,
            categoryName = category.name,
            originName = FileOrigin.MEDIA_STORE.name,
            isInDownloads = inDownloads,
            isStarred = isStarred,
            isPinned = isPinned,
            isInSafeFolder = false,
            sourceTag = parent
        )
    }

    // --- Direct File API Traversal (All device folders, Documents, Downloads, Media & Archives) ---
    private suspend fun traverseExternalDirectory(
        dir: File,
        root: File,
        primaryRootPath: String,
        starredIds: Set<String>,
        pinnedIds: Set<String>,
        seenDiskPaths: MutableSet<String>,
        visitedDirs: MutableSet<String>,
        onEntity: suspend (CachedFileEntity) -> Unit,
        depth: Int = 0,
        onRootProgress: (Float) -> Unit = {}
    ) {
        if (depth > 32) return
        val dirPath = dir.absolutePath
        if (isIgnoredSystemPath(dirPath)) return
        val normalizedDir = normalizeStoragePath(dirPath, primaryRootPath)
        if (!visitedDirs.add(normalizedDir)) return

        val rootPrefix = root.absolutePath.trimEnd('/') + "/"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val dirPathObj = dir.toPath()
            if (runCatching { java.nio.file.Files.isSymbolicLink(dirPathObj) }.getOrDefault(false)) return
            val dirEntries = runCatching {
                java.nio.file.Files.newDirectoryStream(dirPathObj).use { stream ->
                    stream.toList()
                }
            }.getOrNull() ?: return

            val ordered = if (depth == 0) {
                dirEntries.sortedBy { path -> folderScanPriorityName(path.fileName?.toString().orEmpty()) }
            } else {
                dirEntries
            }

            val rootTotal = if (depth == 0) ordered.size.coerceAtLeast(1) else 1
            var stepCounter = 0
            for (childPath in ordered) {
                if (depth == 0) {
                    onRootProgress((stepCounter.toFloat() / rootTotal.toFloat()).coerceIn(0f, 1f))
                }
                if (++stepCounter % 350 == 0) yield()
                val childAbs = childPath.toString()
                if (isIgnoredSystemPath(childAbs)) continue
                val normalized = normalizeStoragePath(childAbs, primaryRootPath)
                if (seenDiskPaths.contains(normalized)) continue
                val attrs = runCatching {
                    java.nio.file.Files.readAttributes(
                        childPath,
                        java.nio.file.attribute.BasicFileAttributes::class.java,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS
                    )
                }.getOrNull() ?: continue

                if (attrs.isSymbolicLink) continue
                if (attrs.isDirectory) {
                    traverseExternalDirectory(
                        dir = childPath.toFile(),
                        root = root,
                        primaryRootPath = primaryRootPath,
                        starredIds = starredIds,
                        pinnedIds = pinnedIds,
                        seenDiskPaths = seenDiskPaths,
                        visitedDirs = visitedDirs,
                        onEntity = onEntity,
                        depth = depth + 1
                    )
                } else if (attrs.isRegularFile) {
                    val rawSize = attrs.size()
                    val fileSize = if (rawSize > 0L) rawSize else runCatching { childPath.toFile().length() }.getOrDefault(0L)
                    if (isZeroByteFile(fileSize)) continue
                    if (!seenDiskPaths.add(normalized)) continue
                    val fileName = childPath.fileName?.toString() ?: continue
                    val parentName = dir.name.ifBlank { "Internal" }
                    val rel = if (childAbs.startsWith(rootPrefix)) {
                        childAbs.removePrefix(rootPrefix)
                    } else {
                        fileName
                    }
                    val ext = FileUtils.getExtension(fileName)
                    val mime = FileUtils.inferMimeType(fileName)
                    val inDownloads = childAbs.contains("/Download/", ignoreCase = true) ||
                        parentName.equals("Download", ignoreCase = true) ||
                        parentName.equals("Downloads", ignoreCase = true)
                    val category = FileUtils.classifyCategory(ext, mime, parentName)
                    val starred = starredIds.contains(childAbs) || starredIds.contains(normalized)
                    val pinned = pinnedIds.contains(childAbs) || pinnedIds.contains(normalized)
                    onEntity(
                        CachedFileEntity(
                            id = childAbs,
                            name = fileName,
                            extension = ext,
                            mimeType = mime,
                            sizeBytes = fileSize,
                            lastModified = attrs.lastModifiedTime().toMillis(),
                            uriString = Uri.fromFile(childPath.toFile()).toString(),
                            mediaContentUri = "",
                            parentFolder = parentName,
                            relativePath = rel,
                            categoryName = category.name,
                            originName = FileOrigin.EXTERNAL_STORAGE.name,
                            isInDownloads = inDownloads,
                            isStarred = starred,
                            isPinned = pinned,
                            isInSafeFolder = false,
                            sourceTag = parentName
                        )
                    )
                }
            }
            return
        }

        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return
        val rawChildren = runCatching { dir.listFiles() }.getOrNull() ?: return
        val children = if (depth == 0) {
            rawChildren.sortedBy { child -> folderScanPriority(child) }
        } else {
            rawChildren.asList()
        }

        var stepCounter = 0
        for (child in children) {
            if (++stepCounter % 250 == 0) yield()
            val childAbs = child.absolutePath
            if (isIgnoredSystemPath(childAbs)) continue
            val isDir = runCatching { child.isDirectory }.getOrDefault(false)
            if (isDir) {
                traverseExternalDirectory(
                    dir = child,
                    root = root,
                    primaryRootPath = primaryRootPath,
                    starredIds = starredIds,
                    pinnedIds = pinnedIds,
                    seenDiskPaths = seenDiskPaths,
                    visitedDirs = visitedDirs,
                    onEntity = onEntity,
                    depth = depth + 1
                )
            } else {
                val normalized = normalizeStoragePath(childAbs, primaryRootPath)
                if (!seenDiskPaths.add(normalized)) continue
                val entity = runCatching {
                    if (!child.isFile || !child.canRead() || isZeroByteFile(child.length())) return@runCatching null
                    buildEntityFromFile(
                        file = child,
                        root = root,
                        origin = FileOrigin.EXTERNAL_STORAGE,
                        isSafe = false,
                        isStarred = starredIds.contains(childAbs) || starredIds.contains(normalized),
                        isPinned = pinnedIds.contains(childAbs) || pinnedIds.contains(normalized),
                        existingMediaUri = ""
                    )
                }.getOrNull()
                if (entity != null) {
                    onEntity(entity)
                }
            }
        }
    }

    private suspend fun traverseAppVaultDirectory(
        dir: File,
        root: File,
        origin: FileOrigin,
        isSafe: Boolean,
        primaryRootPath: String,
        starredIds: Set<String>,
        pinnedIds: Set<String>,
        seenDiskPaths: MutableSet<String>,
        visitedDirs: MutableSet<String>,
        onEntity: suspend (CachedFileEntity) -> Unit,
        depth: Int = 0
    ) {
        if (depth > 32 || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
        if (isIgnoredSystemPath(dir.absolutePath)) return

        val dirCanon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (!visitedDirs.add(dirCanon)) return

        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            val isDir = runCatching { child.isDirectory }.getOrDefault(false)
            if (isDir) {
                traverseAppVaultDirectory(
                    dir = child,
                    root = root,
                    origin = origin,
                    isSafe = isSafe,
                    primaryRootPath = primaryRootPath,
                    starredIds = starredIds,
                    pinnedIds = pinnedIds,
                    seenDiskPaths = seenDiskPaths,
                    visitedDirs = visitedDirs,
                    onEntity = onEntity,
                    depth = depth + 1
                )
            } else {
                val entity = runCatching {
                    if (!child.isFile || !child.canRead() || isZeroByteFile(child.length()) || isIgnoredSystemPath(child.absolutePath)) {
                        return@runCatching null
                    }
                    val normalized = normalizeStoragePath(child.absolutePath, primaryRootPath)
                    if (!seenDiskPaths.add(normalized)) {
                        return@runCatching null
                    }
                    buildEntityFromFile(
                        file = child,
                        root = root,
                        origin = origin,
                        isSafe = isSafe,
                        isStarred = starredIds.contains(child.absolutePath) || starredIds.contains(normalized),
                        isPinned = pinnedIds.contains(child.absolutePath) || pinnedIds.contains(normalized),
                        existingMediaUri = ""
                    )
                }.getOrNull()
                if (entity != null) {
                    onEntity(entity)
                }
            }
        }
    }

    private fun folderScanPriority(file: File): Int {
        if (!file.isDirectory) return 0
        return folderScanPriorityName(file.name)
    }

    private fun folderScanPriorityName(rawName: String): Int {
        val name = rawName.lowercase()
        return when {
            name in PRIORITY_ROOT_FOLDERS -> 1
            name.startsWith(".") -> 4
            name in DEFERRED_HEAVY_FOLDERS -> 5
            else -> 2
        }
    }

    private fun buildEntityFromFile(
        file: File,
        root: File,
        origin: FileOrigin,
        isSafe: Boolean,
        isStarred: Boolean,
        existingMediaUri: String,
        isPinned: Boolean = false,
        overrideSourceTag: String? = null,
        overrideLastModified: Long? = null
    ): CachedFileEntity {
        val ext = FileUtils.getExtension(file.name)
        val mime = FileUtils.inferMimeType(file.name)
        val parentName = if (isSafe) "Safe folder" else (file.parentFile?.name ?: "Internal")
        val rel = if (isSafe) {
            "Safe folder/${file.name}"
        } else {
            runCatching { file.relativeTo(root).path }.getOrDefault(file.name)
        }
        val inDownloads = !isSafe && (
            file.absolutePath.contains("/Download/", ignoreCase = true) ||
                parentName.equals("Download", ignoreCase = true) ||
                parentName.equals("Downloads", ignoreCase = true)
            )
        val category = FileUtils.classifyCategory(ext, mime, parentName)
        val diskMod = file.lastModified()
        val finalMod = overrideLastModified?.let { maxOf(diskMod, it) } ?: diskMod

        val normalizedId = normalizeStoragePath(file.absolutePath, root.absolutePath)
        return CachedFileEntity(
            id = normalizedId,
            name = file.name,
            extension = ext,
            mimeType = mime,
            sizeBytes = file.length(),
            lastModified = finalMod,
            uriString = Uri.fromFile(file).toString(),
            mediaContentUri = existingMediaUri,
            parentFolder = parentName,
            relativePath = rel,
            categoryName = category.name,
            originName = origin.name,
            isInDownloads = inDownloads,
            isStarred = isStarred,
            isPinned = isPinned,
            isInSafeFolder = isSafe,
            sourceTag = overrideSourceTag ?: parentName
        )
    }

    private fun CachedFileEntity.toDomain(): ManagedFile = ManagedFile(
        id = id,
        name = name,
        extension = extension,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModified = lastModified,
        uriString = uriString,
        mediaContentUri = mediaContentUri,
        parentFolder = parentFolder,
        relativePath = relativePath,
        category = runCatching { FileCategory.valueOf(categoryName) }.getOrDefault(FileCategory.DOCUMENTS),
        origin = runCatching { FileOrigin.valueOf(originName) }.getOrDefault(FileOrigin.EXTERNAL_STORAGE),
        isInDownloads = isInDownloads,
        isStarred = isStarred,
        isPinned = isPinned,
        isInSafeFolder = isInSafeFolder,
        sourceTag = sourceTag
    )

    companion object {
        const val TRASH_TTL_MS = 48L * 60L * 60L * 1000L
        const val AUTO_RESCAN_INTERVAL_MS = 60L * 60L * 1000L
        private const val FIRST_SCAN_BATCH_SIZE = 150
        private const val SCAN_BATCH_SIZE = 2500
        private const val SQL_BATCH_SIZE = 500
        private const val SUPPRESSION_TTL_MS = 15_000L

        fun isZeroByteFile(sizeBytes: Long): Boolean = sizeBytes <= 0L

        fun shouldAutoScanOnLaunch(
            nonSafeCount: Int,
            hasInitialScan: Boolean,
            lastScanTimeMs: Long,
            nowMs: Long = System.currentTimeMillis()
        ): Boolean {
            // Once files have been imported once and cached locally, keep them loaded
            // immediately across app restarts; only auto-scan if empty/never scanned,
            // otherwise let manual refresh (or explicit 1-hour expiry checks) update.
            return nonSafeCount <= 0 || !hasInitialScan
        }

        private val PRIORITY_ROOT_FOLDERS = setOf(
            "download", "downloads", "documents", "pictures", "dcim",
            "movies", "music", "recordings", "nantezfiles"
        )

        private val DEFERRED_HEAVY_FOLDERS = setOf(
            "linux", "ubuntu", "debian", "kali", "alpine", "rootfs", "appprojects", "android"
        )

        fun normalizeStoragePath(path: String, primaryRootPath: String): String {
            val cleanRoot = primaryRootPath.trimEnd('/')
            return when {
                path == "/sdcard" -> cleanRoot
                path.startsWith("/sdcard/") -> "$cleanRoot/${path.removePrefix("/sdcard/")}"
                else -> path
            }
        }

        fun isIgnoredSystemPath(path: String): Boolean {
            val clean = if (path.indexOf('\\') >= 0) path.replace('\\', '/') else path
            return clean.contains("/android/data", ignoreCase = true) ||
                clean.contains("/android/obb", ignoreCase = true) ||
                clean.contains("/.thumbnails", ignoreCase = true) ||
                clean.contains("/.trash", ignoreCase = true) ||
                clean.contains("/.\$trash\$", ignoreCase = true) ||
                clean.contains("/nantez_trash", ignoreCase = true) ||
                clean.contains("/nantez_safe", ignoreCase = true) ||
                clean.contains("/safe_vault", ignoreCase = true) ||
                clean.contains("/.android_secure", ignoreCase = true) ||
                clean.contains("/lost+found", ignoreCase = true) ||
                clean.contains("/.git/", ignoreCase = true) ||
                clean.endsWith("/.git", ignoreCase = true) ||
                clean.contains("/node_modules/", ignoreCase = true) ||
                clean.endsWith("/node_modules", ignoreCase = true) ||
                clean.contains("/.gradle/", ignoreCase = true) ||
                clean.endsWith("/.gradle", ignoreCase = true) ||
                clean.contains("/__pycache__/", ignoreCase = true) ||
                clean.endsWith("/__pycache__", ignoreCase = true) ||
                clean.contains("/.cache/", ignoreCase = true) ||
                clean.endsWith("/.cache", ignoreCase = true) ||
                clean.contains("/linux/proc", ignoreCase = true) ||
                clean.contains("/linux/sys", ignoreCase = true) ||
                clean.contains("/linux/dev", ignoreCase = true) ||
                clean.contains("/rootfs/proc", ignoreCase = true) ||
                clean.contains("/rootfs/sys", ignoreCase = true) ||
                clean.contains("/rootfs/dev", ignoreCase = true)
        }
    }
}
