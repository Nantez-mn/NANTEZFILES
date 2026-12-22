package com.example.inspector

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

enum class AppRiskLevel(val label: String) {
    SAFE("Low Risk"),
    MODERATE("Caution"),
    HIGH("High Risk")
}

data class SuspiciousSignal(
    val title: String,
    val detail: String,
    val severity: Int // 1 = info, 2 = warn, 3 = critical
)

data class InstalledAppEntry(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val sourceDir: String,
    val apkSizeBytes: Long,
    val installTimeMs: Long,
    val updateTimeMs: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val isPrivilegedOrExt: Boolean,
    val isEnabled: Boolean,
    val hasLauncherIcon: Boolean,
    val isHiddenApp: Boolean,
    val isDebuggable: Boolean,
    val targetSdk: Int,
    val minSdk: Int,
    val uid: Int,
    val installerPackage: String,
    val requestedPermissions: List<String>,
    val riskScore: Int,
    val riskLevel: AppRiskLevel,
    val riskFlags: List<SuspiciousSignal>
)

data class ApkFileReport(
    val filePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val sha256: String,
    val minSdk: Int,
    val targetSdk: Int,
    val isDebuggable: Boolean,
    val dexCount: Int,
    val nativeLibs: List<String>,
    val suspiciousEntries: List<String>,
    val permissions: List<String>,
    val dangerousPermissions: List<String>,
    val riskScore: Int,
    val riskLevel: AppRiskLevel,
    val signals: List<SuspiciousSignal>,
    val totalZipEntries: Int,
    val sampleEntries: List<String>,
    val parseError: String? = null
)

data class SystemFsEntry(
    val fullPath: String,
    val name: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val sizeBytes: Long,
    val permissions: String,
    val ownerGroup: String,
    val lastModifiedMs: Long,
    val isApk: Boolean,
    val isReadableDirect: Boolean,
    val isHidden: Boolean,
    val isSystemExtArea: Boolean
)

data class RootStatus(
    val suBinaryPath: String?,
    val isRootAvailable: Boolean,
    val isRootGranted: Boolean,
    val detail: String
)

data class SystemListResult(
    val path: String,
    val entries: List<SystemFsEntry>,
    val usedRoot: Boolean,
    val accessDenied: Boolean,
    val message: String? = null
)

object AppInspectorEngine {

    private val iconCache = LruCache<String, Bitmap>(64)

    private val dangerousPermissionMap = mapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to "Overlay over other apps",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Accessibility control (screen/touch reading)",
        "android.permission.BIND_DEVICE_ADMIN" to "Device administrator (hard to uninstall)",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Can install other APKs silently/prompted",
        "android.permission.READ_SMS" to "Reads SMS messages / OTP codes",
        "android.permission.RECEIVE_SMS" to "Intercepts incoming SMS",
        "android.permission.SEND_SMS" to "Sends SMS (premium rate risk)",
        "android.permission.READ_CALL_LOG" to "Reads call history",
        "android.permission.PROCESS_OUTGOING_CALLS" to "Intercepts outgoing calls",
        "android.permission.RECORD_AUDIO" to "Records microphone audio",
        "android.permission.CAMERA" to "Accesses camera",
        "android.permission.ACCESS_FINE_LOCATION" to "Tracks precise GPS location",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "Tracks location in background",
        "android.permission.READ_CONTACTS" to "Reads contacts list",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "Full device file access",
        "android.permission.RECEIVE_BOOT_COMPLETED" to "Auto-starts on device boot",
        "android.permission.QUERY_ALL_PACKAGES" to "Enumerates all installed apps",
        "android.permission.REQUEST_DELETE_PACKAGES" to "Can request uninstalling apps",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to "Reads all notifications",
        "android.permission.WRITE_SETTINGS" to "Modifies system settings",
        "android.permission.WRITE_SECURE_SETTINGS" to "Modifies secure system settings",
        "android.permission.INSTALL_PACKAGES" to "Silent package install (privileged)"
    )

    private val highRiskPermissions = setOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.SEND_SMS",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.INSTALL_PACKAGES",
        "android.permission.WRITE_SECURE_SETTINGS"
    )

    private val knownRootPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
        "/vendor/bin/su",
        "/product/bin/su"
    )

    val quickPartitionRoots = listOf(
        "/",
        "/system",
        "/system_ext",
        "/system/priv-app",
        "/system/app",
        "/vendor",
        "/product",
        "/apex",
        "/etc",
        "/data/app",
        "/data/data",
        "/data/local/tmp"
    )

    suspend fun detectRootStatus(): RootStatus = withContext(Dispatchers.IO) {
        val suPath = knownRootPaths.firstOrNull { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        } ?: findSuInPath()

        if (suPath == null) {
            return@withContext RootStatus(
                suBinaryPath = null,
                isRootAvailable = false,
                isRootGranted = false,
                detail = "Device not rooted · browsing OS-readable system & ext partitions"
            )
        }

        val idOut = runSuCommand(suPath, "id", timeoutMs = 4500L)
        val granted = idOut != null && idOut.contains("uid=0")
        RootStatus(
            suBinaryPath = suPath,
            isRootAvailable = true,
            isRootGranted = granted,
            detail = if (granted) {
                "Root granted ($suPath) · full /system, /system_ext & /data inspection"
            } else {
                "su found at $suPath · root permission denied or not granted yet"
            }
        )
    }

    private fun findSuInPath(): String? = runCatching {
        val proc = ProcessBuilder("which", "su").redirectErrorStream(true).start()
        val line = proc.inputStream.bufferedReader().use { it.readLine()?.trim() }
        proc.waitFor()
        line?.takeIf { it.startsWith("/") && File(it).exists() }
    }.getOrNull()

    private fun shellSingleQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    private fun runSuCommand(suBinary: String, command: String, timeoutMs: Long = 8000L): String? {
        return runCatching {
            val proc = ProcessBuilder(suBinary, "-c", command)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (reader.ready()) {
                    val line = reader.readLine() ?: break
                    sb.append(line).append('\n')
                } else {
                    if (isProcessFinished(proc)) {
                        while (true) {
                            val line = reader.readLine() ?: break
                            sb.append(line).append('\n')
                        }
                        break
                    }
                    Thread.sleep(20)
                }
            }
            if (!isProcessFinished(proc)) proc.destroy()
            sb.toString().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun isProcessFinished(proc: Process): Boolean = try {
        proc.exitValue()
        true
    } catch (_: IllegalThreadStateException) {
        false
    }

    suspend fun loadInstalledApps(context: Context): List<InstalledAppEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val launcherPackages = runCatching {
                val flags = PackageManager.MATCH_ALL
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(
                        launcherIntent,
                        PackageManager.ResolveInfoFlags.of(flags.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(launcherIntent, flags)
                }
                resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
            }.getOrDefault(emptySet())

            val packages: List<PackageInfo> = runCatching {
                val flagBits = PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flagBits.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(flagBits)
                }
            }.getOrDefault(emptyList())

            packages.mapNotNull { pi ->
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val pkg = pi.packageName ?: return@mapNotNull null
                val label = runCatching { pm.getApplicationLabel(ai)?.toString() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: pkg
                val sourceDir = ai.sourceDir ?: ai.publicSourceDir.orEmpty()
                val apkSize = if (sourceDir.isNotBlank()) {
                    runCatching { File(sourceDir).length() }.getOrDefault(0L)
                } else 0L
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                val isPrivilegedOrExt = sourceDir.startsWith("/system_ext/") ||
                    sourceDir.startsWith("/system/priv-app/") ||
                    sourceDir.startsWith("/vendor/priv-app/") ||
                    sourceDir.startsWith("/product/priv-app/") ||
                    sourceDir.startsWith("/apex/")
                val hasLauncher = pkg in launcherPackages
                val isEnabled = ai.enabled
                val isHidden = !hasLauncher || !isEnabled ||
                    sourceDir.contains("/.") ||
                    label.trim().isEmpty() ||
                    label == pkg
                val perms = pi.requestedPermissions?.toList().orEmpty()
                val installer = getInstallerPackage(pm, pkg)
                val (score, signals) = computePackageRisk(
                    isSystem = isSystem,
                    isUpdatedSystem = isUpdatedSystem,
                    isPrivilegedOrExt = isPrivilegedOrExt,
                    hasLauncher = hasLauncher,
                    isEnabled = isEnabled,
                    isDebuggable = isDebuggable,
                    installer = installer,
                    sourceDir = sourceDir,
                    targetSdk = ai.targetSdkVersion,
                    permissions = perms
                )
                val level = when {
                    score >= 60 -> AppRiskLevel.HIGH
                    score >= 28 -> AppRiskLevel.MODERATE
                    else -> AppRiskLevel.SAFE
                }
                val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pi.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pi.versionCode.toLong()
                }
                val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0

                InstalledAppEntry(
                    packageName = pkg,
                    appName = label,
                    versionName = pi.versionName ?: "?",
                    versionCode = vCode,
                    sourceDir = sourceDir,
                    apkSizeBytes = apkSize,
                    installTimeMs = pi.firstInstallTime,
                    updateTimeMs = pi.lastUpdateTime,
                    isSystemApp = isSystem,
                    isUpdatedSystemApp = isUpdatedSystem,
                    isPrivilegedOrExt = isPrivilegedOrExt,
                    isEnabled = isEnabled,
                    hasLauncherIcon = hasLauncher,
                    isHiddenApp = isHidden,
                    isDebuggable = isDebuggable,
                    targetSdk = ai.targetSdkVersion,
                    minSdk = minSdk,
                    uid = ai.uid,
                    installerPackage = installer,
                    requestedPermissions = perms,
                    riskScore = score,
                    riskLevel = level,
                    riskFlags = signals
                )
            }.sortedWith(compareByDescending<InstalledAppEntry> { it.riskScore }.thenBy { it.appName.lowercase(Locale.ROOT) })
        }

    private fun getInstallerPackage(pm: PackageManager, packageName: String): String {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName).orEmpty()
            }
        }.getOrDefault("")
    }

    private fun computePackageRisk(
        isSystem: Boolean,
        isUpdatedSystem: Boolean,
        isPrivilegedOrExt: Boolean,
        hasLauncher: Boolean,
        isEnabled: Boolean,
        isDebuggable: Boolean,
        installer: String,
        sourceDir: String,
        targetSdk: Int,
        permissions: List<String>
    ): Pair<Int, List<SuspiciousSignal>> {
        var score = 0
        val signals = mutableListOf<SuspiciousSignal>()

        if (!isSystem && !hasLauncher) {
            score += 34
            signals += SuspiciousSignal(
                "No Launcher Icon (Stealth)",
                "User-installed app hides itself from the app drawer.",
                3
            )
        }
        if (!isEnabled && !isSystem) {
            score += 12
            signals += SuspiciousSignal(
                "Disabled User App",
                "Package is disabled but still resides on device.",
                2
            )
        }
        if (isDebuggable && !isSystem) {
            score += 22
            signals += SuspiciousSignal(
                "Debuggable Build",
                "Shipped with debug flag enabled; unusual for release apps.",
                2
            )
        }
        if (!isSystem && installer.isBlank()) {
            score += 14
            signals += SuspiciousSignal(
                "Unknown Installer / Sideloaded",
                "No app store installer metadata recorded.",
                2
            )
        } else if (installer.contains("packageinstaller", ignoreCase = true) ||
            installer.contains("files", ignoreCase = true) ||
            installer.contains("documentsui", ignoreCase = true)
        ) {
            score += 8
            signals += SuspiciousSignal(
                "Installed via APK",
                "Sideloaded through $installer.",
                1
            )
        }
        if (isSystem && isPrivilegedOrExt && isUpdatedSystem) {
            score += 10
            signals += SuspiciousSignal(
                "Updated System/Ext App",
                "Lives in privileged system area and received an overlay update.",
                1
            )
        }
        if (targetSdk in 1..27 && !isSystem) {
            score += 16
            signals += SuspiciousSignal(
                "Outdated Target SDK ($targetSdk)",
                "Targets older Android APIs to bypass modern permission limits.",
                2
            )
        }
        if (sourceDir.contains("/.") || sourceDir.contains("/tmp/")) {
            score += 25
            signals += SuspiciousSignal(
                "Hidden / Temp Path",
                "APK located inside hidden or temporary directory.",
                3
            )
        }

        val permSet = permissions.toSet()
        val criticalMatched = permSet.intersect(highRiskPermissions)
        if ("android.permission.BIND_ACCESSIBILITY_SERVICE" in permSet) {
            score += 28
            signals += SuspiciousSignal("Accessibility Service", "Can read screen content & automate taps.", 3)
        }
        if ("android.permission.BIND_DEVICE_ADMIN" in permSet) {
            score += 26
            signals += SuspiciousSignal("Device Admin", "Can lock device or block uninstallation.", 3)
        }
        if ("android.permission.READ_SMS" in permSet || "android.permission.RECEIVE_SMS" in permSet) {
            score += 22
            signals += SuspiciousSignal("SMS Access", "Can read/intercept OTP & text messages.", 3)
        }
        if ("android.permission.SYSTEM_ALERT_WINDOW" in permSet) {
            score += 16
            signals += SuspiciousSignal("Draw Over Apps", "Can show fake overlays over banking/login apps.", 2)
        }
        if ("android.permission.REQUEST_INSTALL_PACKAGES" in permSet) {
            score += 14
            signals += SuspiciousSignal("Install APKs", "Can trigger installation of additional APKs.", 2)
        }
        if ("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in permSet) {
            score += 16
            signals += SuspiciousSignal("Notification Listener", "Can read incoming messages & OTP alerts.", 2)
        }
        if ("android.permission.RECEIVE_BOOT_COMPLETED" in permSet && !hasLauncher && !isSystem) {
            score += 18
            signals += SuspiciousSignal("Silent Boot Persistence", "Auto-starts at boot without a launcher icon.", 3)
        }
        if (criticalMatched.size >= 4 && !isSystem) {
            score += 14
            signals += SuspiciousSignal(
                "Permission Cluster (${criticalMatched.size} high-risk)",
                "Combines multiple sensitive capabilities typical of stalkerware/droppers.",
                3
            )
        }
        return score.coerceIn(0, 100) to signals
    }

    suspend fun inspectApkFile(context: Context, apkPath: String): ApkFileReport =
        withContext(Dispatchers.IO) {
            val file = File(apkPath)
            if (!file.exists() || !file.canRead()) {
                return@withContext ApkFileReport(
                    filePath = apkPath,
                    fileName = file.name.ifBlank { apkPath.substringAfterLast('/') },
                    fileSizeBytes = 0L,
                    lastModifiedMs = 0L,
                    packageName = "",
                    appName = file.name,
                    versionName = "?",
                    sha256 = "",
                    minSdk = 0,
                    targetSdk = 0,
                    isDebuggable = false,
                    dexCount = 0,
                    nativeLibs = emptyList(),
                    suspiciousEntries = emptyList(),
                    permissions = emptyList(),
                    dangerousPermissions = emptyList(),
                    riskScore = 0,
                    riskLevel = AppRiskLevel.SAFE,
                    signals = emptyList(),
                    totalZipEntries = 0,
                    sampleEntries = emptyList(),
                    parseError = "File cannot be read directly (protected path or missing). Root access may be needed for /data or protected system APKs."
                )
            }

            val pm = context.packageManager
            val archiveInfo = runCatching {
                val flags = PackageManager.GET_PERMISSIONS
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkPath, flags)
                }
            }.getOrNull()

            val ai = archiveInfo?.applicationInfo
            if (ai != null) {
                ai.sourceDir = apkPath
                ai.publicSourceDir = apkPath
            }
            val label = if (ai != null) {
                runCatching { pm.getApplicationLabel(ai)?.toString() }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            } else file.nameWithoutExtension

            val permissions = archiveInfo?.requestedPermissions?.toList().orEmpty()
            val dangerous = permissions.filter { it in dangerousPermissionMap }
            val isDebuggable = ((ai?.flags ?: 0) and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val targetSdk = ai?.targetSdkVersion ?: 0
            val minSdk = if (ai != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0

            var dexCount = 0
            var totalEntries = 0
            val nativeLibs = mutableListOf<String>()
            val suspiciousEntries = mutableListOf<String>()
            val sampleEntries = mutableListOf<String>()
            var parseErr: String? = null

            runCatching {
                ZipFile(file).use { zip ->
                    val en = zip.entries()
                    while (en.hasMoreElements()) {
                        val entry = en.nextElement()
                        val name = entry.name
                        totalEntries++
                        if (sampleEntries.size < 40) sampleEntries.add(name)
                        val lower = name.lowercase(Locale.ROOT)
                        if (lower.endsWith(".dex")) dexCount++
                        if (lower.startsWith("lib/") && lower.endsWith(".so") && nativeLibs.size < 30) {
                            nativeLibs.add(name)
                        }
                        if (lower.startsWith("assets/") && (
                                lower.endsWith(".apk") ||
                                    lower.endsWith(".dex") ||
                                    lower.endsWith(".jar") ||
                                    lower.endsWith(".sh") ||
                                    lower.endsWith(".elf") ||
                                    lower.contains("payload") ||
                                    lower.contains("stub")
                                )
                        ) {
                            suspiciousEntries.add(name)
                        }
                        if (lower.contains("..") || name.startsWith("/")) {
                            suspiciousEntries.add("Path traversal entry: $name")
                        }
                    }
                }
            }.onFailure {
                parseErr = it.message ?: "Archive could not be parsed as APK/ZIP"
            }

            val sha256 = computeSha256(file)
            val (baseScore, baseSignals) = computePackageRisk(
                isSystem = apkPath.startsWith("/system") || apkPath.startsWith("/vendor") || apkPath.startsWith("/product"),
                isUpdatedSystem = false,
                isPrivilegedOrExt = apkPath.startsWith("/system_ext") || apkPath.contains("/priv-app/"),
                hasLauncher = true,
                isEnabled = true,
                isDebuggable = isDebuggable,
                installer = "",
                sourceDir = apkPath,
                targetSdk = targetSdk,
                permissions = permissions
            )
            var score = baseScore
            val signals = baseSignals.toMutableList()
            if (suspiciousEntries.isNotEmpty()) {
                score += 36
                signals += SuspiciousSignal(
                    "Hidden Dropper Payload (${suspiciousEntries.size})",
                    "Contains embedded APK/DEX/JAR/shell payload inside assets: ${suspiciousEntries.first()}",
                    3
                )
            }
            if (dexCount > 6) {
                score += 10
                signals += SuspiciousSignal(
                    "Multi-DEX ($dexCount files)",
                    "Heavy multidex footprint (inspect embedded DEX files for packers).",
                    1
                )
            }
            val finalScore = score.coerceIn(0, 100)
            val level = when {
                finalScore >= 60 -> AppRiskLevel.HIGH
                finalScore >= 28 -> AppRiskLevel.MODERATE
                else -> AppRiskLevel.SAFE
            }

            ApkFileReport(
                filePath = apkPath,
                fileName = file.name,
                fileSizeBytes = file.length(),
                lastModifiedMs = file.lastModified(),
                packageName = archiveInfo?.packageName ?: "(unparsed)",
                appName = label,
                versionName = archiveInfo?.versionName ?: "?",
                sha256 = sha256,
                minSdk = minSdk,
                targetSdk = targetSdk,
                isDebuggable = isDebuggable,
                dexCount = dexCount,
                nativeLibs = nativeLibs,
                suspiciousEntries = suspiciousEntries,
                permissions = permissions,
                dangerousPermissions = dangerous,
                riskScore = finalScore,
                riskLevel = level,
                signals = signals.sortedByDescending { it.severity },
                totalZipEntries = totalEntries,
                sampleEntries = sampleEntries,
                parseError = parseErr
            )
        }

    private fun computeSha256(file: File): String = runCatching {
        if (file.length() > 160L * 1024L * 1024L) return "Skipped (>160 MB)"
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("Unavailable")

    suspend fun listSystemDirectory(path: String, rootStatus: RootStatus): SystemListResult =
        withContext(Dispatchers.IO) {
            val cleanPath = path.trim().ifBlank { "/" }.let {
                if (it.length > 1 && it.endsWith("/")) it.trimEnd('/') else it
            }

            // 1. Try direct Java File listing first (fast & works on unrooted devices for readable dirs)
            val dir = File(cleanPath)
            val directFiles = runCatching { dir.listFiles() }.getOrNull()
            if (directFiles != null && directFiles.isNotEmpty()) {
                val entries = directFiles.map { f ->
                    val name = f.name
                    val isDir = f.isDirectory
                    val isSymlink = runCatching { f.canonicalPath != f.absolutePath }.getOrDefault(false)
                    SystemFsEntry(
                        fullPath = f.absolutePath,
                        name = name,
                        isDirectory = isDir,
                        isSymlink = isSymlink,
                        sizeBytes = if (isDir) 0L else runCatching { f.length() }.getOrDefault(0L),
                        permissions = buildSimplePermString(f),
                        ownerGroup = if (cleanPath.startsWith("/system") || cleanPath.startsWith("/vendor")) "root:root" else "system",
                        lastModifiedMs = runCatching { f.lastModified() }.getOrDefault(0L),
                        isApk = !isDir && isApkLikeName(name),
                        isReadableDirect = f.canRead(),
                        isHidden = name.startsWith("."),
                        isSystemExtArea = isSystemExtPath(f.absolutePath)
                    )
                }.sortedWith(compareByDescending<SystemFsEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })

                return@withContext SystemListResult(
                    path = cleanPath,
                    entries = entries,
                    usedRoot = false,
                    accessDenied = false
                )
            }

            // 2. If direct listing failed/empty and root is granted, run safe quoted ls -la via su
            if (rootStatus.isRootGranted && rootStatus.suBinaryPath != null) {
                val quoted = shellSingleQuote(cleanPath)
                val out = runSuCommand(rootStatus.suBinaryPath, "ls -la $quoted 2>&1")
                if (out != null && !out.contains("Permission denied") && !out.contains("No such file")) {
                    val parsed = parseLsOutput(cleanPath, out)
                    return@withContext SystemListResult(
                        path = cleanPath,
                        entries = parsed,
                        usedRoot = true,
                        accessDenied = false
                    )
                }
            }

            val exists = runCatching { dir.exists() }.getOrDefault(false)
            val denied = !dir.canRead() || (directFiles == null)
            SystemListResult(
                path = cleanPath,
                entries = emptyList(),
                usedRoot = false,
                accessDenied = denied || !exists,
                message = when {
                    !exists && !rootStatus.isRootGranted ->
                        "Path not visible without root ($cleanPath). Grant root access (Magisk/KernelSU) to browse protected mounts."
                    denied && !rootStatus.isRootGranted ->
                        "Access blocked by Android SELinux/permissions. Installed apps & APKs can still be inspected in the Installed/Hidden tabs."
                    else -> "Directory is empty."
                }
            )
        }

    private fun parseLsOutput(parentPath: String, output: String): List<SystemFsEntry> {
        val result = mutableListOf<SystemFsEntry>()
        val base = if (parentPath == "/") "" else parentPath
        val lineRegex = Regex("""^([dlcbps\-][rwxstST\-]{9}[.+@]?)\s+\d*\s*(\S+)\s+(\S+)\s+(\d+)?\s*(.*)$""")
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("total ")) return@forEach
            val match = lineRegex.find(line) ?: return@forEach
            val perms = match.groupValues[1]
            val owner = match.groupValues[2]
            val group = match.groupValues[3]
            val size = match.groupValues[4].toLongOrNull() ?: 0L
            val rest = match.groupValues[5].trim()
            // Extract name after date/time (YYYY-MM-DD HH:MM or Mon DD HH:MM)
            val afterDate = rest
                .replace(Regex("""^\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}(?::\d{2})?\s+"""), "")
                .replace(Regex("""^[A-Z][a-z]{2}\s+\d{1,2}\s+[\d:]+\s+"""), "")
                .trim()
            val name = afterDate.substringBefore(" -> ").trim()
            if (name.isEmpty() || name == "." || name == "..") return@forEach
            val isDir = perms.startsWith("d")
            val isLink = perms.startsWith("l")
            val fullPath = "$base/$name"
            result += SystemFsEntry(
                fullPath = fullPath,
                name = name,
                isDirectory = isDir,
                isSymlink = isLink,
                sizeBytes = if (isDir) 0L else size,
                permissions = perms,
                ownerGroup = "$owner:$group",
                lastModifiedMs = 0L,
                isApk = !isDir && isApkLikeName(name),
                isReadableDirect = File(fullPath).canRead(),
                isHidden = name.startsWith("."),
                isSystemExtArea = isSystemExtPath(fullPath)
            )
        }
        return result.sortedWith(compareByDescending<SystemFsEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    suspend fun readSystemTextPreview(
        path: String,
        rootStatus: RootStatus,
        maxChars: Int = 24_000
    ): String = withContext(Dispatchers.IO) {
        val file = File(path)
        if (file.canRead() && file.isFile) {
            return@withContext runCatching {
                file.inputStream().bufferedReader().use { r ->
                    val buf = CharArray(maxChars)
                    val read = r.read(buf)
                    if (read <= 0) "(empty file)" else String(buf, 0, read)
                }
            }.getOrElse { "Unable to read: ${it.message}" }
        }
        if (rootStatus.isRootGranted && rootStatus.suBinaryPath != null) {
            val out = runSuCommand(rootStatus.suBinaryPath, "head -c $maxChars ${shellSingleQuote(path)} 2>&1")
            if (out != null) return@withContext out
        }
        "Protected system file — cannot read without root access."
    }

    fun getAppIconBitmap(context: Context, packageName: String): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bmp = drawableToBitmap(drawable, 96)
            if (bmp != null) iconCache.put(packageName, bmp)
            bmp
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable, targetPx: Int): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, targetPx, targetPx, true)
        }
        val bmp = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    fun openAppSettings(context: Context, packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun launchUninstall(context: Context, packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.fromParts("package", packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun describePermission(permission: String): String =
        dangerousPermissionMap[permission] ?: permission.substringAfterLast('.')

    fun isDangerousPermission(permission: String): Boolean =
        permission in dangerousPermissionMap

    fun isHighRiskPermission(permission: String): Boolean =
        permission in highRiskPermissions

    private fun isApkLikeName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".aab")
    }

    private fun isSystemExtPath(path: String): Boolean =
        path.startsWith("/system_ext") || path.startsWith("/system/priv-app") ||
            path.startsWith("/vendor") || path.startsWith("/product") || path.startsWith("/apex")

    private fun buildSimplePermString(file: File): String {
        val type = if (file.isDirectory) "d" else "-"
        val r = if (file.canRead()) "r" else "-"
        val w = if (file.canWrite()) "w" else "-"
        val x = if (file.canExecute()) "x" else "-"
        return "$type$r$w$x------"
    }
}
