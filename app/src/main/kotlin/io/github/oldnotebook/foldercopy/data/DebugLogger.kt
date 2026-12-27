package io.github.oldnotebook.foldercopy.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Central thread-safe diagnostic and debug logger for tracking Wi-Fi checks,
 * multi-threaded file transfers, excluded folder matches, schedule executions,
 * and automated log file rotation and cleanup.
 */
object DebugLogger {
  private const val LOG_TAG = "FolderCopy"
  private var maxEntries: Int = 1000

  fun setMaxInMemEntries(limit: Int) {
    maxEntries = limit.coerceIn(100, 5000)
    _entries.update { it.take(maxEntries) }
  }
  private val idCounter = AtomicLong(1L)

  @Volatile
  var isDebugEnabled: Boolean = false

  @Volatile
  var logDir: File? = null

  private val fileDateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
  private val logTimestampFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

  private val _entries = MutableStateFlow<List<DebugLogEntry>>(emptyList())
  val entries: StateFlow<List<DebugLogEntry>> = _entries.asStateFlow()

  /**
   * Initializes log directory, sets debug flags from settings, purges old logs,
   * and populates in-memory entries from recent saved disk log files if empty.
   */
  fun init(context: Context, retentionDays: Int = 7) {
    val dir = File(context.filesDir, "logs")
    if (!dir.exists()) {
      dir.mkdirs()
    }
    logDir = dir
    purgeOldLogFiles(context, retentionDays)
    hydrateFromDiskLogs(context)
  }

  /**
   * Reads recent log entries from disk into [_entries] so background schedule executions
   * and past sessions are visible immediately upon opening the app.
   */
  fun hydrateFromDiskLogs(context: Context) {
    if (_entries.value.isNotEmpty()) return
    val dir = logDir ?: File(context.filesDir, "logs").also { logDir = it }
    if (!dir.exists()) return

    val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
      ?.sortedByDescending { it.lastModified() }
      ?: return
    if (files.isEmpty()) return

    val loadedEntries = mutableListOf<DebugLogEntry>()
    val entryPattern = Regex("""^(\d{4}-\d{2}-\d{2}\s\d{2}:\d{2}:\d{2}\.\d{3})\s\[([^\]]+)\]\s\(([^)]+)\):\s(.*)$""")

    // Read the most recent log file (or two) up to maxEntries
    for (file in files) {
      if (loadedEntries.size >= maxEntries) break
      val lines = runCatching { file.readLines() }.getOrNull() ?: continue
      for (line in lines.reversed()) {
        if (loadedEntries.size >= maxEntries) break
        val match = entryPattern.matchEntire(line)
        if (match != null) {
          val (tsStr, levelStr, tag, msg) = match.destructured
          val ts = runCatching { logTimestampFmt.parse(tsStr)?.time }.getOrNull() ?: file.lastModified()
          val level = when (levelStr.uppercase()) {
            "DEBUG" -> DebugLogLevel.DEBUG
            "INFO" -> DebugLogLevel.INFO
            "TRANSFER" -> DebugLogLevel.TRANSFER
            "WARN" -> DebugLogLevel.WARN
            "ERROR" -> DebugLogLevel.ERROR
            else -> DebugLogLevel.INFO
          }
          loadedEntries.add(
            DebugLogEntry(
              id = idCounter.getAndIncrement(),
              timestamp = ts,
              level = level,
              tag = tag,
              message = msg
            )
          )
        }
      }
    }

    if (loadedEntries.isNotEmpty()) {
      _entries.update { current ->
        (current + loadedEntries).distinctBy { it.timestamp to it.message }.sortedByDescending { it.timestamp }.take(maxEntries)
      }
    }
  }

  /**
   * Appends a diagnostic log entry. Debug-level messages and disk persistence occur only when [isDebugEnabled] is true.
   */
  fun log(level: DebugLogLevel, tag: String, message: String) {
    if (level == DebugLogLevel.DEBUG && !isDebugEnabled) return

    when (level) {
      DebugLogLevel.DEBUG -> Log.d(LOG_TAG, "[$tag] $message")
      DebugLogLevel.INFO -> Log.i(LOG_TAG, "[$tag] $message")
      DebugLogLevel.TRANSFER -> Log.i(LOG_TAG, "[TRANSFER:$tag] $message")
      DebugLogLevel.WARN -> Log.w(LOG_TAG, "[$tag] $message")
      DebugLogLevel.ERROR -> Log.e(LOG_TAG, "[$tag] $message")
    }

    val now = System.currentTimeMillis()
    val entry = DebugLogEntry(
      id = idCounter.getAndIncrement(),
      timestamp = now,
      level = level,
      tag = tag,
      message = message
    )
    _entries.update { current ->
      (listOf(entry) + current).take(maxEntries)
    }

    // Persist to daily log file on disk if debug logging is enabled
    if (isDebugEnabled) {
      writeEntryToDisk(entry)
    }
  }

  private fun writeEntryToDisk(entry: DebugLogEntry) {
    val dir = logDir ?: return
    runCatching {
      val dateStr = fileDateFmt.format(Date(entry.timestamp))
      val file = File(dir, "folder_copy_$dateStr.log")
      FileWriter(file, true).use { writer ->
        val ts = logTimestampFmt.format(Date(entry.timestamp))
        writer.appendLine("$ts [${entry.level.label}] (${entry.tag}): ${entry.message}")
      }
    }
  }

  /**
   * Automatically deletes log files older than [retentionDays] (7, 14, or 30 days).
   */
  fun purgeOldLogFiles(context: Context, retentionDays: Int): Int {
    val dir = logDir ?: File(context.filesDir, "logs").also { logDir = it }
    if (!dir.exists()) return 0

    val validRetentionDays = if (retentionDays in listOf(1, 7, 14, 30)) retentionDays else 7
    val cutoffMs = System.currentTimeMillis() - (validRetentionDays.toLong() * 24L * 60L * 60L * 1000L)
    var deletedCount = 0

    val logFiles = dir.listFiles { file -> file.isFile && file.name.endsWith(".log") } ?: return 0
    for (file in logFiles) {
      if (file.lastModified() < cutoffMs) {
        if (file.delete()) {
          deletedCount++
        }
      }
    }
    if (deletedCount > 0) {
      Log.i(LOG_TAG, "Purged $deletedCount log file(s) older than $validRetentionDays days.")
    }
    return deletedCount
  }

  /**
   * Lists all saved log files on disk, newest first.
   */
  fun listSavedLogFiles(context: Context): List<File> {
    val dir = logDir ?: File(context.filesDir, "logs").also { logDir = it }
    if (!dir.exists()) return emptyList()
    return dir.listFiles { file -> file.isFile && file.name.endsWith(".log") }
      ?.sortedByDescending { it.lastModified() }
      ?: emptyList()
  }

  fun debug(tag: String, message: String) = log(DebugLogLevel.DEBUG, tag, message)
  fun info(tag: String, message: String) = log(DebugLogLevel.INFO, tag, message)
  fun transfer(tag: String, message: String) = log(DebugLogLevel.TRANSFER, tag, message)
  fun warn(tag: String, message: String) = log(DebugLogLevel.WARN, tag, message)
  fun error(tag: String, message: String) = log(DebugLogLevel.ERROR, tag, message)

  /**
   * Clears all recorded in-memory diagnostic logs.
   */
  fun clear() {
    _entries.value = emptyList()
  }

  /**
   * Exports all recorded diagnostic logs as a human-readable plain text report.
   */
  fun exportAsText(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    return buildString {
      appendLine("=== Folder Copy Diagnostic Log ===")
      appendLine("Generated: ${fmt.format(Date())}")
      appendLine("Total Entries: ${_entries.value.size}")
      appendLine("--------------------------------------")
      _entries.value.reversed().forEach { e ->
        appendLine("${fmt.format(Date(e.timestamp))} [${e.level.label}] (${e.tag}): ${e.message}")
      }
    }
  }
}
