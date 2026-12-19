package com.antigravity.foldercopy.data

/**
 * Defines how a folder endpoint is accessed on Android:
 * - [SAF_URI]: Selected via Android Storage Access Framework (Android Files, Samsung My Files, Material Files, etc.).
 * - [DIRECT_PATH]: Accessed via standard POSIX filesystem path (local storage or OS-mounted NFS share).
 */
enum class StorageMode(val label: String, val badge: String) {
  SAF_URI("System Folder Picker (SAF)", "SAF"),
  DIRECT_PATH("Direct Mount / File Path", "PATH"),
}

/**
 * Represents a local or remote (mounted NFS) folder endpoint.
 */
data class FolderEndpoint(
  val mode: StorageMode,
  val pathOrUri: String,
  val displayName: String,
) {
  /**
   * Extracts a clean subfolder name for this source folder so that multiple source folders
   * copied to a single destination each get their own subfolder (e.g. Destination/Camera/...).
   */
  fun resolveSubfolderName(): String {
    val raw = displayName
      .substringAfterLast('/')
      .substringAfterLast(':')
      .substringAfterLast('(')
      .replace(")", "")
      .trim()
      .ifEmpty {
        pathOrUri.trimEnd('/').substringAfterLast('/').substringAfterLast(':')
      }
    val sanitized = raw.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").trim()
    return sanitized.ifEmpty { "SourceFolder" }
  }
}

/**
 * Policy for handling files that already exist inside the destination subfolder.
 */
enum class ConflictPolicy(val title: String, val description: String) {
  SKIP_IF_IDENTICAL(
    title = "Skip if identical (Recommended)",
    description = "Skips files with matching size & timestamp; copies new or modified files"
  ),
  SKIP_EXISTING(
    title = "Always skip existing",
    description = "Only copies files that do not exist on the destination yet"
  ),
  OVERWRITE_ALWAYS(
    title = "Always overwrite",
    description = "Replaces every existing file on the destination unconditionally"
  ),
  KEEP_BOTH(
    title = "Keep both (Auto-rename)",
    description = "Keeps existing file and saves new copy as 'name (1).ext' when different"
  ),
}

/**
 * A saved transfer profile bundling multiple source folders, excluded folders,
 * and a single destination folder (where each source gets its own subfolder).
 */
data class SyncProfile(
  val id: String,
  val name: String,
  val sources: List<FolderEndpoint>,
  val excludedFolders: List<String> = emptyList(),
  val destination: FolderEndpoint,
  val conflictPolicy: ConflictPolicy = ConflictPolicy.SKIP_IF_IDENTICAL,
  val includeSubfolders: Boolean = true,
  val skipHiddenFiles: Boolean = true,
  val createDestinationSubfolder: Boolean = false,
  val wifiOnly: Boolean = true,
  val allowedWifiSsids: String = "",
  val threadCount: Int = 4,
  val lastSyncTimestamp: Long? = null,
  val lastSyncSummary: String? = null,
)

/**
 * Supported recurring schedule types for automated background transfers.
 */
enum class ScheduleFrequency(val label: String) {
  EVERY_X_HOURS("Every X Hours"),
  DAILY_AT_TIME("Daily at Specific Time"),
  WEEKLY_ON_DAYS("Weekly on Selected Days"),
}

/**
 * Represents a recurring schedule that can run one or multiple [SyncProfile] bundles.
 */
data class SyncSchedule(
  val id: String,
  val name: String,
  val enabled: Boolean = true,
  val profileIds: List<String>,
  val frequency: ScheduleFrequency = ScheduleFrequency.DAILY_AT_TIME,
  val intervalHours: Int = 6,
  val hourOfDay: Int = 2,
  val minuteOfHour: Int = 0,
  val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7), // 1=Mon .. 7=Sun
  val wifiOnly: Boolean = true,
  val requireCharging: Boolean = false,
  val requireBatteryNotLow: Boolean = true,
  val lastRunTimestamp: Long? = null,
  val lastRunResult: String? = null,
)

/**
 * UI theme preference. Defaults to [DARK] for an easy-on-the-eyes appearance.
 */
enum class ThemeMode(val label: String) {
  DARK("Dark Theme (Default - Easier on eyes)"),
  LIGHT("Light Theme"),
  SYSTEM("Follow System Theme"),
}

/**
 * Supported spoken UI languages selectable in Settings (plus automatic system language detection).
 */
enum class AppLanguage(val code: String, val nativeName: String, val englishName: String, val isRtl: Boolean = false) {
  SYSTEM("system", "Follow System Language", "System Default"),
  EN("en", "English", "English"),
  ES("es", "Español", "Spanish"),
  DE("de", "Deutsch", "German"),
  FR("fr", "Français", "French"),
  PT("pt", "Português", "Portuguese"),
  IT("it", "Italiano", "Italian"),
  NL("nl", "Nederlands", "Dutch"),
  PL("pl", "Polski", "Polish"),
  JA("ja", "日本語", "Japanese"),
  KO("ko", "한국어", "Korean"),
  ZH_CN("zh-CN", "简体中文", "Simplified Chinese"),
  ZH_TW("zh-TW", "繁體中文", "Traditional Chinese"),
  RU("ru", "Русский", "Russian"),
  UK("uk", "Українська", "Ukrainian"),
  AR("ar", "العربية", "Arabic", isRtl = true),
  HI("hi", "हिन्दी", "Hindi"),
}

/**
 * Hardware capability helper that queries the Android device's actual CPU core/thread count
 * at runtime and lists every available thread count (1 .. maxAvailableThreads) for that device.
 */
object DeviceCapabilities {
  val maxAvailableThreads: Int
    get() = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

  val defaultRecommendedThreads: Int
    get() = (maxAvailableThreads / 2).coerceAtLeast(1)

  /**
   * Lists every available thread count (1, 2, 3, ... maxAvailableThreads) on the current Android device.
   */
  val availableThreadOptions: List<Int>
    get() = (1..maxAvailableThreads).toList()
}

/**
 * Official project donation addresses displayed in the Settings tab.
 */
object DonationConfig {
  const val VENMO_HANDLE = "@Naters-V"
  const val CASHAPP_TAG = "\$Naters906"
  const val MONERO_ADDRESS = "82zBLj68CdAizAbjpdm3s75yUZWXcoYwNcPQCyk46RhkK9XeKaZP36u3YdQasxSuqSZ15grnSSAby4NNFauGTXz12aXip7K"
}

/**
 * Global application settings including theme, language, performance optimizations, and debug logging.
 */
data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val language: AppLanguage = AppLanguage.SYSTEM,
  val defaultWifiOnly: Boolean = true,
  val defaultAllowedSsids: String = "",
  val defaultThreadCount: Int = DeviceCapabilities.defaultRecommendedThreads,
  val bufferSizeKb: Int = 256,
  val autoTuneTransfers: Boolean = true,
  val debugLoggingEnabled: Boolean = false,
  val logRetentionDays: Int = 1,
  val showTaskNotifications: Boolean = true,
)

/**
 * High-level status of an active or completed transfer operation.
 */
enum class TransferStatus(val badge: String) {
  IDLE("IDLE"),
  SCANNING("SCANNING"),
  TRANSFERRING("TRANSFERRING"),
  COMPLETED("COMPLETED"),
  BLOCKED_WIFI("WAITING FOR WI-FI"),
  CANCELLED("CANCELLED"),
  FAILED("FAILED"),
}

/**
 * Outcome action recorded for an individual file during sync.
 */
enum class FileActionType(val label: String) {
  COPY_NEW("Copied (New)"),
  OVERWRITE_MODIFIED("Updated (Modified)"),
  OVERWRITE_FORCED("Overwritten"),
  KEEP_BOTH_RENAME("Copied (Renamed)"),
  SKIP_IDENTICAL("Skipped (Identical)"),
  SKIP_EXISTING("Skipped (Exists)"),
  SKIP_EXCLUDED("Skipped (Excluded Folder)"),
  ERROR("Error"),
}

/**
 * Per-file transfer activity log entry.
 */
data class SyncLogEntry(
  val relativePath: String,
  val action: FileActionType,
  val bytes: Long,
  val message: String,
  val timestamp: Long = System.currentTimeMillis(),
)

/**
 * Severity levels for the built-in debugging and diagnostics log.
 */
enum class DebugLogLevel(val label: String) {
  DEBUG("DEBUG"),
  INFO("INFO"),
  TRANSFER("TRANSFER"),
  WARN("WARN"),
  ERROR("ERROR"),
}

/**
 * A structured entry in the application's diagnostic debug log.
 */
data class DebugLogEntry(
  val id: Long,
  val timestamp: Long = System.currentTimeMillis(),
  val level: DebugLogLevel,
  val tag: String,
  val message: String,
)

/**
 * Real-time transfer status, byte/file counters, and duration/ETA metrics for the UI progress bars.
 */
data class SyncProgress(
  val status: TransferStatus = TransferStatus.IDLE,
  val isRunning: Boolean = false,
  val isDryRun: Boolean = false,
  val profileId: String? = null,
  val profileName: String = "",
  val activeThreads: Int = 1,
  val currentFile: String = "",
  val filesProcessed: Int = 0,
  val totalFiles: Int = 0,
  val bytesTransferred: Long = 0L,
  val totalBytes: Long = 0L,
  val startTimeMs: Long = 0L,
  val elapsedMs: Long = 0L,
  val estimatedRemainingMs: Long = 0L,
  val durationProgressFraction: Float = 0f,
  val speedBytesPerSec: Long = 0L,
  val copiedCount: Int = 0,
  val overwrittenCount: Int = 0,
  val renamedCount: Int = 0,
  val skippedCount: Int = 0,
  val excludedCount: Int = 0,
  val errorCount: Int = 0,
  val logs: List<SyncLogEntry> = emptyList(),
  val statusMessage: String = "",
)

/**
 * Detects whether an error message or log entry indicates a CIFS/Samba Documents Provider
 * suspension, network disconnect, or 10-second Binder IPC timeout caused by Android battery optimization.
 */
fun isCifsBatteryError(text: String?): Boolean {
  if (text.isNullOrBlank()) return false
  val lower = text.lowercase()
  return lower.contains("destination saf folder is not writable") ||
    lower.contains("destination saf folder is not accessible") ||
    (lower.contains("cifs") && (
      lower.contains("disconnect") ||
        lower.contains("timeout") ||
        lower.contains("sleep") ||
        lower.contains("binder") ||
        lower.contains("battery")
    ))
}

