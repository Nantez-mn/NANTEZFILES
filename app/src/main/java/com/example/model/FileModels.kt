package com.example.model

enum class FileCategory(val label: String) {
    DOWNLOADS("Downloads"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("File Converter")
}

enum class FileOrigin {
    EXTERNAL_STORAGE,
    MEDIA_STORE,
    APP_VAULT,
    SAFE_FOLDER
}

enum class SortOption(val label: String) {
    DATE_DESC("Newest first"),
    DATE_ASC("Oldest first"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first"),
    TYPE_ASC("File type"),
    RANDOM("Random order")
}

data class AudioPlaylist(
    val id: String,
    val name: String,
    val createdAt: Long,
    val trackIds: List<String>
)

data class ManagedFile(
    val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val uriString: String,
    val mediaContentUri: String = "",
    val parentFolder: String,
    val relativePath: String,
    val category: FileCategory,
    val origin: FileOrigin,
    val isInDownloads: Boolean = false,
    val isStarred: Boolean = false,
    val isPinned: Boolean = false,
    val isInSafeFolder: Boolean = false,
    val sourceTag: String = "Local"
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val indexedBytes: Long = 0L
)

data class CategorySummary(
    val category: FileCategory,
    val count: Int,
    val totalBytes: Long
)

data class FolderItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val childCount: Int
)
