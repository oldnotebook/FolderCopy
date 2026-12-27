package io.github.oldnotebook.foldercopy.ui.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.oldnotebook.foldercopy.BuildConfig
import io.github.oldnotebook.foldercopy.data.AppSettings
import io.github.oldnotebook.foldercopy.data.ConflictPolicy
import io.github.oldnotebook.foldercopy.data.DebugLogEntry
import io.github.oldnotebook.foldercopy.data.DebugLogger
import io.github.oldnotebook.foldercopy.data.FolderEndpoint
import io.github.oldnotebook.foldercopy.data.FolderCopyEngine
import io.github.oldnotebook.foldercopy.data.NotificationHelper
import io.github.oldnotebook.foldercopy.data.ProfileStore
import io.github.oldnotebook.foldercopy.data.ScheduleFrequency
import io.github.oldnotebook.foldercopy.data.ScheduleManager
import io.github.oldnotebook.foldercopy.data.StorageMode
import io.github.oldnotebook.foldercopy.data.SyncProfile
import io.github.oldnotebook.foldercopy.data.SyncProgress
import io.github.oldnotebook.foldercopy.data.SyncSchedule
import io.github.oldnotebook.foldercopy.data.TransferStatus
import io.github.oldnotebook.foldercopy.data.WifiCheckResult
import io.github.oldnotebook.foldercopy.data.WifiNetworkChecker
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Navigation tabs available in the main screen.
 */
enum class AppTab(val title: String) {
  PROFILES("Profiles"),
  SCHEDULES("Schedules"),
  LOGS("Debug & Logs"),
  SETTINGS("Settings"),
}

/**
 * Complete UI state for the Folder Copy application.
 */
data class SyncAppUiState(
  val selectedTab: AppTab = AppTab.PROFILES,
  val profiles: List<SyncProfile> = emptyList(),
  val schedules: List<SyncSchedule> = emptyList(),
  val settings: AppSettings = AppSettings(),
  val detectedMounts: List<String> = emptyList(),
  val wifiStatus: WifiCheckResult = WifiCheckResult(true, true, null, "Wi-Fi Ready"),
  val activeProgress: SyncProgress = SyncProgress(),
  val editingProfile: SyncProfile? = null,
  val isCreatingNewProfile: Boolean = false,
  val editingSchedule: SyncSchedule? = null,
  val isCreatingNewSchedule: Boolean = false,
  val promptConflictForProfile: SyncProfile? = null,
  val backupMessage: String? = null,
)

/**
 * ViewModel coordinating transfer profiles, multi-source folder bundles, recurring schedules,
 * live transfer progress, debug logging, and encrypted settings import/export.
 */
class MainScreenViewModel(
  private val appContext: Context,
) : ViewModel() {

  private val profileStore = ProfileStore(appContext)
  private val syncEngine = FolderCopyEngine(appContext)
  private var activeSyncJob: Job? = null

  private val initialSettings = profileStore.loadSettings().also {
    DebugLogger.isDebugEnabled = it.debugLoggingEnabled
    DebugLogger.init(appContext, it.logRetentionDays)
  }
  private val initialSchedules = profileStore.loadSchedules().also {
    ScheduleManager.syncAllWithWorkManager(appContext, it)
  }

  private val _uiState = MutableStateFlow(
    SyncAppUiState(
      profiles = profileStore.loadProfiles(),
      schedules = initialSchedules,
      settings = initialSettings,
      detectedMounts = ProfileStore.detectMountedShares(),
      wifiStatus = WifiNetworkChecker.verifyWifiRequirement(
        context = appContext,
        requireWifi = initialSettings.defaultWifiOnly,
        allowedSsidsCsv = initialSettings.defaultAllowedSsids
      )
    )
  )
  val uiState: StateFlow<SyncAppUiState> = _uiState.asStateFlow()
  val debugLogs: StateFlow<List<DebugLogEntry>> = DebugLogger.entries

  init {
    DebugLogger.info("AppInit", "Folder Copy initialized (${_uiState.value.profiles.size} profiles, ${_uiState.value.schedules.size} schedules).")
  }

  // --- Tab & Environment Refresh ---

  fun selectTab(tab: AppTab) {
    _uiState.update { it.copy(selectedTab = tab, backupMessage = null) }
  }

  fun refreshEnvironment() {
    val s = _uiState.value.settings
    val wifi = WifiNetworkChecker.verifyWifiRequirement(
      context = appContext,
      requireWifi = s.defaultWifiOnly,
      allowedSsidsCsv = s.defaultAllowedSsids
    )
    _uiState.update {
      it.copy(
        detectedMounts = ProfileStore.detectMountedShares(),
        wifiStatus = wifi
      )
    }
  }

  // --- Profile Management (Multiple Sources + Excluded Folders + Single Destination) ---

  fun startCreateProfile() {
    val s = _uiState.value.settings
    val detectedSsid = WifiNetworkChecker.getCurrentWifiSsid(appContext)
      ?: _uiState.value.wifiStatus.currentSsid
      ?: ""
    val defaultMount = _uiState.value.detectedMounts.firstOrNull { !it.startsWith("/storage/emulated/0") }
      ?: "/mnt/nfs/nas_share"
    val defaultSources = if (BuildConfig.ALLOW_DIRECT_PATHS) {
      listOf(
        FolderEndpoint(
          mode = StorageMode.DIRECT_PATH,
          pathOrUri = "/storage/emulated/0/DCIM/Camera",
          displayName = "/storage/emulated/0/DCIM/Camera"
        )
      )
    } else {
      emptyList()
    }
    val defaultDestination = if (BuildConfig.ALLOW_DIRECT_PATHS) {
      FolderEndpoint(
        mode = StorageMode.DIRECT_PATH,
        pathOrUri = "$defaultMount/PhoneBackup",
        displayName = "$defaultMount/PhoneBackup"
      )
    } else {
      FolderEndpoint(
        mode = StorageMode.SAF_URI,
        pathOrUri = "",
        displayName = ""
      )
    }
    val blank = SyncProfile(
      id = UUID.randomUUID().toString(),
      name = "New Multi-Source Sync Profile",
      sources = defaultSources,
      excludedFolders = listOf(".thumbnails", "cache"),
      destination = defaultDestination,
      conflictPolicy = ConflictPolicy.SKIP_IF_IDENTICAL,
      includeSubfolders = true,
      skipHiddenFiles = true,
      wifiOnly = s.defaultWifiOnly,
      allowedWifiSsids = s.defaultAllowedSsids.ifBlank { detectedSsid },
      threadCount = s.defaultThreadCount,
    )
    _uiState.update {
      it.copy(editingProfile = blank, isCreatingNewProfile = true)
    }
  }

  fun startEditProfile(profile: SyncProfile) {
    _uiState.update { it.copy(editingProfile = profile, isCreatingNewProfile = false) }
  }

  fun dismissProfileEditor() {
    _uiState.update { it.copy(editingProfile = null, isCreatingNewProfile = false) }
  }

  fun saveEditedProfile(profile: SyncProfile) {
    val current = _uiState.value.profiles.toMutableList()
    val existingIdx = current.indexOfFirst { it.id == profile.id }
    if (existingIdx >= 0) {
      current[existingIdx] = profile
    } else {
      current.add(0, profile)
    }
    profileStore.saveProfiles(current)
    DebugLogger.info(
      "Profile",
      "Saved profile '${profile.name}' with ${profile.sources.size} source(s) and ${profile.excludedFolders.size} excluded folder rule(s)."
    )
    _uiState.update {
      it.copy(
        profiles = current,
        editingProfile = null,
        isCreatingNewProfile = false
      )
    }
  }

  fun deleteProfile(profileId: String) {
    val updated = _uiState.value.profiles.filterNot { it.id == profileId }
    profileStore.saveProfiles(updated)
    DebugLogger.info("Profile", "Deleted profile $profileId")
    _uiState.update { it.copy(profiles = updated) }
  }

  // --- Schedule Management (Multi-Profile Bundles & Recurring Rules) ---

  fun startCreateSchedule() {
    val allIds = _uiState.value.profiles.map { it.id }
    val blank = SyncSchedule(
      id = UUID.randomUUID().toString(),
      name = "Scheduled Backup Bundle",
      enabled = true,
      profileIds = allIds.take(2),
      frequency = ScheduleFrequency.DAILY_AT_TIME,
      intervalHours = 6,
      hourOfDay = 2,
      minuteOfHour = 0,
      daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
      wifiOnly = true,
      requireCharging = false,
      requireBatteryNotLow = true,
    )
    _uiState.update { it.copy(editingSchedule = blank, isCreatingNewSchedule = true) }
  }

  fun startEditSchedule(schedule: SyncSchedule) {
    _uiState.update { it.copy(editingSchedule = schedule, isCreatingNewSchedule = false) }
  }

  fun dismissScheduleEditor() {
    _uiState.update { it.copy(editingSchedule = null, isCreatingNewSchedule = false) }
  }

  fun saveEditedSchedule(schedule: SyncSchedule) {
    val current = _uiState.value.schedules.toMutableList()
    val idx = current.indexOfFirst { it.id == schedule.id }
    if (idx >= 0) {
      current[idx] = schedule
    } else {
      current.add(0, schedule)
    }
    profileStore.saveSchedules(current)
    ScheduleManager.syncAllWithWorkManager(appContext, current)
    DebugLogger.info("Schedule", "Saved schedule '${schedule.name}' (enabled=${schedule.enabled}, profiles=${schedule.profileIds.size})")
    _uiState.update {
      it.copy(
        schedules = current,
        editingSchedule = null,
        isCreatingNewSchedule = false
      )
    }
  }

  fun toggleScheduleEnabled(scheduleId: String, enabled: Boolean) {
    val current = _uiState.value.schedules.map { s ->
      if (s.id == scheduleId) s.copy(enabled = enabled) else s
    }
    profileStore.saveSchedules(current)
    ScheduleManager.syncAllWithWorkManager(appContext, current)
    _uiState.update { it.copy(schedules = current) }
  }

  fun deleteSchedule(scheduleId: String) {
    ScheduleManager.cancelScheduleWork(appContext, scheduleId)
    val updated = _uiState.value.schedules.filterNot { it.id == scheduleId }
    profileStore.saveSchedules(updated)
    _uiState.update { it.copy(schedules = updated) }
  }

  fun runScheduleBundleNow(schedule: SyncSchedule) {
    val targetProfiles = _uiState.value.profiles.filter { it.id in schedule.profileIds }
    if (targetProfiles.isEmpty()) return
    activeSyncJob?.cancel()
    activeSyncJob = viewModelScope.launch {
      val bufKb = _uiState.value.settings.bufferSizeKb
      var newTotal = 0
      var updTotal = 0
      var skipTotal = 0
      var errTotal = 0
      var byteTotal = 0L
      val startMs = System.currentTimeMillis()

      for (profile in targetProfiles) {
        val effectiveProfile = if (schedule.wifiOnly) profile.copy(wifiOnly = true) else profile
        val finalProgress = syncEngine.runSync(
          profile = effectiveProfile,
          dryRun = false,
          bufferSizeKb = bufKb,
          onProgress = { progress ->
            _uiState.update { state -> state.copy(activeProgress = progress) }
            if (_uiState.value.settings.showTaskNotifications) {
              NotificationHelper.showProgressNotification(
                context = appContext,
                profileName = "Bundle: ${schedule.name} (${profile.name})",
                progress = progress
              )
            }
          }
        )
        newTotal += finalProgress.copiedCount
        updTotal += finalProgress.overwrittenCount
        skipTotal += finalProgress.skippedCount
        errTotal += finalProgress.errorCount
        byteTotal += finalProgress.bytesTransferred

        val updatedProfiles = _uiState.value.profiles.map { item ->
          if (item.id == profile.id) {
            item.copy(
              lastSyncTimestamp = System.currentTimeMillis(),
              lastSyncSummary = finalProgress.statusMessage
            )
          } else {
            item
          }
        }
        profileStore.saveProfiles(updatedProfiles)
        _uiState.update { it.copy(profiles = updatedProfiles) }
      }

      NotificationHelper.cancelProgressNotification(appContext)
      val durationSec = ((System.currentTimeMillis() - startMs) / 1000).coerceAtLeast(1)
      val bundleResult = "Bundle finished: $newTotal new, $updTotal updated, $skipTotal skipped" +
        if (errTotal > 0) ", $errTotal errors" else ""

      if (_uiState.value.settings.showTaskNotifications) {
        NotificationHelper.showTaskSummaryNotification(
          context = appContext,
          profileName = "Bundle: ${schedule.name}",
          status = if (errTotal > 0) TransferStatus.FAILED else TransferStatus.COMPLETED,
          isDryRun = false,
          copiedCount = newTotal,
          overwrittenCount = updTotal,
          renamedCount = 0,
          skippedCount = skipTotal,
          excludedCount = 0,
          errorCount = errTotal,
          totalBytes = byteTotal,
          elapsedMs = System.currentTimeMillis() - startMs,
        )
      }

      val updatedSchedules = _uiState.value.schedules.map { s ->
        if (s.id == schedule.id) {
          s.copy(
            lastRunTimestamp = System.currentTimeMillis(),
            lastRunResult = bundleResult
          )
        } else {
          s
        }
      }
      profileStore.saveSchedules(updatedSchedules)
      _uiState.update { it.copy(schedules = updatedSchedules) }
    }
  }

  // --- Execution of Single Profile or All Profiles ---

  fun promptConflictAndSync(profile: SyncProfile) {
    _uiState.update { it.copy(promptConflictForProfile = profile) }
  }

  fun dismissConflictPrompt() {
    _uiState.update { it.copy(promptConflictForProfile = null) }
  }

  fun runProfileSync(
    profile: SyncProfile,
    dryRun: Boolean,
    conflictOverride: ConflictPolicy? = null,
    ignoreWifiCheck: Boolean = false,
  ) {
    _uiState.update { it.copy(promptConflictForProfile = null) }
    activeSyncJob?.cancel()
    activeSyncJob = viewModelScope.launch {
      val startMs = System.currentTimeMillis()
      var lastNotificationMs = 0L
      val finalProgress = syncEngine.runSync(
        profile = profile,
        dryRun = dryRun,
        conflictOverride = conflictOverride,
        ignoreWifiCheck = ignoreWifiCheck,
        bufferSizeKb = _uiState.value.settings.bufferSizeKb,
        autoTune = _uiState.value.settings.autoTuneTransfers,
        onProgress = { progress ->
          _uiState.update { state -> state.copy(activeProgress = progress) }
          val now = System.currentTimeMillis()
          if (_uiState.value.settings.showTaskNotifications && (now - lastNotificationMs >= 1000L || !progress.isRunning)) {
            lastNotificationMs = now
            NotificationHelper.showProgressNotification(
              context = appContext,
              profileName = profile.name,
              progress = progress
            )
          }
        }
      )
      NotificationHelper.cancelProgressNotification(appContext)
      val durationSec = ((System.currentTimeMillis() - startMs) / 1000).coerceAtLeast(1)

      if (_uiState.value.settings.showTaskNotifications) {
        NotificationHelper.showTaskSummaryNotification(
          context = appContext,
          profileName = profile.name,
          progress = finalProgress
        )
      }

      if (!dryRun) {
        val updatedProfiles = _uiState.value.profiles.map { item ->
          if (item.id == profile.id) {
            item.copy(
              lastSyncTimestamp = System.currentTimeMillis(),
              lastSyncSummary = finalProgress.statusMessage
            )
          } else {
            item
          }
        }
        profileStore.saveProfiles(updatedProfiles)
        _uiState.update { it.copy(profiles = updatedProfiles) }
      }
    }
  }

  fun syncAllProfiles() {
    val list = _uiState.value.profiles
    if (list.isEmpty()) return
    activeSyncJob?.cancel()
    activeSyncJob = viewModelScope.launch {
      val bufKb = _uiState.value.settings.bufferSizeKb
      var grandCopied = 0
      var grandUpdated = 0
      var grandSkipped = 0
      var grandErrors = 0
      var grandBytes = 0L
      val startMs = System.currentTimeMillis()

      for (profile in list) {
        val finalProgress = syncEngine.runSync(
          profile = profile,
          dryRun = false,
          bufferSizeKb = bufKb,
          onProgress = { progress ->
            _uiState.update { state -> state.copy(activeProgress = progress) }
            if (_uiState.value.settings.showTaskNotifications) {
              NotificationHelper.showProgressNotification(
                context = appContext,
                profileName = "Sync All (${profile.name})",
                progress = progress
              )
            }
          }
        )
        grandCopied += finalProgress.copiedCount
        grandUpdated += finalProgress.overwrittenCount
        grandSkipped += finalProgress.skippedCount
        grandErrors += finalProgress.errorCount
        grandBytes += finalProgress.bytesTransferred

        val updatedProfiles = _uiState.value.profiles.map { item ->
          if (item.id == profile.id) {
            item.copy(
              lastSyncTimestamp = System.currentTimeMillis(),
              lastSyncSummary = finalProgress.statusMessage
            )
          } else {
            item
          }
        }
        profileStore.saveProfiles(updatedProfiles)
        _uiState.update { it.copy(profiles = updatedProfiles) }
      }

      NotificationHelper.cancelProgressNotification(appContext)
      val durationSec = ((System.currentTimeMillis() - startMs) / 1000).coerceAtLeast(1)

      if (_uiState.value.settings.showTaskNotifications) {
        NotificationHelper.showTaskSummaryNotification(
          context = appContext,
          profileName = "Sync All (${list.size} Profiles)",
          status = if (grandErrors > 0) TransferStatus.FAILED else TransferStatus.COMPLETED,
          isDryRun = false,
          copiedCount = grandCopied,
          overwrittenCount = grandUpdated,
          renamedCount = 0,
          skippedCount = grandSkipped,
          excludedCount = 0,
          errorCount = grandErrors,
          totalBytes = grandBytes,
          elapsedMs = System.currentTimeMillis() - startMs,
        )
      }
    }
  }

  fun cancelActiveSync() {
    activeSyncJob?.cancel()
    activeSyncJob = null
    NotificationHelper.cancelProgressNotification(appContext)
    DebugLogger.warn("SyncEngine", "Transfer cancelled by user.")
    _uiState.update { state ->
      state.copy(
        activeProgress = state.activeProgress.copy(
          status = TransferStatus.CANCELLED,
          isRunning = false,
          statusMessage = "Transfer cancelled by user."
        )
      )
    }
  }

  // --- Global Settings & Encrypted Backup Import/Export ---

  fun updateSettings(newSettings: AppSettings) {
    profileStore.saveSettings(newSettings)
    val wifi = WifiNetworkChecker.verifyWifiRequirement(
      context = appContext,
      requireWifi = newSettings.defaultWifiOnly,
      allowedSsidsCsv = newSettings.defaultAllowedSsids
    )
    _uiState.update { it.copy(settings = newSettings, wifiStatus = wifi) }
  }

  fun exportSettingsPayload(password: String): String {
    return runCatching {
      val payload = profileStore.exportAllToJson(password)
      val mode = if (password.isNotBlank()) "AES-256-GCM Encrypted" else "Plain JSON"
      DebugLogger.info("Backup", "Exported settings backup ($mode).")
      _uiState.update { it.copy(backupMessage = "Export generated ($mode, ${payload.length} chars).") }
      payload
    }.getOrElse { e ->
      val err = "Export failed: ${e.message}"
      DebugLogger.error("Backup", err)
      _uiState.update { it.copy(backupMessage = err) }
      ""
    }
  }

  /**
   * Saves all profiles, schedules, and settings into a single file at [targetUri] chosen by the user.
   */
  fun exportSettingsToUri(targetUri: Uri, password: String): String {
    return runCatching {
      val payload = profileStore.exportAllToJson(password)
      appContext.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
        out.write(payload.toByteArray(Charsets.UTF_8))
        out.flush()
      } ?: throw IllegalStateException("Cannot open selected file for writing.")

      val mode = if (password.isNotBlank()) "AES-256-GCM Encrypted" else "Plain JSON"
      val fileName = DocumentFile.fromSingleUri(appContext, targetUri)?.name ?: targetUri.lastPathSegment ?: "backup.json"
      val msg = "Saved single backup file '$fileName' ($mode)."
      DebugLogger.info("Backup", msg)
      _uiState.update { it.copy(backupMessage = msg) }
      payload
    }.getOrElse { e ->
      val err = "Failed to save backup file: ${e.message}"
      DebugLogger.error("Backup", err)
      _uiState.update { it.copy(backupMessage = err) }
      ""
    }
  }

  /**
   * Saves all profiles, schedules, and settings into a single file at a direct filesystem [filePath].
   */
  fun exportSettingsToFilePath(filePath: String, password: String): String {
    return runCatching {
      val payload = profileStore.exportAllToJson(password)
      val file = java.io.File(filePath.trim())
      file.parentFile?.mkdirs()
      file.writeText(payload, Charsets.UTF_8)
      val mode = if (password.isNotBlank()) "AES-256-GCM Encrypted" else "Plain JSON"
      val msg = "Saved single backup file to '${file.absolutePath}' ($mode)."
      DebugLogger.info("Backup", msg)
      _uiState.update { it.copy(backupMessage = msg) }
      payload
    }.getOrElse { e ->
      val err = "Failed to save to path '$filePath': ${e.message}"
      DebugLogger.error("Backup", err)
      _uiState.update { it.copy(backupMessage = err) }
      ""
    }
  }

  /**
   * Imports and appends (or replaces) profiles and schedules from one or multiple selected backup files.
   */
  fun importSettingsFromUris(uris: List<Uri>, password: String, append: Boolean = true) {
    if (uris.isEmpty()) return
    runCatching {
      var latestProfiles = _uiState.value.profiles
      var latestSchedules = _uiState.value.schedules
      var latestSettings = _uiState.value.settings
      var filesImported = 0

      uris.forEachIndexed { index, uri ->
        val content = appContext.contentResolver.openInputStream(uri)?.use { input ->
          input.bufferedReader(Charsets.UTF_8).readText()
        } ?: throw IllegalStateException("Cannot read selected file: $uri")

        // When importing multiple files in a batch: if append=false, only the first file replaces, and subsequent files in the batch append!
        val effectiveAppend = if (index == 0) append else true
        val (profiles, schedules, settings) = profileStore.importFromJson(
          rawBackup = content,
          password = password,
          append = effectiveAppend
        )
        latestProfiles = profiles
        latestSchedules = schedules
        latestSettings = settings
        filesImported++
      }

      ScheduleManager.syncAllWithWorkManager(appContext, latestSchedules)
      val modeWord = if (append) "Appended" else "Imported"
      val msg = "$modeWord $filesImported file(s): total ${latestProfiles.size} profile(s) & ${latestSchedules.size} schedule(s) active."
      _uiState.update {
        it.copy(
          profiles = latestProfiles,
          schedules = latestSchedules,
          settings = latestSettings,
          backupMessage = msg
        )
      }
    }.onFailure { e ->
      val err = "Multi-file import failed: ${e.message}"
      DebugLogger.error("Backup", err)
      _uiState.update { it.copy(backupMessage = err) }
    }
  }

  fun importSettingsPayload(rawPayload: String, password: String, append: Boolean = true) {
    runCatching {
      val (profiles, schedules, settings) = profileStore.importFromJson(rawPayload, password, append = append)
      ScheduleManager.syncAllWithWorkManager(appContext, schedules)
      val actionWord = if (append) "Appended" else "Replaced with"
      _uiState.update {
        it.copy(
          profiles = profiles,
          schedules = schedules,
          settings = settings,
          backupMessage = "$actionWord backup: now ${profiles.size} profile(s) and ${schedules.size} schedule(s) saved!"
        )
      }
    }.onFailure { e ->
      val err = "Import failed: ${e.message}"
      DebugLogger.error("Backup", err)
      _uiState.update { it.copy(backupMessage = err) }
    }
  }

  fun clearDebugLogs() {
    DebugLogger.clear()
  }

  // --- SAF URI Resolution ---

  fun resolveSafEndpoint(uri: Uri): FolderEndpoint {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching {
      appContext.contentResolver.takePersistableUriPermission(uri, flags)
    }
    val doc = DocumentFile.fromTreeUri(appContext, uri)
    val readableName = doc?.name ?: uri.lastPathSegment ?: uri.toString()
    return FolderEndpoint(
      mode = StorageMode.SAF_URI,
      pathOrUri = uri.toString(),
      displayName = readableName
    )
  }
}
