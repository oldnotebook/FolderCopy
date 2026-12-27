package io.github.oldnotebook.foldercopy.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/**
 * Multi-threaded file transfer engine that copies files from multiple local/remote source folders
 * into a single destination folder (creating a dedicated subfolder per source folder), while
 * skipping user-specified excluded folders and enforcing Wi-Fi rules.
 */
class FolderCopyEngine(private val context: Context) {

  /**
   * Represents a discovered source file mapped to its target relative path inside the destination.
   */
  private data class SourceFileItem(
    val sourceFolderName: String,
    val relativePathInDest: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val openInputStream: () -> InputStream?,
  )

  /**
   * Metadata of an existing file at the destination used for conflict resolution.
   */
  private data class DestFileMeta(
    val exists: Boolean,
    val size: Long,
    val lastModified: Long,
  )

  // Lock for thread-safe SAF directory creation across worker coroutines
  private val safDirCreationMutex = Mutex()

  /**
   * Executes a full transfer or dry-run scan for [profile].
   */
  suspend fun runSync(
    profile: SyncProfile,
    dryRun: Boolean,
    conflictOverride: ConflictPolicy? = null,
    ignoreWifiCheck: Boolean = false,
    bufferSizeKb: Int = 256,
    autoTune: Boolean = true,
    onProgress: (SyncProgress) -> Unit,
  ): SyncProgress = withContext(Dispatchers.IO) {
    val startTimeMs = System.currentTimeMillis()
    val activePolicy = conflictOverride ?: profile.conflictPolicy
    val workerThreads = profile.threadCount.coerceIn(1, DeviceCapabilities.maxAvailableThreads)
    val bufferBytes = (bufferSizeKb.coerceIn(64, 1024)) * 1024

    DebugLogger.info(
      "SyncEngine",
      "Starting ${if (dryRun) "Dry-Run" else "Sync"} for '${profile.name}' " +
        "(sources=${profile.sources.size}, threads=$workerThreads, buffer=${bufferSizeKb}KB, autoTune=$autoTune, policy=${activePolicy.name})"
    )

    // 1. Check Wi-Fi requirement before touching the network share
    if (!ignoreWifiCheck && profile.wifiOnly) {
      val wifiCheck = WifiNetworkChecker.verifyWifiRequirement(
        context = context,
        requireWifi = true,
        allowedSsidsCsv = profile.allowedWifiSsids
      )
      DebugLogger.debug("WifiCheck", wifiCheck.reason)
      if (!wifiCheck.allowed) {
        DebugLogger.warn("WifiCheck", wifiCheck.reason)
        val blockedLog = SyncLogEntry(
          relativePath = profile.name,
          action = FileActionType.ERROR,
          bytes = 0L,
          message = wifiCheck.reason
        )
        return@withContext SyncProgress(
          status = TransferStatus.BLOCKED_WIFI,
          isRunning = false,
          isDryRun = dryRun,
          profileId = profile.id,
          profileName = profile.name,
          activeThreads = workerThreads,
          errorCount = 1,
          logs = listOf(blockedLog),
          statusMessage = wifiCheck.reason
        ).also(onProgress)
      }
    }

    val logs = Collections.synchronizedList(mutableListOf<SyncLogEntry>())
    val excludedCountAtomic = AtomicInteger(0)

    var state = SyncProgress(
      status = TransferStatus.SCANNING,
      isRunning = true,
      isDryRun = dryRun,
      profileId = profile.id,
      profileName = profile.name,
      activeThreads = workerThreads,
      startTimeMs = startTimeMs,
      statusMessage = "Scanning ${profile.sources.size} source folder(s)..."
    )
    onProgress(state)

    if (profile.sources.isEmpty()) {
      return@withContext state.copy(
        status = TransferStatus.FAILED,
        isRunning = false,
        errorCount = 1,
        statusMessage = "No source folders configured in profile '${profile.name}'."
      ).also(onProgress)
    }

    // 2. Enumerate files across all source folders
    val allSourceFiles = mutableListOf<SourceFileItem>()
    val usedSubfolderNames = mutableSetOf<String>()
    val totalSources = profile.sources.size
    val lastScanUiUpdateMs = AtomicLong(0L)

    for ((sourceIdx, sourceEndpoint) in profile.sources.withIndex()) {
      coroutineContext.ensureActive()
      val baseSubfolder = sourceEndpoint.resolveSubfolderName()
      var uniqueSubfolder = baseSubfolder
      var suffix = 2
      while (!usedSubfolderNames.add(uniqueSubfolder.lowercase())) {
        uniqueSubfolder = "${baseSubfolder}_$suffix"
        suffix++
      }

      DebugLogger.info("Scan", "Starting file scan for source #${sourceIdx + 1}/$totalSources: '${sourceEndpoint.displayName}'")
      try {
        val collected = collectSourceFilesForEndpoint(
          endpoint = sourceEndpoint,
          sourceSubfolderName = uniqueSubfolder,
          createSubfolderInDest = profile.createDestinationSubfolder,
          excludedPatterns = profile.excludedFolders,
          includeSubfolders = profile.includeSubfolders,
          skipHiddenFiles = profile.skipHiddenFiles,
          onFolderExcluded = { excludedRelPath ->
            val count = excludedCountAtomic.incrementAndGet()
            DebugLogger.debug("Exclude", "Skipped excluded folder: $excludedRelPath (total excluded: $count)")
            logs.add(
              0,
              SyncLogEntry(
                relativePath = excludedRelPath,
                action = FileActionType.SKIP_EXCLUDED,
                bytes = 0L,
                message = "Ignored excluded folder and its contents"
              )
            )
          },
          onFileDiscovered = { foundCount, currentFolder ->
            val now = System.currentTimeMillis()
            if (now - lastScanUiUpdateMs.get() >= 250L) {
              lastScanUiUpdateMs.set(now)
              val scanMsg = "Scanning [${sourceIdx + 1}/$totalSources] ${sourceEndpoint.displayName}: found $foundCount files in $currentFolder"
              state = state.copy(
                totalFiles = allSourceFiles.size + foundCount,
                excludedCount = excludedCountAtomic.get(),
                elapsedMs = now - startTimeMs,
                statusMessage = scanMsg
              )
              onProgress(state)
            }
          }
        )
        allSourceFiles.addAll(collected)
        val destDesc = if (profile.createDestinationSubfolder) "subfolder '$uniqueSubfolder/'" else "destination root"
        DebugLogger.info(
          "Scan",
          "Scanned source #${sourceIdx + 1}/$totalSources '${sourceEndpoint.displayName}' -> $destDesc: ${collected.size} files found."
        )
        state = state.copy(
          totalFiles = allSourceFiles.size,
          excludedCount = excludedCountAtomic.get(),
          elapsedMs = System.currentTimeMillis() - startTimeMs,
          statusMessage = "Scanned ${sourceIdx + 1}/$totalSources sources (${allSourceFiles.size} files found)..."
        )
        onProgress(state)
      } catch (e: Exception) {
        val msg = "Cannot read source '${sourceEndpoint.displayName}': ${e.message ?: "Access denied"}"
        DebugLogger.error("Scan", msg)
        logs.add(
          0,
          SyncLogEntry(
            relativePath = sourceEndpoint.displayName,
            action = FileActionType.ERROR,
            bytes = 0L,
            message = msg
          )
        )
      }
    }

    // 3. Validate destination folder root
    val destRootError = validateDestinationRoot(profile.destination, createIfMissing = !dryRun)
    if (destRootError != null) {
      DebugLogger.error("Destination", destRootError)
      logs.add(
        0,
        SyncLogEntry(
          relativePath = profile.destination.displayName,
          action = FileActionType.ERROR,
          bytes = 0L,
          message = destRootError
        )
      )
      return@withContext state.copy(
        status = TransferStatus.FAILED,
        isRunning = false,
        excludedCount = excludedCountAtomic.get(),
        errorCount = 1,
        logs = logs.take(300),
        statusMessage = "Failed: $destRootError"
      ).also(onProgress)
    }

    val totalBytes = allSourceFiles.sumOf { it.size }
    if (allSourceFiles.isEmpty()) {
      val elapsed = System.currentTimeMillis() - startTimeMs
      return@withContext state.copy(
        status = TransferStatus.COMPLETED,
        isRunning = false,
        elapsedMs = elapsed,
        durationProgressFraction = 1f,
        excludedCount = excludedCountAtomic.get(),
        logs = logs.take(300),
        statusMessage = "Scan complete: 0 files to transfer (${excludedCountAtomic.get()} folders excluded)."
      ).also(onProgress)
    }

    // 4. Pre-create destination subfolders for DIRECT_PATH to avoid contention during multi-threaded copy
    if (!dryRun && profile.destination.mode == StorageMode.DIRECT_PATH) {
      val destRoot = File(profile.destination.pathOrUri)
      allSourceFiles
        .map { File(destRoot, it.relativePathInDest).parentFile }
        .distinct()
        .forEach { dir -> dir?.mkdirs() }
    }

    state = state.copy(
      status = TransferStatus.TRANSFERRING,
      totalFiles = allSourceFiles.size,
      totalBytes = totalBytes,
      excludedCount = excludedCountAtomic.get(),
      statusMessage = if (dryRun) {
        "Previewing ${allSourceFiles.size} files across ${profile.sources.size} source(s)..."
      } else {
        "Transferring ${allSourceFiles.size} files ($workerThreads threads)..."
      }
    )
    onProgress(state)

    // 5. Multi-threaded execution using Semaphore & atomic counters
    val semaphore = Semaphore(workerThreads)
    val largeFileThresholdBytes = 20L * 1024L * 1024L // 20 MB (Video & large archive threshold)
    val largeFileSemaphore = Semaphore(if (workerThreads >= 8) 2 else 1)
    val filesProcessedAtomic = AtomicInteger(0)
    val copiedCountAtomic = AtomicInteger(0)
    val overwrittenCountAtomic = AtomicInteger(0)
    val renamedCountAtomic = AtomicInteger(0)
    val skippedCountAtomic = AtomicInteger(0)
    val errorCountAtomic = AtomicInteger(0)
    val bytesTransferredAtomic = AtomicLong(0L)
    val lastUiUpdateMs = AtomicLong(0L)
    val transferStartTimeMs = AtomicLong(System.currentTimeMillis())
    val safDirCache = ConcurrentHashMap<String, DocumentFile>()
    val safDestChildrenCache = ConcurrentHashMap<String, Map<String, DestFileMeta>>()

    fun emitProgressSnapshot(currentPath: String, force: Boolean = false) {
      val now = System.currentTimeMillis()
      val prev = lastUiUpdateMs.get()
      if (!force && now - prev < 80L) return
      lastUiUpdateMs.set(now)

      val totalElapsed = (now - startTimeMs).coerceAtLeast(1L)
      val transferElapsed = (now - transferStartTimeMs.get()).coerceAtLeast(1L)
      val doneBytes = bytesTransferredAtomic.get()
      val doneFiles = filesProcessedAtomic.get()
      val speedBps = (doneBytes * 1000L) / transferElapsed

      val remainingBytes = (totalBytes - doneBytes).coerceAtLeast(0L)
      val estRemainingMs = if (speedBps > 0L) {
        (remainingBytes * 1000L) / speedBps
      } else if (doneFiles > 0) {
        val avgMsPerFile = transferElapsed / doneFiles
        avgMsPerFile * (allSourceFiles.size - doneFiles)
      } else {
        0L
      }

      val durationFraction = if (totalElapsed + estRemainingMs > 0L) {
        (totalElapsed.toFloat() / (totalElapsed + estRemainingMs).toFloat()).coerceIn(0f, 1f)
      } else {
        0f
      }

      synchronized(this) {
        state = state.copy(
          currentFile = currentPath,
          filesProcessed = doneFiles,
          bytesTransferred = doneBytes,
          elapsedMs = totalElapsed,
          estimatedRemainingMs = estRemainingMs,
          durationProgressFraction = durationFraction,
          speedBytesPerSec = speedBps,
          copiedCount = copiedCountAtomic.get(),
          overwrittenCount = overwrittenCountAtomic.get(),
          renamedCount = renamedCountAtomic.get(),
          skippedCount = skippedCountAtomic.get(),
          excludedCount = excludedCountAtomic.get(),
          errorCount = errorCountAtomic.get(),
          logs = synchronized(logs) { logs.take(250).toList() },
          statusMessage = "${if (dryRun) "Checking" else "Copying"} $currentPath ($doneFiles/${allSourceFiles.size})"
        )
        onProgress(state)
      }
    }

    coroutineScope {
      allSourceFiles.map { src ->
        async(Dispatchers.IO) {
          semaphore.withPermit {
            coroutineContext.ensureActive()
            try {
              val destMeta = inspectDestinationFile(
                destEndpoint = profile.destination,
                relativePath = src.relativePathInDest,
                safDestChildrenCache = safDestChildrenCache
              )
              val decision = decideAction(
                srcSize = src.size,
                srcLastModified = src.lastModified,
                destMeta = destMeta,
                policy = activePolicy
              )

              when (decision) {
                FileActionType.SKIP_IDENTICAL,
                FileActionType.SKIP_EXISTING -> {
                  skippedCountAtomic.incrementAndGet()
                  bytesTransferredAtomic.addAndGet(src.size)
                  logs.add(
                    0,
                    SyncLogEntry(
                      relativePath = src.relativePathInDest,
                      action = decision,
                      bytes = src.size,
                      message = if (decision == FileActionType.SKIP_IDENTICAL) {
                        "Unchanged on destination (${formatBytes(src.size)})"
                      } else {
                        "Already exists on destination"
                      }
                    )
                  )
                }

                FileActionType.COPY_NEW,
                FileActionType.OVERWRITE_MODIFIED,
                FileActionType.OVERWRITE_FORCED,
                FileActionType.KEEP_BOTH_RENAME -> {
                  val targetRelPath = if (decision == FileActionType.KEEP_BOTH_RENAME) {
                    findAvailableRelativePath(profile.destination, src.relativePathInDest)
                  } else {
                    src.relativePathInDest
                  }

                  if (!dryRun) {
                    val isLargeFile = autoTune && src.size >= largeFileThresholdBytes
                    val effectiveBufferBytes = if (autoTune) {
                      when {
                        src.size >= largeFileThresholdBytes -> 1024 * 1024 // 1 MB buffer for videos/archives > 20 MB
                        src.size >= 2L * 1024L * 1024L -> 512 * 1024     // 512 KB buffer for photos/docs > 2 MB
                        else -> 128 * 1024                               // 128 KB buffer for small files
                      }
                    } else {
                      bufferBytes
                    }

                    if (isLargeFile) {
                      DebugLogger.info(
                        "AdaptiveI/O",
                        "${src.relativePathInDest} (${formatBytes(src.size)}): Auto-scaled buffer to ${effectiveBufferBytes / 1024}KB with single-stream NAS priority"
                      )
                      largeFileSemaphore.withPermit {
                        copyFileToDestination(
                          sourceItem = src,
                          destEndpoint = profile.destination,
                          targetRelativePath = targetRelPath,
                          overwrite = decision == FileActionType.OVERWRITE_MODIFIED || decision == FileActionType.OVERWRITE_FORCED,
                          bufferBytes = effectiveBufferBytes,
                          safDirCache = safDirCache,
                          onChunkCopied = { deltaBytes ->
                            bytesTransferredAtomic.addAndGet(deltaBytes)
                            emitProgressSnapshot(src.relativePathInDest, force = false)
                          }
                        )
                      }
                    } else {
                      copyFileToDestination(
                        sourceItem = src,
                        destEndpoint = profile.destination,
                        targetRelativePath = targetRelPath,
                        overwrite = decision == FileActionType.OVERWRITE_MODIFIED || decision == FileActionType.OVERWRITE_FORCED,
                        bufferBytes = effectiveBufferBytes,
                        safDirCache = safDirCache,
                        onChunkCopied = { deltaBytes ->
                          bytesTransferredAtomic.addAndGet(deltaBytes)
                          emitProgressSnapshot(src.relativePathInDest, force = false)
                        }
                      )
                    }
                  } else {
                    bytesTransferredAtomic.addAndGet(src.size)
                  }

                  when (decision) {
                    FileActionType.COPY_NEW -> copiedCountAtomic.incrementAndGet()
                    FileActionType.OVERWRITE_MODIFIED, FileActionType.OVERWRITE_FORCED -> overwrittenCountAtomic.incrementAndGet()
                    FileActionType.KEEP_BOTH_RENAME -> renamedCountAtomic.incrementAndGet()
                    else -> Unit
                  }

                  val actionVerb = if (dryRun) "Would ${decision.label.lowercase()}" else decision.label
                  val renameNote = if (targetRelPath != src.relativePathInDest) " -> $targetRelPath" else ""
                  val entryMsg = "$actionVerb (${formatBytes(src.size)})$renameNote"
                  DebugLogger.transfer("Copy", "${src.relativePathInDest}: $entryMsg")
                  logs.add(
                    0,
                    SyncLogEntry(
                      relativePath = src.relativePathInDest,
                      action = decision,
                      bytes = src.size,
                      message = entryMsg
                    )
                  )
                }

                else -> Unit
              }
            } catch (e: Exception) {
              coroutineContext.ensureActive()
              errorCountAtomic.incrementAndGet()
              val errMsg = e.message ?: "I/O error during transfer"
              DebugLogger.error("CopyError", "${src.relativePathInDest}: $errMsg")
              logs.add(
                0,
                SyncLogEntry(
                  relativePath = src.relativePathInDest,
                  action = FileActionType.ERROR,
                  bytes = src.size,
                  message = errMsg
                )
              )
            } finally {
              filesProcessedAtomic.incrementAndGet()
              emitProgressSnapshot(src.relativePathInDest, force = true)
            }
          }
        }
      }.awaitAll()
    }

    val totalElapsedMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L)
    val avgSpeedBps = (bytesTransferredAtomic.get() * 1000L) / totalElapsedMs
    val summaryPrefix = if (dryRun) "Preview complete" else "Sync complete"
    val summary = "$summaryPrefix in ${formatDuration(totalElapsedMs)}: " +
      "${copiedCountAtomic.get()} new, ${overwrittenCountAtomic.get()} updated, " +
      "${renamedCountAtomic.get()} renamed, ${skippedCountAtomic.get()} skipped" +
      (if (excludedCountAtomic.get() > 0) ", ${excludedCountAtomic.get()} excluded" else "") +
      (if (errorCountAtomic.get() > 0) ", ${errorCountAtomic.get()} errors" else "")

    DebugLogger.info("SyncEngine", summary)

    return@withContext state.copy(
      status = if (errorCountAtomic.get() > 0 && copiedCountAtomic.get() == 0 && skippedCountAtomic.get() == 0) {
        TransferStatus.FAILED
      } else {
        TransferStatus.COMPLETED
      },
      isRunning = false,
      currentFile = "",
      filesProcessed = filesProcessedAtomic.get(),
      bytesTransferred = bytesTransferredAtomic.get(),
      elapsedMs = totalElapsedMs,
      estimatedRemainingMs = 0L,
      durationProgressFraction = 1f,
      speedBytesPerSec = avgSpeedBps,
      copiedCount = copiedCountAtomic.get(),
      overwrittenCount = overwrittenCountAtomic.get(),
      renamedCount = renamedCountAtomic.get(),
      skippedCount = skippedCountAtomic.get(),
      excludedCount = excludedCountAtomic.get(),
      errorCount = errorCountAtomic.get(),
      logs = synchronized(logs) { logs.take(300).toList() },
      statusMessage = summary
    ).also(onProgress)
  }

  /**
   * Determines whether a folder inside a source directory matches any of the user's excluded folder rules.
   */
  private fun isFolderExcluded(
    folderName: String,
    relativePathInSource: String,
    fullPathOrUri: String,
    excludedPatterns: List<String>,
  ): Boolean {
    if (excludedPatterns.isEmpty()) return false
    val normRel = relativePathInSource.trim('/').lowercase()
    val normName = folderName.trim('/').lowercase()
    val normFull = fullPathOrUri.trimEnd('/').lowercase()

    return excludedPatterns.any { rawPattern ->
      val pat = rawPattern.trim().trim('/').lowercase()
      if (pat.isEmpty()) {
        false
      } else {
        normName == pat ||
          normRel == pat ||
          normRel.endsWith("/$pat") ||
          normFull == pat ||
          normFull.endsWith("/$pat") ||
          normFull.endsWith("%2f$pat") ||
          normFull.endsWith(":$pat")
      }
    }
  }

  /**
   * Decides what action to take for a single file based on destination metadata and [ConflictPolicy].
   */
  private fun decideAction(
    srcSize: Long,
    srcLastModified: Long,
    destMeta: DestFileMeta,
    policy: ConflictPolicy,
  ): FileActionType {
    if (!destMeta.exists) {
      return FileActionType.COPY_NEW
    }
    return when (policy) {
      ConflictPolicy.SKIP_EXISTING -> FileActionType.SKIP_EXISTING
      ConflictPolicy.OVERWRITE_ALWAYS -> FileActionType.OVERWRITE_FORCED
      ConflictPolicy.SKIP_IF_IDENTICAL -> {
        val sameSize = destMeta.size == srcSize
        val notOlder = destMeta.lastModified == 0L || srcLastModified == 0L || destMeta.lastModified >= (srcLastModified - 2000L)
        if (sameSize && notOlder) {
          FileActionType.SKIP_IDENTICAL
        } else {
          FileActionType.OVERWRITE_MODIFIED
        }
      }
      ConflictPolicy.KEEP_BOTH -> {
        val sameSize = destMeta.size == srcSize
        val notOlder = destMeta.lastModified == 0L || srcLastModified == 0L || destMeta.lastModified >= (srcLastModified - 2000L)
        if (sameSize && notOlder) {
          FileActionType.SKIP_IDENTICAL
        } else {
          FileActionType.KEEP_BOTH_RENAME
        }
      }
    }
  }

  /**
   * Collects files from a single [FolderEndpoint], skipping any directories matching [excludedPatterns].
   * If [createSubfolderInDest] is true, [relativePathInDest] will be prefixed with [sourceSubfolderName].
   * Otherwise, relative path inside the source is placed directly in the destination root.
   */
  private suspend fun collectSourceFilesForEndpoint(
    endpoint: FolderEndpoint,
    sourceSubfolderName: String,
    createSubfolderInDest: Boolean,
    excludedPatterns: List<String>,
    includeSubfolders: Boolean,
    skipHiddenFiles: Boolean,
    onFolderExcluded: (String) -> Unit,
    onFileDiscovered: (count: Int, currentFolder: String) -> Unit = { _, _ -> },
  ): List<SourceFileItem> {
    val results = mutableListOf<SourceFileItem>()
    when (endpoint.mode) {
      StorageMode.DIRECT_PATH -> {
        val rootDir = File(endpoint.pathOrUri)
        if (!rootDir.exists()) {
          throw IOException("Folder does not exist: ${endpoint.pathOrUri}")
        }
        if (!rootDir.isDirectory) {
          throw IOException("Path is not a directory: ${endpoint.pathOrUri}")
        }
        if (!rootDir.canRead()) {
          throw IOException("Permission denied reading ${endpoint.pathOrUri}. Grant 'All Files Access' or pick via System Folder Picker (SAF).")
        }

        suspend fun walkFile(dir: File, relInSource: String) {
          coroutineContext.ensureActive()
          val children = dir.listFiles()?.sortedBy { it.name.lowercase() }
            ?: throw IOException("Unable to list files in ${dir.absolutePath}. Check 'All Files Access' permission.")
          for (child in children) {
            if (skipHiddenFiles && child.name.startsWith(".")) continue
            val childRelInSource = if (relInSource.isEmpty()) child.name else "$relInSource/${child.name}"
            val childRelInDest = if (createSubfolderInDest) "$sourceSubfolderName/$childRelInSource" else childRelInSource

            if (child.isDirectory) {
              if (isFolderExcluded(child.name, childRelInSource, child.absolutePath, excludedPatterns)) {
                onFolderExcluded(childRelInDest)
                continue
              }
              if (includeSubfolders) {
                walkFile(child, childRelInSource)
              }
            } else if (child.isFile) {
              results.add(
                SourceFileItem(
                  sourceFolderName = if (createSubfolderInDest) sourceSubfolderName else "",
                  relativePathInDest = childRelInDest,
                  name = child.name,
                  size = child.length(),
                  lastModified = child.lastModified(),
                  mimeType = guessMimeType(child.name),
                  openInputStream = { FileInputStream(child) }
                )
              )
              onFileDiscovered(results.size, relInSource.ifEmpty { "/" })
            }
          }
        }
        walkFile(rootDir, "")
      }

      StorageMode.SAF_URI -> {
        val treeUri = Uri.parse(endpoint.pathOrUri)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
          ?: throw IOException("Invalid SAF folder URI: ${endpoint.pathOrUri}")
        if (!rootDoc.exists() || !rootDoc.canRead()) {
          throw IOException("Cannot read selected SAF folder. Please re-select the folder.")
        }

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
          ?: runCatching { DocumentsContract.getDocumentId(rootDoc.uri) }.getOrNull()
          ?: ""

        suspend fun walkDocFast(parentDocId: String, relInSource: String) {
          coroutineContext.ensureActive()
          val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
          val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
          )

          data class SafDocEntry(
            val docId: String,
            val name: String,
            val mimeType: String,
            val size: Long,
            val lastModified: Long,
            val isDirectory: Boolean
          )

          val entries = mutableListOf<SafDocEntry>()

          try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
              val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
              val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
              val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
              val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
              val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

              while (cursor.moveToNext()) {
                val docId = if (idCol != -1) cursor.getString(idCol) ?: "" else ""
                val name = if (nameCol != -1) cursor.getString(nameCol) ?: "" else ""
                val mime = if (mimeCol != -1) cursor.getString(mimeCol) ?: "" else ""
                val size = if (sizeCol != -1 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                val mod = if (modCol != -1 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                if (docId.isNotEmpty() && name.isNotEmpty()) {
                  entries.add(
                    SafDocEntry(
                      docId = docId,
                      name = name,
                      mimeType = mime,
                      size = size,
                      lastModified = mod,
                      isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                  )
                }
              }
            }
          } catch (e: Exception) {
            DebugLogger.warn("Scan", "Bulk cursor query failed for $parentDocId: ${e.message}, falling back to DocumentFile")
          }

          // Fallback to DocumentFile listFiles if cursor query returned nothing on root
          if (entries.isEmpty() && parentDocId == rootDocId) {
            val docDir = DocumentFile.fromTreeUri(context, treeUri)
            val children = docDir?.listFiles() ?: emptyArray()
            for (child in children) {
              val childName = child.name ?: continue
              val childDocId = runCatching { DocumentsContract.getDocumentId(child.uri) }.getOrDefault("")
              entries.add(
                SafDocEntry(
                  docId = childDocId,
                  name = childName,
                  mimeType = child.type ?: "",
                  size = child.length(),
                  lastModified = child.lastModified(),
                  isDirectory = child.isDirectory
                )
              )
            }
          }

          entries.sortBy { it.name.lowercase() }

          for (child in entries) {
            val childName = child.name
            if (skipHiddenFiles && childName.startsWith(".")) continue
            val childRelInSource = if (relInSource.isEmpty()) childName else "$relInSource/$childName"
            val childRelInDest = if (createSubfolderInDest) "$sourceSubfolderName/$childRelInSource" else childRelInSource

            if (child.isDirectory) {
              val childDocUri = if (child.docId.isNotEmpty()) {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, child.docId)
              } else {
                treeUri
              }
              if (isFolderExcluded(childName, childRelInSource, childDocUri.toString(), excludedPatterns)) {
                onFolderExcluded(childRelInDest)
                continue
              }
              if (includeSubfolders && child.docId.isNotEmpty()) {
                walkDocFast(child.docId, childRelInSource)
              }
            } else {
              val childDocUri = if (child.docId.isNotEmpty()) {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, child.docId)
              } else {
                treeUri
              }
              results.add(
                SourceFileItem(
                  sourceFolderName = if (createSubfolderInDest) sourceSubfolderName else "",
                  relativePathInDest = childRelInDest,
                  name = childName,
                  size = child.size,
                  lastModified = child.lastModified,
                  mimeType = child.mimeType.ifEmpty { guessMimeType(childName) },
                  openInputStream = { context.contentResolver.openInputStream(childDocUri) }
                )
              )
              onFileDiscovered(results.size, relInSource.ifEmpty { "/" })
            }
          }
        }

        walkDocFast(rootDocId, "")
      }
    }
    return results
  }

  /**
   * Verifies that the destination root exists and is writable.
   */
  private fun validateDestinationRoot(endpoint: FolderEndpoint, createIfMissing: Boolean): String? {
    return when (endpoint.mode) {
      StorageMode.DIRECT_PATH -> {
        val dir = File(endpoint.pathOrUri)
        if (!dir.exists()) {
          if (createIfMissing) {
            val created = runCatching { dir.mkdirs() }.getOrDefault(false)
            if (!created && !dir.exists()) {
              return "Cannot create destination folder '${endpoint.pathOrUri}'. Verify the destination or NAS share is accessible and All Files Access is enabled, or select the folder via System Folder Picker (SAF)."
            }
          } else {
            var parent = dir.parentFile
            while (parent != null && !parent.exists()) {
              parent = parent.parentFile
            }
            if (parent == null || !parent.canRead()) {
              return "Destination path '${endpoint.pathOrUri}' is not accessible. Check mount path or grant All Files Access."
            }
          }
        } else if (!dir.isDirectory) {
          return "Destination '${endpoint.pathOrUri}' is a file, not a directory."
        }
        null
      }

      StorageMode.SAF_URI -> {
        val uri = runCatching { Uri.parse(endpoint.pathOrUri) }.getOrNull()
          ?: return "Invalid destination folder URI."
        val doc = DocumentFile.fromTreeUri(context, uri)
          ?: return "Cannot open destination SAF folder."
        if (!doc.exists() || !doc.canWrite()) {
          val isCifs = uri.authority?.contains("cifs", ignoreCase = true) == true ||
            uri.authority?.contains("smb", ignoreCase = true) == true ||
            endpoint.displayName.contains("cifs", ignoreCase = true) ||
            endpoint.displayName.contains("smb", ignoreCase = true)
          return if (isCifs) {
            "Destination SAF folder is not writable or disconnected (CIFS/NAS provider may be sleeping; set CIFS battery to Unrestricted in Settings). Please re-select the folder."
          } else {
            "Destination SAF folder is not writable or disconnected. Please re-select the folder."
          }
        }
        null
      }
    }
  }

  /**
   * Checks whether [relativePath] already exists inside [destEndpoint].
   * Utilizes [safDestChildrenCache] to avoid repeatedly querying SAF directories.
   */
  private fun inspectDestinationFile(
    destEndpoint: FolderEndpoint,
    relativePath: String,
    safDestChildrenCache: ConcurrentHashMap<String, Map<String, DestFileMeta>>? = null,
  ): DestFileMeta {
    val segments = relativePath.split("/").filter { it.isNotEmpty() }
    if (segments.isEmpty()) return DestFileMeta(exists = false, size = 0L, lastModified = 0L)

    return when (destEndpoint.mode) {
      StorageMode.DIRECT_PATH -> {
        val targetFile = File(File(destEndpoint.pathOrUri), relativePath)
        if (targetFile.exists() && targetFile.isFile) {
          DestFileMeta(
            exists = true,
            size = targetFile.length(),
            lastModified = targetFile.lastModified()
          )
        } else {
          DestFileMeta(exists = false, size = 0L, lastModified = 0L)
        }
      }

      StorageMode.SAF_URI -> {
        val parentRel = segments.dropLast(1).joinToString("/")
        val leafName = segments.last()

        if (safDestChildrenCache != null) {
          val cachedChildren = safDestChildrenCache[parentRel]
          if (cachedChildren != null) {
            return cachedChildren[leafName.lowercase()] ?: DestFileMeta(exists = false, size = 0L, lastModified = 0L)
          }
        }

        val treeUri = Uri.parse(destEndpoint.pathOrUri)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
          ?: return DestFileMeta(exists = false, size = 0L, lastModified = 0L)
        var current: DocumentFile = rootDoc
        for (i in 0 until segments.size - 1) {
          val nextDir = current.findFile(segments[i])
          if (nextDir == null || !nextDir.isDirectory) {
            safDestChildrenCache?.put(parentRel, emptyMap())
            return DestFileMeta(exists = false, size = 0L, lastModified = 0L)
          }
          current = nextDir
        }

        if (safDestChildrenCache != null) {
          val childMap = listSafChildrenMetadata(treeUri, current)
          safDestChildrenCache[parentRel] = childMap
          return childMap[leafName.lowercase()] ?: DestFileMeta(exists = false, size = 0L, lastModified = 0L)
        }

        val fileDoc = current.findFile(leafName)
        if (fileDoc != null && fileDoc.isFile && fileDoc.exists()) {
          DestFileMeta(
            exists = true,
            size = fileDoc.length(),
            lastModified = fileDoc.lastModified()
          )
        } else {
          DestFileMeta(exists = false, size = 0L, lastModified = 0L)
        }
      }
    }
  }

  /**
   * Fast bulk cursor reader for children of a destination SAF folder to prevent repeated round-trips.
   */
  private fun listSafChildrenMetadata(treeUri: Uri, parentDoc: DocumentFile): Map<String, DestFileMeta> {
    val result = mutableMapOf<String, DestFileMeta>()
    try {
      val parentDocId = runCatching { DocumentsContract.getDocumentId(parentDoc.uri) }.getOrNull()
        ?: runCatching { DocumentsContract.getTreeDocumentId(parentDoc.uri) }.getOrNull()
        ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        ?: ""

      if (parentDocId.isNotEmpty()) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
          DocumentsContract.Document.COLUMN_SIZE,
          DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
          val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
          val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
          val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
          val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
          while (cursor.moveToNext()) {
            val name = if (nameCol != -1) cursor.getString(nameCol) ?: "" else ""
            val mime = if (mimeCol != -1) cursor.getString(mimeCol) ?: "" else ""
            val size = if (sizeCol != -1 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
            val mod = if (modCol != -1 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
            if (name.isNotEmpty() && mime != DocumentsContract.Document.MIME_TYPE_DIR) {
              result[name.lowercase()] = DestFileMeta(exists = true, size = size, lastModified = mod)
            }
          }
        }
      }
    } catch (_: Exception) {
      val children = parentDoc.listFiles()
      for (child in children) {
        val name = child.name ?: continue
        if (child.isFile) {
          result[name.lowercase()] = DestFileMeta(
            exists = true,
            size = child.length(),
            lastModified = child.lastModified()
          )
        }
      }
    }
    return result
  }

  /**
   * Generates a non-colliding relative path (`name (1).ext`, `name (2).ext`) for [ConflictPolicy.KEEP_BOTH].
   */
  private fun findAvailableRelativePath(destEndpoint: FolderEndpoint, originalRelativePath: String): String {
    val slashIndex = originalRelativePath.lastIndexOf('/')
    val dirPrefix = if (slashIndex >= 0) originalRelativePath.substring(0, slashIndex + 1) else ""
    val fileName = if (slashIndex >= 0) originalRelativePath.substring(slashIndex + 1) else originalRelativePath

    val dotIndex = fileName.lastIndexOf('.')
    val baseName = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
    val extension = if (dotIndex > 0) fileName.substring(dotIndex) else ""

    for (counter in 1..999) {
      val candidate = "$dirPrefix$baseName ($counter)$extension"
      if (!inspectDestinationFile(destEndpoint, candidate).exists) {
        return candidate
      }
    }
    return "$dirPrefix${baseName}_${System.currentTimeMillis()}$extension"
  }

  /**
   * Copies a single file to the destination using configurable buffered streaming.
   */
  private suspend fun copyFileToDestination(
    sourceItem: SourceFileItem,
    destEndpoint: FolderEndpoint,
    targetRelativePath: String,
    overwrite: Boolean,
    bufferBytes: Int,
    safDirCache: ConcurrentHashMap<String, DocumentFile>,
    onChunkCopied: (Long) -> Unit,
  ) {
    when (destEndpoint.mode) {
      StorageMode.DIRECT_PATH -> {
        val targetFile = File(File(destEndpoint.pathOrUri), targetRelativePath)
        val parentDir = targetFile.parentFile
        if (parentDir != null && !parentDir.exists()) {
          parentDir.mkdirs()
        }
        sourceItem.openInputStream()?.use { input ->
          FileOutputStream(targetFile, false).use { output ->
            streamBytes(input, output, bufferBytes, onChunkCopied)
          }
        } ?: throw IOException("Could not open source file: ${sourceItem.relativePathInDest}")

        if (sourceItem.lastModified > 0L) {
          runCatching { targetFile.setLastModified(sourceItem.lastModified) }
        }
      }

      StorageMode.SAF_URI -> {
        val segments = targetRelativePath.split("/").filter { it.isNotEmpty() }
        val dirKey = segments.dropLast(1).joinToString("/")

        // Resolve or create destination SAF directory hierarchy safely across threads
        val parentDoc = safDirCache[dirKey] ?: safDirCreationMutex.withLock {
          safDirCache[dirKey] ?: run {
            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(destEndpoint.pathOrUri))
              ?: throw IOException("Cannot access destination SAF tree.")
            var currentDir = rootDoc
            var pathSoFar = ""
            for (i in 0 until segments.size - 1) {
              val dirName = segments[i]
              pathSoFar = if (pathSoFar.isEmpty()) dirName else "$pathSoFar/$dirName"
              val cached = safDirCache[pathSoFar]
              if (cached != null) {
                currentDir = cached
              } else {
                val existing = currentDir.findFile(dirName)
                currentDir = if (existing != null && existing.isDirectory) {
                  existing
                } else {
                  currentDir.createDirectory(dirName)
                    ?: throw IOException("Failed to create subfolder '$dirName' on destination")
                }
                safDirCache[pathSoFar] = currentDir
              }
            }
            currentDir
          }
        }

        val leafName = segments.last()
        var targetDoc = safDirCreationMutex.withLock {
          parentDoc.findFile(leafName)
        }
        if (targetDoc != null && overwrite) {
          val outStream = runCatching {
            context.contentResolver.openOutputStream(targetDoc.uri, "wt")
              ?: context.contentResolver.openOutputStream(targetDoc.uri)
          }.getOrNull()
          if (outStream != null) {
            sourceItem.openInputStream()?.use { input ->
              outStream.use { output ->
                streamBytes(input, output, bufferBytes, onChunkCopied)
              }
            } ?: throw IOException("Could not open source file: ${sourceItem.relativePathInDest}")
            return
          } else {
            safDirCreationMutex.withLock { targetDoc?.delete() }
            targetDoc = null
          }
        }
        if (targetDoc == null) {
          targetDoc = safDirCreationMutex.withLock {
            parentDoc.findFile(leafName) ?: parentDoc.createFile(sourceItem.mimeType, leafName)
          } ?: throw IOException("Failed to create file '$leafName' on destination")
        }
        sourceItem.openInputStream()?.use { input ->
          (context.contentResolver.openOutputStream(targetDoc.uri)
            ?: throw IOException("Cannot open output stream on destination for '$leafName'")).use { output ->
            streamBytes(input, output, bufferBytes, onChunkCopied)
          }
        } ?: throw IOException("Could not open source file: ${sourceItem.relativePathInDest}")
      }
    }
  }

  /**
   * Streams bytes from [input] to [output] using a [bufferBytes]-sized buffer.
   */
  private suspend fun streamBytes(
    input: InputStream,
    output: OutputStream,
    bufferBytes: Int,
    onChunkCopied: (Long) -> Unit,
  ) {
    val buffer = ByteArray(bufferBytes)
    while (true) {
      coroutineContext.ensureActive()
      val read = input.read(buffer)
      if (read <= 0) break
      output.write(buffer, 0, read)
      onChunkCopied(read.toLong())
    }
    output.flush()
  }

  companion object {
    fun guessMimeType(fileName: String): String {
      val ext = fileName.substringAfterLast('.', "").lowercase()
      if (ext.isNotEmpty()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
      }
      return "application/octet-stream"
    }

    fun formatBytes(bytes: Long): String {
      if (bytes < 1024L) return "$bytes B"
      val kb = bytes / 1024.0
      if (kb < 1024.0) return String.format("%.1f KB", kb)
      val mb = kb / 1024.0
      if (mb < 1024.0) return String.format("%.2f MB", mb)
      val gb = mb / 1024.0
      return String.format("%.2f GB", gb)
    }

    /**
     * Formats a duration in milliseconds as MM:SS or HH:MM:SS for the duration progress bar.
     */
    fun formatDuration(ms: Long): String {
      val totalSec = (ms / 1000L).coerceAtLeast(0L)
      val hours = totalSec / 3600L
      val minutes = (totalSec % 3600L) / 60L
      val seconds = totalSec % 60L
      return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
      } else {
        String.format("%02d:%02d", minutes, seconds)
      }
    }
  }
}
