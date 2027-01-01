package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.media.AudioPlaybackController
import com.example.converter.ConversionCatalog
import com.example.converter.ConversionFormat
import com.example.converter.ConversionOption
import com.example.converter.MediaToolsEngine
import com.example.converter.PdfToDocxMode
import com.example.converter.RingtoneOutcome
import com.example.converter.UniversalConverterEngine
import com.example.converter.VideoAspectCrop
import com.example.data.FileRepository
import com.example.data.StorageWatcher
import com.example.data.local.ConversionRecordEntity
import com.example.data.local.TrashItemEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.VioletFilesDatabase
import com.example.model.AudioPlaylist
import com.example.model.CategorySummary
import com.example.model.FileCategory
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.model.SortOption
import com.example.model.StorageStats
import com.example.ui.theme.AppThemeMode
import com.example.util.FileUtils
import com.example.util.StoragePermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ConversionUiState(
    val isConverting: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val selectedSourceFile: ManagedFile? = null,
    val selectedBatchFiles: List<ManagedFile> = emptyList(),
    val latestOutputs: List<ManagedFile> = emptyList(),
    val lastSummary: String? = null,
    val errorMessage: String? = null
)

data class MediaStudioUiState(
    val isBusy: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val latestOutput: ManagedFile? = null,
    val lastSummary: String? = null,
    val errorMessage: String? = null,
    val needsWriteSettings: Boolean = false
)

data class FilesUiState(
    val files: List<ManagedFile> = emptyList(),
    val recentFiles: List<ManagedFile> = emptyList(),
    val recentAllFiles: List<ManagedFile> = emptyList(),
    val categoryFiles: Map<FileCategory, List<ManagedFile>> = emptyMap(),
    val starredFiles: List<ManagedFile> = emptyList(),
    val safeFiles: List<ManagedFile> = emptyList(),
    val trashItems: List<TrashItemEntity> = emptyList(),
    val playlists: List<AudioPlaylist> = emptyList(),
    val categorySummaries: Map<FileCategory, CategorySummary> = emptyMap(),
    val storageStats: StorageStats = StorageStats(),
    val conversionHistory: List<ConversionRecordEntity> = emptyList(),
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.DATE_DESC,
    val scopeSorts: Map<String, SortOption> = emptyMap(),
    val randomSeed: Long = 0L,
    val selectedIds: Set<String> = emptySet(),
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val customAccentArgb: Int? = null,
    val hasSafePin: Boolean = false,
    val isSafeUnlocked: Boolean = false,
    val isScanning: Boolean = false,
    val scanProgress: Float = 0f,
    val scanStatus: String = "Preparing storage…",
    val hasAllFilesAccess: Boolean = false,
    val lastScanTime: Long = 0L
) {
    fun sortForScope(scopeKey: String): SortOption = scopeSorts[scopeKey] ?: sortOption
}

class FilesViewModel(application: Application) : AndroidViewModel(application) {

    private val db = Room.databaseBuilder(
        application,
        VioletFilesDatabase::class.java,
        "violet_files_db"
    )
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .addMigrations(
            VioletFilesDatabase.MIGRATION_2_3,
            VioletFilesDatabase.MIGRATION_3_4,
            VioletFilesDatabase.MIGRATION_4_5
        )
        .fallbackToDestructiveMigration()
        .build()

    private val prefsRepo = UserPreferencesRepository(application)
    val fileRepository = FileRepository(
        context = application,
        cachedFileDao = db.cachedFileDao(),
        conversionHistoryDao = db.conversionHistoryDao(),
        trashDao = db.trashDao(),
        playlistDao = db.playlistDao(),
        prefsRepository = prefsRepo
    )
    private val converterEngine = UniversalConverterEngine(fileRepository)
    val mediaToolsEngine = MediaToolsEngine(application, fileRepository)
    private val videoEffectsEngine = com.example.converter.VideoEffectsEngine(fileRepository)
    private val storageWatcher = StorageWatcher(application, fileRepository)

    private val uiPrefs = application.getSharedPreferences("nantez_ui_prefs", android.content.Context.MODE_PRIVATE)
    private val _searchQuery = MutableStateFlow("")
    private val defaultGlobalSort: SortOption = runCatching {
        SortOption.valueOf(uiPrefs.getString("sort_option", SortOption.DATE_DESC.name) ?: SortOption.DATE_DESC.name)
    }.getOrDefault(SortOption.DATE_DESC)
    private val _sortOption = MutableStateFlow(defaultGlobalSort)
    private val _scopeSorts = MutableStateFlow(loadPersistedScopeSorts(defaultGlobalSort))
    private val _randomSeed = MutableStateFlow(
        uiPrefs.getLong("random_seed", 0L).takeIf { it != 0L } ?: System.currentTimeMillis()
    )
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _customAccentArgb = MutableStateFlow<Int?>(
        if (uiPrefs.getBoolean("has_custom_accent", false)) {
            uiPrefs.getInt("custom_accent_argb", 0xFF7C4DFF.toInt())
        } else {
            null
        }
    )
    private val _isSafeUnlocked = MutableStateFlow(false)
    private val _isScanning = MutableStateFlow(false)
    private val _hasAllFilesAccess = MutableStateFlow(StoragePermissions.hasAllFilesAccess(application))
    private var lastMediaAccess = StoragePermissions.hasMediaAccess(application)
    private var lastScannedWithAllFiles = uiPrefs.getBoolean(
        "last_scanned_all_files",
        StoragePermissions.hasAllFilesAccess(application)
    )
    private var lastScannedWithMediaAccess = uiPrefs.getBoolean(
        "last_scanned_media_access",
        StoragePermissions.hasMediaAccess(application)
    )

    private fun loadPersistedScopeSorts(fallback: SortOption): Map<String, SortOption> {
        val result = LinkedHashMap<String, SortOption>()
        for (key in KNOWN_SORT_SCOPES) {
            val raw = uiPrefs.getString("sort_scope_$key", null)
            val resolved = if (raw != null) {
                runCatching { SortOption.valueOf(raw) }.getOrDefault(fallback)
            } else {
                fallback
            }
            result[key] = resolved
        }
        return result
    }

    private val _conversionState = MutableStateFlow(ConversionUiState())
    val conversionState: StateFlow<ConversionUiState> = _conversionState.asStateFlow()

    private val _mediaStudioState = MutableStateFlow(MediaStudioUiState())
    val mediaStudioState: StateFlow<MediaStudioUiState> = _mediaStudioState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private data class LibrarySnapshot(
        val sortedRegular: List<ManagedFile> = emptyList(),
        val recentFiles: List<ManagedFile> = emptyList(),
        val recentAllSorted: List<ManagedFile> = emptyList(),
        val categoryFiles: Map<FileCategory, List<ManagedFile>> = emptyMap(),
        val sortedStarred: List<ManagedFile> = emptyList(),
        val sortedSafe: List<ManagedFile> = emptyList(),
        val categorySummaries: Map<FileCategory, CategorySummary> = emptyMap(),
        val storageStats: StorageStats = StorageStats()
    )

    private val librarySnapshotFlow = combine(
        fileRepository.allFilesFlow,
        _scopeSorts,
        _randomSeed
    ) { all, scopeSorts, randomSeed ->
        val regular = ArrayList<ManagedFile>(all.size)
        val safe = ArrayList<ManagedFile>()
        val starred = ArrayList<ManagedFile>()

        val categories = FileCategory.entries
        val catCounts = IntArray(categories.size)
        val catBytes = LongArray(categories.size)
        val catBuckets = Array(categories.size) { ArrayList<ManagedFile>() }
        var totalIndexed = 0L

        val seenIds = HashSet<String>(all.size * 2 + 4)
        for (file in all) {
            if (file.sizeBytes <= 0L) continue
            if (!seenIds.add(file.id)) continue
            if (file.isInSafeFolder) {
                safe.add(file)
            } else {
                regular.add(file)
                totalIndexed += file.sizeBytes
                if (file.isStarred) starred.add(file)

                val catOrd = file.category.ordinal
                catCounts[catOrd]++
                catBytes[catOrd] += file.sizeBytes
                catBuckets[catOrd].add(file)
                if (file.isInDownloads && file.category != FileCategory.DOWNLOADS) {
                    val dlOrd = FileCategory.DOWNLOADS.ordinal
                    catCounts[dlOrd]++
                    catBytes[dlOrd] += file.sizeBytes
                    catBuckets[dlOrd].add(file)
                }
            }
        }

        val summaries = LinkedHashMap<FileCategory, CategorySummary>(categories.size)
        val sortedCategories = LinkedHashMap<FileCategory, List<ManagedFile>>(categories.size)
        val homeSort = scopeSorts["HOME"] ?: _sortOption.value
        val recentSort = scopeSorts["RECENT"] ?: homeSort
        val starredSort = scopeSorts["STARRED"] ?: homeSort
        val safeSort = scopeSorts["SAFE"] ?: homeSort

        for (cat in categories) {
            val ord = cat.ordinal
            summaries[cat] = CategorySummary(cat, catCounts[ord], catBytes[ord])
            val catSort = scopeSorts[cat.name] ?: homeSort
            sortedCategories[cat] = sortFiles(catBuckets[ord], catSort, randomSeed)
        }

        val sortedRegular = sortFiles(regular, homeSort, randomSeed)
        val recentAllSorted = if (recentSort == homeSort) sortedRegular else sortFiles(regular, recentSort, randomSeed)
        val sortedAudio = sortedCategories[FileCategory.AUDIO].orEmpty()
        latestSortedAudioLibrary = sortedAudio
        AudioPlaybackController.hydrateQueueFromLibrary(sortedAudio)

        LibrarySnapshot(
            sortedRegular = sortedRegular,
            recentFiles = regular.take(12),
            recentAllSorted = recentAllSorted,
            categoryFiles = sortedCategories,
            sortedStarred = sortFiles(starred, starredSort, randomSeed),
            sortedSafe = sortFiles(safe, safeSort, randomSeed),
            categorySummaries = summaries,
            storageStats = fileRepository.getStorageStats(totalIndexed)
        )
    }.flowOn(Dispatchers.Default)

    private val filteredRegularFlow = combine(
        librarySnapshotFlow,
        _searchQuery
    ) { snapshot, query ->
        if (query.isBlank()) {
            snapshot.sortedRegular
        } else {
            val q = query.trim().lowercase()
            snapshot.sortedRegular.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.extension.contains(q, ignoreCase = true) ||
                    it.parentFolder.contains(q, ignoreCase = true)
            }
        }
    }.flowOn(Dispatchers.Default)

    private val auxiliaryDataFlow = combine(
        fileRepository.recentConversionsFlow,
        fileRepository.trashItemsFlow,
        fileRepository.playlistsFlow,
        prefsRepo.themeMode,
        prefsRepo.safePinHash,
        prefsRepo.lastScanTime,
        _customAccentArgb
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AuxDataState(
            history = values[0] as List<ConversionRecordEntity>,
            trash = values[1] as List<TrashItemEntity>,
            playlists = values[2] as List<AudioPlaylist>,
            theme = values[3] as AppThemeMode,
            pinHash = values[4] as String?,
            lastScan = values[5] as Long,
            customAccentArgb = values[6] as Int?
        )
    }

    private data class AuxDataState(
        val history: List<ConversionRecordEntity>,
        val trash: List<TrashItemEntity>,
        val playlists: List<AudioPlaylist>,
        val theme: AppThemeMode,
        val pinHash: String?,
        val lastScan: Long,
        val customAccentArgb: Int?
    )

    private data class FlagsUiState(
        val query: String,
        val sort: SortOption,
        val scopeSorts: Map<String, SortOption>,
        val randomSeed: Long,
        val selected: Set<String>,
        val safeUnlocked: Boolean,
        val scanning: Boolean,
        val scanProgress: Float,
        val scanStatus: String,
        val allAccess: Boolean
    )

    private val flagsUiFlow = combine(
        _searchQuery,
        _sortOption,
        _scopeSorts,
        _randomSeed,
        _selectedIds,
        _isSafeUnlocked,
        _isScanning,
        fileRepository.scanProgressFlow,
        fileRepository.scanStatusFlow,
        _hasAllFilesAccess
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        FlagsUiState(
            query = values[0] as String,
            sort = values[1] as SortOption,
            scopeSorts = values[2] as Map<String, SortOption>,
            randomSeed = values[3] as Long,
            selected = values[4] as Set<String>,
            safeUnlocked = values[5] as Boolean,
            scanning = values[6] as Boolean,
            scanProgress = values[7] as Float,
            scanStatus = values[8] as String,
            allAccess = values[9] as Boolean
        )
    }

    val uiState: StateFlow<FilesUiState> = combine(
        librarySnapshotFlow,
        filteredRegularFlow,
        auxiliaryDataFlow,
        flagsUiFlow
    ) { snapshot, filtered, aux, flags ->
        FilesUiState(
            files = filtered,
            recentFiles = snapshot.recentFiles,
            recentAllFiles = snapshot.recentAllSorted,
            categoryFiles = snapshot.categoryFiles,
            starredFiles = snapshot.sortedStarred,
            safeFiles = snapshot.sortedSafe,
            trashItems = aux.trash,
            playlists = aux.playlists,
            categorySummaries = snapshot.categorySummaries,
            storageStats = snapshot.storageStats,
            conversionHistory = aux.history,
            searchQuery = flags.query,
            sortOption = flags.sort,
            scopeSorts = flags.scopeSorts,
            randomSeed = flags.randomSeed,
            selectedIds = flags.selected,
            themeMode = aux.theme,
            customAccentArgb = aux.customAccentArgb,
            hasSafePin = !aux.pinHash.isNullOrEmpty(),
            isSafeUnlocked = flags.safeUnlocked,
            isScanning = flags.scanning,
            scanProgress = flags.scanProgress,
            scanStatus = flags.scanStatus,
            hasAllFilesAccess = flags.allAccess,
            lastScanTime = aux.lastScan
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = FilesUiState(
            sortOption = _sortOption.value,
            scopeSorts = _scopeSorts.value,
            randomSeed = _randomSeed.value,
            customAccentArgb = _customAccentArgb.value,
            hasAllFilesAccess = StoragePermissions.hasAllFilesAccess(application)
        )
    )

    private var lastAutoScanRealtimeMs: Long = 0L
    @Volatile
    private var latestSortedAudioLibrary: List<ManagedFile> = emptyList()

    init {
        AudioPlaybackController.init(getApplication())
        AudioPlaybackController.setAudioLibraryProvider {
            latestSortedAudioLibrary.ifEmpty {
                uiState.value.files.filter { com.example.ui.components.MediaFormats.isAudio(it) }
            }
        }
        AudioPlaybackController.setStarToggleHandler { file ->
            toggleStar(file)
        }
        AudioPlaybackController.setStaleFileHandler { missing ->
            pruneStaleCachedFile(missing)
        }
        viewModelScope.launch(Dispatchers.Default) {
            fileRepository.allFilesFlow.collect { all ->
                val starredIds = all.asSequence()
                    .filter { it.isStarred }
                    .map { it.id }
                    .toHashSet()
                AudioPlaybackController.syncStarredState(starredIds)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val currentVersionCode = runCatching {
                val pInfo = getApplication<Application>().packageManager.getPackageInfo(
                    getApplication<Application>().packageName,
                    0
                )
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) pInfo.longVersionCode
                else @Suppress("DEPRECATION") pInfo.versionCode.toLong()
            }.getOrDefault(1L)
            val savedVersionCode = uiPrefs.getLong("last_app_version_code", -1L)
            if (savedVersionCode != currentVersionCode) {
                uiPrefs.edit().putLong("last_app_version_code", currentVersionCode).apply()
            }

            runCatching { fileRepository.purgeExpiredTrash() }
            storageWatcher.start()

            val nonSafeCount = fileRepository.getNonSafeCount()
            val hasInitial = prefsRepo.hasInitialScan.first() || uiPrefs.getBoolean("has_initial_scan_fast", false)
            val lastScan = maxOf(prefsRepo.lastScanTime.first(), uiPrefs.getLong("last_scan_wall_ms", 0L))
            val hasAnyPerm = StoragePermissions.hasAllFilesAccess(getApplication()) ||
                StoragePermissions.hasMediaAccess(getApplication())
            if (hasAnyPerm && FileRepository.shouldAutoScanOnLaunch(nonSafeCount, hasInitial, lastScan)) {
                lastAutoScanRealtimeMs = android.os.SystemClock.elapsedRealtime()
                performManualScan(silent = true)
            } else if (hasAnyPerm && nonSafeCount > 0) {
                performIncrementalDeltaSync()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        AudioPlaybackController.setAudioLibraryProvider(null)
        AudioPlaybackController.setStarToggleHandler(null)
        AudioPlaybackController.setStaleFileHandler(null)
        storageWatcher.stop()
    }

    fun pruneStaleCachedFile(file: ManagedFile) {
        viewModelScope.launch(Dispatchers.IO) {
            val localExists = FileUtils.resolveExistingLocalFile(file) != null
            if (localExists) return@launch
            val contentUri = file.mediaContentUri.takeIf { it.startsWith("content://") }
                ?: file.uriString.takeIf { it.startsWith("content://") }
            if (contentUri != null) {
                val stillReadable = runCatching {
                    getApplication<Application>().contentResolver
                        .openAssetFileDescriptor(android.net.Uri.parse(contentUri), "r")
                        ?.use { true } ?: false
                }.getOrDefault(false)
                if (stillReadable) return@launch
            }
            fileRepository.deleteStaleCacheEntry(file.id)
        }
    }

    private var pendingRescanAfterActive = false
    private var pendingRescanSilent = true

    fun onResumeCheckPermission() {
        viewModelScope.launch {
            checkPermissionAndRescanIfNeeded(allowAutoScan = true)
            delay(250L)
            checkPermissionAndRescanIfNeeded(allowAutoScan = false)
        }
    }

    private suspend fun checkPermissionAndRescanIfNeeded(allowAutoScan: Boolean) {
        val prevAll = _hasAllFilesAccess.value
        val nowAll = StoragePermissions.hasAllFilesAccess(getApplication())
        val prevMedia = lastMediaAccess
        val nowMedia = StoragePermissions.hasMediaAccess(getApplication())
        _hasAllFilesAccess.value = nowAll
        lastMediaAccess = nowMedia

        val permissionTransitionedGranted = (!prevAll && nowAll) || (!prevMedia && nowMedia)
        if (!allowAutoScan && !permissionTransitionedGranted) return

        val elapsedNow = android.os.SystemClock.elapsedRealtime()
        val cooledDownInMemory = lastAutoScanRealtimeMs == 0L ||
            (elapsedNow - lastAutoScanRealtimeMs) >= FileRepository.AUTO_RESCAN_INTERVAL_MS

        val nonSafeCount = fileRepository.getNonSafeCount()
        val hasInit = prefsRepo.hasInitialScan.first() || uiPrefs.getBoolean("has_initial_scan_fast", false)
        val lastScan = maxOf(prefsRepo.lastScanTime.first(), uiPrefs.getLong("last_scan_wall_ms", 0L))
        val needsInitialImport = (nowAll || nowMedia) &&
            FileRepository.shouldAutoScanOnLaunch(
                nonSafeCount = nonSafeCount,
                hasInitialScan = hasInit,
                lastScanTimeMs = lastScan
            )

        if ((permissionTransitionedGranted && needsInitialImport) || (allowAutoScan && needsInitialImport)) {
            storageWatcher.restartFileObservers()
            lastAutoScanRealtimeMs = elapsedNow
            performManualScan(
                silent = !permissionTransitionedGranted,
                force = permissionTransitionedGranted
            )
        } else if (allowAutoScan && (nowAll || nowMedia) && nonSafeCount > 0) {
            performIncrementalDeltaSync()
        }
    }

    private var lastIncrementalSyncWallMs = uiPrefs.getLong("last_incremental_sync_ms", 0L)

    fun performIncrementalDeltaSync() {
        if (_isScanning.value) return
        val nowMs = System.currentTimeMillis()
        val prevSec = (lastIncrementalSyncWallMs.takeIf { it > 0L } ?: (nowMs - 86_400_000L)) / 1000L
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                fileRepository.syncIncrementalMediaChanges(prevSec)
                lastIncrementalSyncWallMs = nowMs
                uiPrefs.edit().putLong("last_incremental_sync_ms", nowMs).apply()
            }
        }
    }

    /**
     * Fast pull-to-refresh: detects and imports ONLY newly added/modified files since the last
     * sync without rescanning the whole device library. Falls back to a full scan only if empty.
     */
    fun performQuickTabRefresh(silent: Boolean = false) {
        if (_isScanning.value) return
        viewModelScope.launch {
            val nonSafeCount = withContext(Dispatchers.IO) { fileRepository.getNonSafeCount() }
            if (nonSafeCount == 0) {
                performManualScan(silent = silent)
                return@launch
            }
            _isScanning.value = true
            try {
                val nowMs = System.currentTimeMillis()
                val prevSec = (lastIncrementalSyncWallMs.takeIf { it > 0L } ?: (nowMs - 86_400_000L)) / 1000L
                val deltaCount = withContext(Dispatchers.IO) {
                    fileRepository.syncIncrementalMediaChanges(prevSec)
                }
                lastIncrementalSyncWallMs = nowMs
                uiPrefs.edit().putLong("last_incremental_sync_ms", nowMs).apply()
                if (!silent) {
                    _events.emit(
                        if (deltaCount > 0) "Added $deltaCount new/updated file(s)"
                        else "Up to date"
                    )
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _events.emit("Refresh failed: ${t.message ?: t::class.java.simpleName}")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun performManualScan(silent: Boolean = false, force: Boolean = false) {
        if (_isScanning.value) {
            if (force) {
                pendingRescanAfterActive = true
                pendingRescanSilent = pendingRescanSilent && silent
            }
            return
        }
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val scanAll = StoragePermissions.hasAllFilesAccess(getApplication())
                val scanMedia = StoragePermissions.hasMediaAccess(getApplication())
                val count = fileRepository.performBackgroundScan()
                lastScannedWithAllFiles = scanAll
                lastScannedWithMediaAccess = scanMedia
                uiPrefs.edit()
                    .putBoolean("has_initial_scan_fast", true)
                    .putLong("last_scan_wall_ms", System.currentTimeMillis())
                    .putBoolean("last_scanned_all_files", scanAll)
                    .putBoolean("last_scanned_media_access", scanMedia)
                    .apply()
                if (!silent) {
                    _events.emit("Indexed $count file(s)")
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                val reason = t.message?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
                _events.emit("Scan failed: $reason")
            } finally {
                runCatching { storageWatcher.restartFileObservers() }
                _isScanning.value = false
                if (pendingRescanAfterActive) {
                    val nextSilent = pendingRescanSilent
                    pendingRescanAfterActive = false
                    pendingRescanSilent = true
                    performManualScan(silent = nextSilent)
                }
            }
        }
    }

    fun listInternalDirectories(relativePath: String): List<FolderItem> {
        return fileRepository.listInternalDirectories(relativePath)
    }

    suspend fun listInternalDirectoriesAsync(relativePath: String): List<FolderItem> {
        return withContext(Dispatchers.IO) {
            fileRepository.listInternalDirectories(relativePath)
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOption(option: SortOption, scopeKey: String = "HOME") {
        if (option == SortOption.RANDOM) {
            val seed = System.currentTimeMillis()
            _randomSeed.value = seed
            uiPrefs.edit().putLong("random_seed", seed).apply()
        }
        val updatedMap = _scopeSorts.value.toMutableMap().apply {
            put(scopeKey, option)
        }
        _scopeSorts.value = updatedMap
        uiPrefs.edit().putString("sort_scope_$scopeKey", option.name).apply()
        if (scopeKey == "HOME") {
            _sortOption.value = option
            uiPrefs.edit().putString("sort_option", option.name).apply()
            viewModelScope.launch { prefsRepo.setSortOption(option) }
        }
    }

    fun getPersistedGridMode(scopeKey: String, defaultGrid: Boolean): Boolean {
        return uiPrefs.getBoolean("grid_mode_$scopeKey", defaultGrid)
    }

    fun setPersistedGridMode(scopeKey: String, isGrid: Boolean) {
        uiPrefs.edit().putBoolean("grid_mode_$scopeKey", isGrid).apply()
    }

    fun createPlaylist(name: String, initialTrackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            val playlist = fileRepository.createPlaylist(name)
            if (initialTrackIds.isNotEmpty()) {
                fileRepository.addTracksToPlaylist(playlist.id, initialTrackIds)
            }
            _events.emit("Playlist '${playlist.name}' created")
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            fileRepository.renamePlaylist(playlistId, newName)
            _events.emit("Playlist renamed")
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            fileRepository.deletePlaylist(playlistId)
            _events.emit("Playlist deleted")
        }
    }

    fun addTracksToPlaylist(playlistId: String, playlistName: String, fileIds: List<String>) {
        if (fileIds.isEmpty()) return
        viewModelScope.launch {
            fileRepository.addTracksToPlaylist(playlistId, fileIds)
            _events.emit("Added ${fileIds.size} track(s) to $playlistName")
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, fileId: String) {
        viewModelScope.launch {
            fileRepository.removeTrackFromPlaylist(playlistId, fileId)
            _events.emit("Removed from playlist")
        }
    }

    fun toggleSelection(fileId: String) {
        val current = _selectedIds.value
        _selectedIds.value = if (current.contains(fileId)) current - fileId else current + fileId
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun selectAll(files: List<ManagedFile>) {
        _selectedIds.value = files.map { it.id }.toSet()
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setCustomAccentArgb(argb: Int?) {
        _customAccentArgb.value = argb
        if (argb == null) {
            uiPrefs.edit()
                .putBoolean("has_custom_accent", false)
                .remove("custom_accent_argb")
                .apply()
        } else {
            uiPrefs.edit()
                .putBoolean("has_custom_accent", true)
                .putInt("custom_accent_argb", argb)
                .apply()
        }
    }

    fun cycleThemeMode() {
        val next = when (uiState.value.themeMode) {
            AppThemeMode.DARK -> AppThemeMode.LIGHT
            AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
            AppThemeMode.SYSTEM -> AppThemeMode.DARK
        }
        setThemeMode(next)
    }

    /**
     * Soft-deletes file(s) into Trash (48h TTL) and removes ONLY their cached rows.
     * Guaranteed NO full-storage rescan.
     */
    fun deleteFiles(
        files: List<ManagedFile>,
        stopPlaybackIfCurrent: Boolean = true,
        onResult: ((Int) -> Unit)? = null
    ) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val uniqueFiles = files.distinctBy { it.id }
            val deletedIds = uniqueFiles.map { it.id }.toSet()
            if (stopPlaybackIfCurrent) {
                AudioPlaybackController.stopIfDeleted(deletedIds)
            } else {
                AudioPlaybackController.removeDeletedFromQueue(deletedIds)
            }
            com.example.ui.components.evictThumbnailForIds(deletedIds)
            val moved = try {
                fileRepository.moveFilesToTrashWithoutRescan(uniqueFiles)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                0
            }
            _selectedIds.value = _selectedIds.value - deletedIds
            if (moved > 0) {
                _events.emit(if (moved == 1) "Moved to Trash" else "Moved $moved to Trash")
            } else {
                _events.emit("Could not move to Trash")
            }
            onResult?.invoke(moved)
        }
    }

    fun moveFilesToFolder(files: List<ManagedFile>, targetRelativeDir: String) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val movedIds = files.map { it.id }.toSet()
            val res = fileRepository.moveFilesToFolder(files, targetRelativeDir)
            _selectedIds.value = _selectedIds.value - movedIds
            when {
                res.transferredCount > 0 ->
                    _events.emit("Moved to ${res.targetLabel}")
                res.alreadyInTargetCount > 0 && res.failedCount == 0 ->
                    _events.emit("Already in ${res.targetLabel}")
                else ->
                    _events.emit("Could not move to ${res.targetLabel}")
            }
        }
    }

    fun copyFilesToFolder(files: List<ManagedFile>, targetRelativeDir: String) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val ids = files.map { it.id }.toSet()
            val res = fileRepository.copyFilesToFolder(files, targetRelativeDir)
            _selectedIds.value = _selectedIds.value - ids
            if (res.transferredCount > 0) {
                _events.emit("Copied to ${res.targetLabel}")
            } else {
                _events.emit("Could not copy to ${res.targetLabel}")
            }
        }
    }

    fun restoreTrashItems(items: List<TrashItemEntity>) {
        viewModelScope.launch {
            val restored = fileRepository.restoreFromTrash(items)
            if (restored > 0) {
                _events.emit("Restored $restored item(s) from Trash")
            } else {
                _events.emit("Could not restore selected item(s)")
            }
        }
    }

    fun deleteTrashPermanently(items: List<TrashItemEntity>) {
        viewModelScope.launch {
            val count = fileRepository.deleteTrashPermanently(items)
            if (count > 0) {
                _events.emit("Permanently deleted $count item(s)")
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = fileRepository.emptyTrash()
            _events.emit("Emptied Trash ($count item(s) erased)")
        }
    }

    fun saveAdjustedImage(file: ManagedFile, brightness: Float, saturation: Float) {
        viewModelScope.launch {
            mediaToolsEngine.saveAdjustedImage(file, brightness, saturation)
                .onSuccess { outFile ->
                    fileRepository.registerConvertedFile(
                        outputFile = outFile,
                        sourceName = file.name,
                        sourceExt = file.extension,
                        targetExt = "JPG",
                        notes = "Image adjusted (brightness/saturation)"
                    )
                    _events.emit("Saved adjusted copy: ${outFile.name}")
                }
                .onFailure {
                    _events.emit(it.message ?: "Failed to save adjusted image")
                }
        }
    }

    fun runSaveEditedImage(
        file: ManagedFile,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        blurLevel: Int,
        filterPreset: String,
        cropAspectRatio: Float?,
        cropRectNorm: com.example.converter.MediaToolsEngine.CropRectNorm? = null,
        rotationDegrees: Float,
        flipH: Boolean,
        flipV: Boolean,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            mediaToolsEngine.saveEditedImage(
                source = file,
                brightness = brightness,
                contrast = contrast,
                saturation = saturation,
                blurLevel = blurLevel,
                filterPreset = filterPreset,
                cropAspectRatio = cropAspectRatio,
                cropRectNorm = cropRectNorm,
                rotationDegrees = rotationDegrees,
                flipH = flipH,
                flipV = flipV
            ).onSuccess { outFile ->
                fileRepository.registerConvertedFile(
                    outputFile = outFile,
                    sourceName = file.name,
                    sourceExt = file.extension,
                    targetExt = "JPG",
                    notes = "Edited image"
                )
                _events.emit("Saved edited image: ${outFile.name}")
                onDone()
            }.onFailure {
                _events.emit(it.message ?: "Failed to save edits")
                onDone()
            }
        }
    }

    fun runVideoToAudio(
        source: ManagedFile,
        audioFormat: com.example.converter.AudioExportFormat = com.example.converter.AudioExportFormat.M4A,
        audioQuality: com.example.converter.AudioExportQuality = com.example.converter.AudioExportQuality.KBPS_192
    ) {
        launchStudioTask("Extracting ${audioFormat.ext.uppercase()} (${audioQuality.label}) from ${source.name}…") { onProgress ->
            val out = mediaToolsEngine.extractAudioWithOptions(source, audioFormat, audioQuality, onProgress).getOrThrow()
            val registered = fileRepository.registerConvertedFile(
                out,
                source.name,
                source.extension,
                out.extension.uppercase(),
                "Video to Audio (${audioQuality.label})"
            )
            registered to "Extracted audio: ${out.name}"
        }
    }

    fun runAudioTrimAdvanced(
        source: ManagedFile,
        startMs: Long,
        endMs: Long,
        trimMode: com.example.converter.TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        audioQuality: com.example.converter.AudioExportQuality,
        audioFormat: com.example.converter.AudioExportFormat
    ) {
        launchStudioTask("Processing ${source.name} (${audioFormat.ext.uppercase()} · ${audioQuality.label})…") { onProgress ->
            val out = mediaToolsEngine.trimAudioAdvanced(
                source = source,
                startMs = startMs,
                endMs = endMs,
                trimMode = trimMode,
                speed = speed,
                fadeInSec = fadeInSec,
                volumeBoost = volumeBoost,
                audioQuality = audioQuality,
                audioFormat = audioFormat,
                onProgress = onProgress
            ).getOrThrow()
            val registered = fileRepository.registerConvertedFile(
                out,
                source.name,
                source.extension,
                out.extension.uppercase(),
                "${trimMode.label} (${audioQuality.label})"
            )
            registered to "Saved audio: ${out.name}"
        }
    }

    fun runVideoTrimAdvanced(
        source: ManagedFile,
        startMs: Long,
        endMs: Long,
        trimMode: com.example.converter.TrimRegionMode,
        speed: Float,
        crop: VideoAspectCrop,
        videoQuality: com.example.converter.VideoExportQuality,
        videoFormat: com.example.converter.VideoExportFormat
    ) {
        launchStudioTask("Processing ${source.name} (${videoQuality.label} · ${videoFormat.ext.uppercase()})…") { onProgress ->
            val out = mediaToolsEngine.trimVideoAdvanced(
                source = source,
                startMs = startMs,
                endMs = endMs,
                trimMode = trimMode,
                speed = speed,
                crop = crop,
                videoQuality = videoQuality,
                videoFormat = videoFormat,
                onProgress = onProgress
            ).getOrThrow()
            val registered = fileRepository.registerConvertedFile(
                out,
                source.name,
                source.extension,
                out.extension.uppercase(),
                "${trimMode.label} · ${videoQuality.label}"
            )
            registered to "Saved video: ${out.name}"
        }
    }

    fun runMediaTrimOrCrop(
        source: ManagedFile,
        isVideo: Boolean,
        startMs: Long,
        endMs: Long,
        speed: Float,
        crop: VideoAspectCrop
    ) {
        launchStudioTask("Processing ${source.name}…") { onProgress ->
            val out = mediaToolsEngine.trimMedia(source, isVideo, startMs, endMs, speed, crop, onProgress).getOrThrow()
            val ext = if (isVideo) "MP4" else "M4A"
            val registered = fileRepository.registerConvertedFile(out, source.name, source.extension, ext, "Trim & Crop")
            registered to "Saved cut clip: ${out.name}"
        }
    }

    fun runMediaSpeed(source: ManagedFile, isVideo: Boolean, speed: Float) {
        launchStudioTask("Changing speed (${speed}x)…") { onProgress ->
            val out = mediaToolsEngine.changeSpeed(source, isVideo, speed, onProgress).getOrThrow()
            val ext = if (isVideo) "MP4" else "M4A"
            val registered = fileRepository.registerConvertedFile(out, source.name, source.extension, ext, "Speed ${speed}x")
            registered to "Saved ${speed}x output: ${out.name}"
        }
    }

    fun runVideoCompress(source: ManagedFile, qualityPreset: String) {
        launchStudioTask("Compressing ${source.name} ($qualityPreset)…") { onProgress ->
            val out = mediaToolsEngine.compressVideo(source, qualityPreset, onProgress).getOrThrow()
            val registered = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Compressed ($qualityPreset)")
            registered to "Compressed video saved: ${out.name}"
        }
    }

    fun runMediaMerge(sources: List<ManagedFile>, isVideo: Boolean, outputName: String) {
        launchStudioTask("Merging ${sources.size} files…") { onProgress ->
            val out = mediaToolsEngine.mergeMediaFiles(sources, isVideo, outputName, onProgress).getOrThrow()
            val ext = if (isVideo) "MP4" else "M4A"
            val registered = fileRepository.registerConvertedFile(out, "${sources.size} files", ext, ext, "Merged ${sources.size} tracks")
            registered to "Merged output: ${out.name}"
        }
    }

    fun runResizeVideo(source: ManagedFile, maxDimension: Int, bitrate: Int, aspectRatio: Float? = null) {
        launchStudioTask("Resizing ${source.name} to ${maxDimension}p…") { onProgress ->
            val out = videoEffectsEngine.resizeVideo(source, maxDimension, bitrate, aspectRatio, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Resized (${maxDimension}p)")
            reg to "Resized video saved: ${out.name}"
        }
    }

    fun runBlurVideo(source: ManagedFile, strength: com.example.converter.BlurStrength) {
        launchStudioTask("Blurring ${source.name} (${strength.label})…") { onProgress ->
            val out = videoEffectsEngine.blurVideo(source, strength, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Blur (${strength.label})")
            reg to "Blurred video saved: ${out.name}"
        }
    }

    fun runVideoFilter(source: ManagedFile, preset: com.example.converter.VideoFilterPreset) {
        launchStudioTask("Applying ${preset.label} filter…") { onProgress ->
            val out = videoEffectsEngine.applyVideoFilter(source, preset, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Filter (${preset.label})")
            reg to "Filtered video saved: ${out.name}"
        }
    }

    fun runAdjustVideo(source: ManagedFile, brightness: Float, contrast: Float, saturation: Float) {
        launchStudioTask("Adjusting ${source.name}…") { onProgress ->
            val out = videoEffectsEngine.adjustVideo(source, brightness, contrast, saturation, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Video Adjusted")
            reg to "Adjusted video saved: ${out.name}"
        }
    }

    fun runFlipRotateVideo(source: ManagedFile, option: com.example.converter.VideoFlipRotateOption) {
        launchStudioTask("Applying ${option.label}…") { onProgress ->
            val out = videoEffectsEngine.flipOrRotateVideo(source, option, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", option.label)
            reg to "Saved ${option.label}: ${out.name}"
        }
    }

    fun runReverseVideo(source: ManagedFile) {
        launchStudioTask("Reversing ${source.name}…") { onProgress ->
            val out = videoEffectsEngine.reverseVideo(source, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Reversed Video")
            reg to "Reversed video saved: ${out.name}"
        }
    }

    fun runVideoToGif(source: ManagedFile, startMs: Long, maxDurationMs: Long) {
        launchStudioTask("Creating GIF from ${source.name}…") { onProgress ->
            val out = mediaToolsEngine.convertVideoToGif(source, startMs, maxDurationMs, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "GIF", "Video to GIF")
            reg to "GIF saved: ${out.name}"
        }
    }

    fun runVideoToImages(source: ManagedFile, frameCount: Int, atPercent: Float = 0.25f) {
        launchStudioTask("Extracting $frameCount image(s) from ${source.name}…") { onProgress ->
            val outs = videoEffectsEngine.extractImages(source, frameCount, atPercent, onProgress).getOrThrow()
            val registered = outs.map { f ->
                fileRepository.registerConvertedFile(f, source.name, source.extension, "JPG", "Video to Image")
            }
            registered.last() to "Extracted ${registered.size} image(s) to Converted"
        }
    }

    fun runSplitVideo(source: ManagedFile, parts: Int) {
        launchStudioTask("Splitting ${source.name} into $parts parts…") { onProgress ->
            val outs = videoEffectsEngine.splitVideo(source, parts, onProgress).getOrThrow()
            val registered = outs.mapIndexed { idx, f ->
                fileRepository.registerConvertedFile(f, source.name, source.extension, "MP4", "Split part ${idx + 1}/$parts")
            }
            registered.first() to "Split into ${registered.size} clip(s)"
        }
    }

    fun runLoopVideo(source: ManagedFile, repeatCount: Int) {
        launchStudioTask("Looping ${source.name} (${repeatCount}x)…") { onProgress ->
            val out = videoEffectsEngine.loopVideo(source, repeatCount, onProgress).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, source.name, source.extension, "MP4", "Looped ${repeatCount}x")
            reg to "Looped video saved: ${out.name}"
        }
    }

    fun runAddMusicToVideo(
        videoSource: ManagedFile,
        audioSource: ManagedFile,
        audioStartMs: Long = 0L,
        audioEndMs: Long = Long.MAX_VALUE
    ) {
        launchStudioTask("Adding music to ${videoSource.name}…") { onProgress ->
            val out = videoEffectsEngine.addMusicToVideo(
                videoSource = videoSource,
                audioSource = audioSource,
                audioStartMs = audioStartMs,
                audioEndMs = audioEndMs,
                onProgress = onProgress
            ).getOrThrow()
            val reg = fileRepository.registerConvertedFile(out, videoSource.name, videoSource.extension, "MP4", "Added Music")
            reg to "Music added: ${out.name}"
        }
    }

    fun runSetRingtone(
        source: ManagedFile,
        startMs: Long = 0L,
        endMs: Long = Long.MAX_VALUE
    ) {
        viewModelScope.launch {
            _mediaStudioState.value = _mediaStudioState.value.copy(
                isBusy = true,
                progress = 0.5f,
                statusMessage = "Setting ${source.name} as default ringtone…",
                errorMessage = null
            )
            mediaToolsEngine.setAsRingtone(source, startMs, endMs)
                .onSuccess { outcome ->
                    if (outcome == RingtoneOutcome.NEEDS_WRITE_SETTINGS) {
                        _mediaStudioState.value = _mediaStudioState.value.copy(
                            isBusy = false,
                            needsWriteSettings = true,
                            statusMessage = ""
                        )
                    } else {
                        _mediaStudioState.value = _mediaStudioState.value.copy(
                            isBusy = false,
                            progress = 1f,
                            lastSummary = "Default ringtone set to ${source.name}"
                        )
                        _events.emit("Default ringtone updated to ${source.name}")
                    }
                }
                .onFailure { err ->
                    _mediaStudioState.value = _mediaStudioState.value.copy(
                        isBusy = false,
                        errorMessage = err.message ?: "Unable to set ringtone"
                    )
                    _events.emit(err.message ?: "Unable to set ringtone")
                }
        }
    }

    fun dismissWriteSettingsNotice() {
        _mediaStudioState.value = _mediaStudioState.value.copy(needsWriteSettings = false)
    }

    private fun launchStudioTask(
        initialMsg: String,
        block: suspend (onProgress: (Float, String) -> Unit) -> Pair<ManagedFile, String>
    ) {
        viewModelScope.launch {
            _mediaStudioState.value = MediaStudioUiState(
                isBusy = true,
                progress = 0.08f,
                statusMessage = initialMsg
            )
            runCatching {
                block { p, m ->
                    _mediaStudioState.value = _mediaStudioState.value.copy(
                        progress = p,
                        statusMessage = m
                    )
                }
            }.onSuccess { (output, summary) ->
                _mediaStudioState.value = MediaStudioUiState(
                    isBusy = false,
                    progress = 1f,
                    statusMessage = "Done",
                    latestOutput = output,
                    lastSummary = summary
                )
                _events.emit(summary)
            }.onFailure { err ->
                _mediaStudioState.value = MediaStudioUiState(
                    isBusy = false,
                    errorMessage = err.message ?: "Media task failed"
                )
                _events.emit(err.message ?: "Media task failed")
            }
        }
    }

    fun toggleStar(file: ManagedFile) {
        viewModelScope.launch {
            fileRepository.toggleStarred(file)
            _events.emit(if (!file.isStarred) "Added to Starred" else "Removed from Starred")
        }
    }

    fun togglePin(file: ManagedFile) {
        viewModelScope.launch {
            fileRepository.togglePinned(file)
            _events.emit(if (!file.isPinned) "Pinned to top" else "Unpinned")
        }
    }

    fun renameFile(file: ManagedFile, newName: String) {
        viewModelScope.launch {
            fileRepository.renameFile(file, newName)
                .onSuccess { _events.emit("Renamed to ${it.name}") }
                .onFailure { _events.emit(it.message ?: "Rename failed") }
        }
    }

    fun moveToSafeFolder(file: ManagedFile) {
        moveFilesToSafeFolder(listOf(file))
    }

    fun moveFilesToSafeFolder(files: List<ManagedFile>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val uniqueFiles = files.distinctBy { it.id }
            val ids = uniqueFiles.map { it.id }.toSet()
            AudioPlaybackController.stopIfDeleted(ids)
            val (movedCount, lastErr) = fileRepository.moveFilesToSafeFolder(uniqueFiles)
            _selectedIds.value = _selectedIds.value - ids
            when {
                movedCount == 1 -> _events.emit("Moved to Safe Folder")
                movedCount > 1 -> _events.emit("Moved $movedCount files to Safe Folder")
                lastErr != null -> _events.emit(lastErr)
            }
        }
    }

    fun setupSafePinAndMove(pin: String, files: List<ManagedFile>) {
        viewModelScope.launch {
            prefsRepo.setSafePin(pin)
            _isSafeUnlocked.value = true
            val uniqueFiles = files.distinctBy { it.id }
            val ids = uniqueFiles.map { it.id }.toSet()
            AudioPlaybackController.stopIfDeleted(ids)
            val (movedCount, _) = fileRepository.moveFilesToSafeFolder(uniqueFiles)
            _selectedIds.value = _selectedIds.value - ids
            _events.emit(
                when {
                    movedCount == 1 -> "PIN set · Moved to Safe Folder"
                    movedCount > 1 -> "PIN set · Moved $movedCount files to Safe Folder"
                    else -> "Safe Folder PIN created"
                }
            )
        }
    }

    fun removeFromSafeFolder(file: ManagedFile) {
        viewModelScope.launch {
            fileRepository.removeFromSafeFolder(file)
                .onSuccess { _events.emit("Restored ${it.name} out of Private Folders") }
                .onFailure { _events.emit(it.message ?: "Failed to restore file") }
        }
    }

    fun setupSafePin(pin: String) {
        viewModelScope.launch {
            prefsRepo.setSafePin(pin)
            _isSafeUnlocked.value = true
            _events.emit("Private vault PIN created")
        }
    }

    suspend fun unlockSafeFolder(pin: String): Boolean {
        val hash = prefsRepo.safePinHash.first()
        val ok = prefsRepo.verifyPin(pin, hash)
        if (ok) _isSafeUnlocked.value = true
        return ok
    }

    fun lockSafeFolder() {
        _isSafeUnlocked.value = false
    }

    fun createSubfolder(parentRelativePath: String, name: String, onCreated: () -> Unit = {}) {
        viewModelScope.launch {
            fileRepository.createFolder(parentRelativePath, name)
                .onSuccess {
                    storageWatcher.restartFileObservers()
                    onCreated()
                    _events.emit("Folder '${it.name}' created")
                }
                .onFailure { _events.emit(it.message ?: "Failed to create folder") }
        }
    }

    fun exportToDownloads(file: ManagedFile) {
        viewModelScope.launch {
            fileRepository.exportToPublicDownloads(file)
                .onSuccess { _events.emit(it) }
                .onFailure { _events.emit(it.message ?: "Export failed") }
        }
    }

    // --- Converter Actions ---
    fun selectFileForConverter(file: ManagedFile?) {
        _conversionState.value = _conversionState.value.copy(
            selectedSourceFile = file,
            selectedBatchFiles = emptyList(),
            latestOutputs = emptyList(),
            lastSummary = null,
            errorMessage = null
        )
    }

    fun selectBatchForConverter(files: List<ManagedFile>) {
        _conversionState.value = _conversionState.value.copy(
            selectedSourceFile = null,
            selectedBatchFiles = files,
            latestOutputs = emptyList(),
            lastSummary = null,
            errorMessage = null
        )
    }

    fun availableOptionsFor(file: ManagedFile): List<ConversionOption> {
        return ConversionCatalog.availableTargetsFor(file.extension)
    }

    fun runSingleConversion(
        source: ManagedFile,
        target: ConversionFormat,
        pdfToDocxMode: PdfToDocxMode = PdfToDocxMode.SMART_HYBRID,
        imageQuality: Int = 90,
        targetRelativeDir: String? = null,
        onUnzippedRelDir: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _conversionState.value = _conversionState.value.copy(
                isConverting = true,
                progress = 0.05f,
                statusMessage = "Starting conversion…",
                latestOutputs = emptyList(),
                lastSummary = null,
                errorMessage = null
            )

            val customDir: File? = targetRelativeDir?.let { rel ->
                val clean = rel.trim().trim('/')
                    .replace(Regex("^storage/emulated/\\d+/?", RegexOption.IGNORE_CASE), "")
                    .trim('/')
                val root = fileRepository.getPrimaryStorageRoot()
                val candidate = if (clean.isEmpty()) root else File(root, clean)
                val usable = (candidate.exists() || candidate.mkdirs()) && candidate.canWrite()
                if (usable) candidate else fileRepository.convertedDir.apply { mkdirs() }
            }

            val result = converterEngine.convertSingleFile(
                source = source,
                targetFormat = target,
                pdfToDocxMode = pdfToDocxMode,
                imageQuality = imageQuality,
                customOutputDir = customDir
            ) { progress, msg ->
                _conversionState.value = _conversionState.value.copy(
                    progress = progress,
                    statusMessage = msg
                )
            }

            result.onSuccess { conv ->
                val registered = registerAllOutputs(conv.outputFiles, source.name, source.extension, target.ext, conv.summary)
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    progress = 1f,
                    statusMessage = "Completed",
                    latestOutputs = registered,
                    lastSummary = conv.summary
                )
                _events.emit(conv.summary)
                if (target == ConversionFormat.UNZIP && onUnzippedRelDir != null) {
                    val primaryRoot = fileRepository.getPrimaryStorageRoot().absolutePath.trimEnd('/')
                    val firstParent = conv.outputFiles.firstOrNull()?.parentFile?.absolutePath
                        ?: customDir?.absolutePath
                    val relToOpen = when {
                        firstParent != null && firstParent.startsWith("$primaryRoot/") -> firstParent.removePrefix("$primaryRoot/")
                        !targetRelativeDir.isNullOrBlank() -> targetRelativeDir.trim().trim('/')
                        else -> ""
                    }
                    onUnzippedRelDir(relToOpen)
                }
            }.onFailure { err ->
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    progress = 0f,
                    statusMessage = "",
                    errorMessage = err.message ?: "Conversion failed"
                )
                _events.emit(err.message ?: "Conversion failed")
            }
        }
    }

    fun runBatchImagesToPdf(sources: List<ManagedFile>, outputName: String) {
        if (sources.isEmpty()) return
        viewModelScope.launch {
            _conversionState.value = _conversionState.value.copy(
                isConverting = true,
                progress = 0.1f,
                statusMessage = "Combining ${sources.size} images…",
                latestOutputs = emptyList(),
                lastSummary = null,
                errorMessage = null
            )
            converterEngine.convertBatchImagesToPdf(sources, outputName) { p, m ->
                _conversionState.value = _conversionState.value.copy(progress = p, statusMessage = m)
            }.onSuccess { conv ->
                val registered = registerAllOutputs(conv.outputFiles, "${sources.size} images", "IMG", "PDF", conv.summary)
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    progress = 1f,
                    latestOutputs = registered,
                    lastSummary = conv.summary
                )
                _events.emit(conv.summary)
            }.onFailure { err ->
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    errorMessage = err.message ?: "Batch PDF creation failed"
                )
            }
        }
    }

    fun runMergePdfs(sources: List<ManagedFile>, outputName: String) {
        if (sources.size < 2) return
        viewModelScope.launch {
            _conversionState.value = _conversionState.value.copy(
                isConverting = true,
                progress = 0.08f,
                statusMessage = "Merging ${sources.size} PDFs…",
                latestOutputs = emptyList(),
                lastSummary = null,
                errorMessage = null
            )
            converterEngine.mergePdfFiles(sources, outputName) { p, m ->
                _conversionState.value = _conversionState.value.copy(progress = p, statusMessage = m)
            }.onSuccess { conv ->
                val registered = registerAllOutputs(conv.outputFiles, "${sources.size} PDFs", "PDF", "PDF", conv.summary)
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    progress = 1f,
                    latestOutputs = registered,
                    lastSummary = conv.summary
                )
                _events.emit(conv.summary)
            }.onFailure { err ->
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    errorMessage = err.message ?: "PDF merge failed"
                )
            }
        }
    }

    fun runBatchZip(
        sources: List<ManagedFile>,
        outputName: String,
        targetRelativeDir: String? = null
    ) {
        if (sources.isEmpty()) return
        viewModelScope.launch {
            _conversionState.value = _conversionState.value.copy(
                isConverting = true,
                progress = 0.1f,
                statusMessage = "Archiving ${sources.size} files…",
                latestOutputs = emptyList(),
                lastSummary = null,
                errorMessage = null
            )
            val customDir: File? = targetRelativeDir?.let { rel ->
                val clean = rel.trim().trim('/')
                    .replace(Regex("^storage/emulated/\\d+/?", RegexOption.IGNORE_CASE), "")
                    .trim('/')
                val root = fileRepository.getPrimaryStorageRoot()
                val candidate = if (clean.isEmpty()) root else File(root, clean)
                val usable = (candidate.exists() || candidate.mkdirs()) && candidate.canWrite()
                if (usable) candidate else fileRepository.convertedDir.apply { mkdirs() }
            }
            converterEngine.compressBatchToZip(sources, outputName, customDir) { p, m ->
                _conversionState.value = _conversionState.value.copy(progress = p, statusMessage = m)
            }.onSuccess { conv ->
                val registered = registerAllOutputs(conv.outputFiles, "${sources.size} files", "MULTI", "ZIP", conv.summary)
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    progress = 1f,
                    latestOutputs = registered,
                    lastSummary = conv.summary
                )
                _events.emit(conv.summary)
            }.onFailure { err ->
                _conversionState.value = _conversionState.value.copy(
                    isConverting = false,
                    errorMessage = err.message ?: "ZIP creation failed"
                )
            }
        }
    }

    private suspend fun registerAllOutputs(
        files: List<File>,
        sourceName: String,
        sourceExt: String,
        targetExt: String,
        summary: String
    ): List<ManagedFile> {
        return fileRepository.registerConvertedFilesBatch(files, sourceName, sourceExt, targetExt, summary)
    }

    private fun applySort(
        list: List<ManagedFile>,
        option: SortOption,
        randomSeed: Long = 0L
    ): List<ManagedFile> = sortFiles(list, option, randomSeed)

    companion object {
        private val KNOWN_SORT_SCOPES = listOf(
            "HOME", "RECENT", "STARRED", "INTERNAL", "SAFE",
            "IMAGES", "VIDEOS", "AUDIO", "DOCUMENTS", "DOWNLOADS", "ARCHIVES"
        )

        fun sortFiles(
            list: List<ManagedFile>,
            option: SortOption,
            randomSeed: Long = 0L
        ): List<ManagedFile> {
            val baseSorted = when (option) {
                SortOption.DATE_DESC -> list.sortedByDescending { it.lastModified }
                SortOption.DATE_ASC -> list.sortedBy { it.lastModified }
                SortOption.NAME_ASC -> list.sortedBy { it.name.lowercase() }
                SortOption.NAME_DESC -> list.sortedByDescending { it.name.lowercase() }
                SortOption.SIZE_DESC -> list.sortedByDescending { it.sizeBytes }
                SortOption.SIZE_ASC -> list.sortedBy { it.sizeBytes }
                SortOption.TYPE_ASC -> list.sortedWith(compareBy({ it.extension.lowercase() }, { it.name.lowercase() }))
                SortOption.RANDOM -> {
                    val seedInt = (randomSeed xor (randomSeed ushr 32)).toInt()
                    list.sortedBy { file ->
                        var x = file.id.hashCode() xor seedInt
                        x = (x xor (x ushr 16)) * 0x45d9f3b
                        x = (x xor (x ushr 16)) * 0x45d9f3b
                        x xor (x ushr 16)
                    }
                }
            }
            if (baseSorted.none { it.isPinned }) return baseSorted
            val pinned = ArrayList<ManagedFile>()
            val unpinned = ArrayList<ManagedFile>(baseSorted.size)
            for (item in baseSorted) {
                if (item.isPinned) pinned.add(item) else unpinned.add(item)
            }
            pinned.addAll(unpinned)
            return pinned
        }
    }
}
