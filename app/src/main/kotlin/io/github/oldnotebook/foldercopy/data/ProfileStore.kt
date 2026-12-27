package io.github.oldnotebook.foldercopy.data

import android.content.Context
import io.github.oldnotebook.foldercopy.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

/**
 * Manages persistence of [SyncProfile] bundles, [SyncSchedule] items, and [AppSettings]
 * in SharedPreferences, and handles full JSON / AES-256-GCM encrypted backup import & export.
 */
class ProfileStore(private val context: Context) {
  private val prefs = context.getSharedPreferences("folder_copy_profiles_prefs_v2", Context.MODE_PRIVATE)

  // --- Sync Profiles Persistence ---

  fun loadProfiles(): List<SyncProfile> {
    val raw = prefs.getString(KEY_PROFILES, null) ?: return defaultSampleProfiles()
    return try {
      val array = JSONArray(raw)
      val list = mutableListOf<SyncProfile>()
      for (i in 0 until array.length()) {
        list.add(array.getJSONObject(i).toSyncProfile())
      }
      list
    } catch (_: Exception) {
      defaultSampleProfiles()
    }
  }

  fun saveProfiles(profiles: List<SyncProfile>) {
    val array = JSONArray()
    profiles.forEach { array.put(it.toJson()) }
    prefs.edit().putString(KEY_PROFILES, array.toString()).apply()
  }

  // --- Sync Schedules Persistence ---

  fun loadSchedules(): List<SyncSchedule> {
    val raw = prefs.getString(KEY_SCHEDULES, null) ?: return defaultSampleSchedules()
    return try {
      val array = JSONArray(raw)
      val list = mutableListOf<SyncSchedule>()
      for (i in 0 until array.length()) {
        list.add(array.getJSONObject(i).toSyncSchedule())
      }
      list
    } catch (_: Exception) {
      defaultSampleSchedules()
    }
  }

  fun saveSchedules(schedules: List<SyncSchedule>) {
    val array = JSONArray()
    schedules.forEach { array.put(it.toJson()) }
    prefs.edit().putString(KEY_SCHEDULES, array.toString()).apply()
  }

  // --- Global App Settings Persistence ---

  fun loadSettings(): AppSettings {
    val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
    return try {
      JSONObject(raw).toAppSettings()
    } catch (_: Exception) {
      AppSettings()
    }
  }

  fun saveSettings(settings: AppSettings) {
    DebugLogger.isDebugEnabled = settings.debugLoggingEnabled
    DebugLogger.purgeOldLogFiles(context, settings.logRetentionDays)
    prefs.edit().putString(KEY_SETTINGS, settings.toJson().toString()).apply()
  }

  // --- Full Settings & Profiles Export / Import (with optional AES-256-GCM encryption) ---

  /**
   * Exports all saved profiles, schedules, and app settings into a JSON payload,
   * optionally encrypted with [password] using AES-256-GCM.
   */
  fun exportAllToJson(password: String = ""): String {
    val profiles = loadProfiles()
    val schedules = loadSchedules()
    val settings = loadSettings()

    val root = JSONObject().apply {
      put("encrypted", false)
      put("schemaVersion", 2)
      put("exportedAt", System.currentTimeMillis())
      put("settings", settings.toJson())
      put("profiles", JSONArray().apply { profiles.forEach { put(it.toJson()) } })
      put("schedules", JSONArray().apply { schedules.forEach { put(it.toJson()) } })
    }
    val plainJson = root.toString(2)
    return BackupCrypto.encryptBackup(plainJson, password)
  }

  /**
   * Imports profiles, schedules, and app settings from a backup string (decrypting first if needed).
   * When [append] is true (default), imported profiles and schedules are appended to the current lists
   * instead of replacing existing profiles.
   */
  fun importFromJson(
    rawBackup: String,
    password: String = "",
    append: Boolean = true,
  ): Triple<List<SyncProfile>, List<SyncSchedule>, AppSettings> {
    val decryptedJson = BackupCrypto.decryptBackup(rawBackup, password)
    val root = JSONObject(decryptedJson)

    val settings = root.optJSONObject("settings")?.toAppSettings() ?: loadSettings()
    val importedProfiles = mutableListOf<SyncProfile>()
    root.optJSONArray("profiles")?.let { arr ->
      for (i in 0 until arr.length()) {
        importedProfiles.add(arr.getJSONObject(i).toSyncProfile())
      }
    }
    val importedSchedules = mutableListOf<SyncSchedule>()
    root.optJSONArray("schedules")?.let { arr ->
      for (i in 0 until arr.length()) {
        importedSchedules.add(arr.getJSONObject(i).toSyncSchedule())
      }
    }

    val finalProfiles = if (append) {
      val merged = loadProfiles().toMutableList()
      for (incoming in importedProfiles) {
        val collisionIdx = merged.indexOfFirst { it.id == incoming.id }
        if (collisionIdx >= 0) {
          // If same content/name, update in place; otherwise append with a distinct ID so nothing is lost
          if (merged[collisionIdx].name == incoming.name) {
            merged[collisionIdx] = incoming
          } else {
            merged.add(incoming.copy(id = "${incoming.id}_${System.currentTimeMillis()}"))
          }
        } else {
          merged.add(incoming)
        }
      }
      merged
    } else {
      importedProfiles
    }

    val finalSchedules = if (append) {
      val merged = loadSchedules().toMutableList()
      for (incoming in importedSchedules) {
        val collisionIdx = merged.indexOfFirst { it.id == incoming.id }
        if (collisionIdx >= 0) {
          if (merged[collisionIdx].name == incoming.name) {
            merged[collisionIdx] = incoming
          } else {
            merged.add(incoming.copy(id = "${incoming.id}_${System.currentTimeMillis()}"))
          }
        } else {
          merged.add(incoming)
        }
      }
      merged
    } else {
      importedSchedules
    }

    saveSettings(settings)
    saveProfiles(finalProfiles)
    saveSchedules(finalSchedules)
    DebugLogger.info(
      "Backup",
      "Imported ${importedProfiles.size} profile(s) and ${importedSchedules.size} schedule(s) (append=$append, total profiles=${finalProfiles.size})."
    )
    return Triple(finalProfiles, finalSchedules, settings)
  }

  // --- Starter Defaults ---

  private fun defaultSampleProfiles(): List<SyncProfile> {
    if (!BuildConfig.ALLOW_DIRECT_PATHS) {
      return emptyList()
    }
    val externalMount = detectMountedShares().firstOrNull {
      !it.startsWith("/storage/emulated/0") && File(it).canWrite()
    }
    val detectedNfsMount = externalMount ?: "/storage/emulated/0/NAS_Mount_Share"
    return listOf(
      SyncProfile(
        id = "profile-media-bundle",
        name = "Phone Media & Docs -> NAS Share",
        sources = listOf(
          FolderEndpoint(
            mode = StorageMode.DIRECT_PATH,
            pathOrUri = "/storage/emulated/0/DCIM/Camera",
            displayName = "/storage/emulated/0/DCIM/Camera"
          ),
          FolderEndpoint(
            mode = StorageMode.DIRECT_PATH,
            pathOrUri = "/storage/emulated/0/Pictures",
            displayName = "/storage/emulated/0/Pictures"
          ),
          FolderEndpoint(
            mode = StorageMode.DIRECT_PATH,
            pathOrUri = "/storage/emulated/0/Documents",
            displayName = "/storage/emulated/0/Documents"
          )
        ),
        excludedFolders = listOf(".thumbnails", "cache", "temp"),
        destination = FolderEndpoint(
          mode = StorageMode.DIRECT_PATH,
          pathOrUri = "$detectedNfsMount/PhoneBackup",
          displayName = "NFS ($detectedNfsMount/PhoneBackup)"
        ),
        conflictPolicy = ConflictPolicy.SKIP_IF_IDENTICAL,
        includeSubfolders = true,
        skipHiddenFiles = true,
        wifiOnly = true,
        allowedWifiSsids = "",
        threadCount = 4,
        lastSyncTimestamp = null,
        lastSyncSummary = "Creates Camera/, Pictures/, Documents/ inside destination"
      ),
      SyncProfile(
        id = "profile-downloads",
        name = "Downloads Archive -> NAS Share",
        sources = listOf(
          FolderEndpoint(
            mode = StorageMode.DIRECT_PATH,
            pathOrUri = "/storage/emulated/0/Download",
            displayName = "/storage/emulated/0/Download"
          )
        ),
        excludedFolders = listOf(".thumbnails", "tmp"),
        destination = FolderEndpoint(
          mode = StorageMode.DIRECT_PATH,
          pathOrUri = "$detectedNfsMount/DownloadsBackup",
          displayName = "NFS ($detectedNfsMount/DownloadsBackup)"
        ),
        conflictPolicy = ConflictPolicy.SKIP_IF_IDENTICAL,
        includeSubfolders = true,
        skipHiddenFiles = true,
        wifiOnly = true,
        allowedWifiSsids = "",
        threadCount = 4,
        lastSyncTimestamp = null,
        lastSyncSummary = "Ready to sync on Wi-Fi"
      )
    )
  }

  private fun defaultSampleSchedules(): List<SyncSchedule> =
    listOf(
      SyncSchedule(
        id = "schedule-nightly-bundle",
        name = "Nightly Full Backup Bundle",
        enabled = false,
        profileIds = listOf("profile-media-bundle", "profile-downloads"),
        frequency = ScheduleFrequency.DAILY_AT_TIME,
        intervalHours = 24,
        hourOfDay = 2,
        minuteOfHour = 0,
        daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
        wifiOnly = true,
        requireCharging = true,
        requireBatteryNotLow = true,
        lastRunTimestamp = null,
        lastRunResult = "Disabled — enable to run nightly at 02:00 AM on Wi-Fi"
      )
    )

  // --- JSON Serialization Helpers ---

  private fun SyncProfile.toJson(): JSONObject =
    JSONObject().apply {
      put("id", id)
      put("name", name)
      put(
        "sources",
        JSONArray().apply {
          sources.forEach { src ->
            put(
              JSONObject().apply {
                put("mode", src.mode.name)
                put("pathOrUri", src.pathOrUri)
                put("displayName", src.displayName)
              }
            )
          }
        }
      )
      put("excludedFolders", JSONArray().apply { excludedFolders.forEach { put(it) } })
      put("destMode", destination.mode.name)
      put("destPathOrUri", destination.pathOrUri)
      put("destDisplayName", destination.displayName)
      put("conflictPolicy", conflictPolicy.name)
      put("includeSubfolders", includeSubfolders)
      put("skipHiddenFiles", skipHiddenFiles)
      put("createDestinationSubfolder", createDestinationSubfolder)
      put("wifiOnly", wifiOnly)
      put("allowedWifiSsids", allowedWifiSsids)
      put("threadCount", threadCount)
      if (lastSyncTimestamp != null) put("lastSyncTimestamp", lastSyncTimestamp)
      if (lastSyncSummary != null) put("lastSyncSummary", lastSyncSummary)
    }

  private fun JSONObject.toSyncProfile(): SyncProfile {
    val parsedSources = mutableListOf<FolderEndpoint>()
    optJSONArray("sources")?.let { arr ->
      for (i in 0 until arr.length()) {
        val sObj = arr.getJSONObject(i)
        val mode = runCatching { StorageMode.valueOf(sObj.getString("mode")) }.getOrDefault(StorageMode.DIRECT_PATH)
        parsedSources.add(
          FolderEndpoint(
            mode = mode,
            pathOrUri = sObj.getString("pathOrUri"),
            displayName = sObj.optString("displayName", sObj.getString("pathOrUri"))
          )
        )
      }
    }
    if (parsedSources.isEmpty() && has("sourcePathOrUri")) {
      val sMode = runCatching { StorageMode.valueOf(optString("sourceMode")) }.getOrDefault(StorageMode.DIRECT_PATH)
      parsedSources.add(
        FolderEndpoint(
          mode = sMode,
          pathOrUri = getString("sourcePathOrUri"),
          displayName = optString("sourceDisplayName", getString("sourcePathOrUri"))
        )
      )
    }

    val excluded = mutableListOf<String>()
    optJSONArray("excludedFolders")?.let { arr ->
      for (i in 0 until arr.length()) {
        val v = arr.optString(i).trim()
        if (v.isNotEmpty()) excluded.add(v)
      }
    }

    val destMode = runCatching { StorageMode.valueOf(getString("destMode")) }.getOrDefault(StorageMode.SAF_URI)
    val policy = runCatching { ConflictPolicy.valueOf(getString("conflictPolicy")) }.getOrDefault(ConflictPolicy.SKIP_IF_IDENTICAL)

    return SyncProfile(
      id = getString("id"),
      name = getString("name"),
      sources = parsedSources,
      excludedFolders = excluded,
      destination = FolderEndpoint(
        mode = destMode,
        pathOrUri = getString("destPathOrUri"),
        displayName = optString("destDisplayName", getString("destPathOrUri"))
      ),
      conflictPolicy = policy,
      includeSubfolders = optBoolean("includeSubfolders", true),
      skipHiddenFiles = optBoolean("skipHiddenFiles", true),
      createDestinationSubfolder = optBoolean("createDestinationSubfolder", false),
      wifiOnly = optBoolean("wifiOnly", true),
      allowedWifiSsids = optString("allowedWifiSsids", ""),
      threadCount = optInt("threadCount", DeviceCapabilities.defaultRecommendedThreads)
        .coerceIn(1, DeviceCapabilities.maxAvailableThreads),
      lastSyncTimestamp = if (has("lastSyncTimestamp")) getLong("lastSyncTimestamp") else null,
      lastSyncSummary = if (has("lastSyncSummary")) getString("lastSyncSummary") else null,
    )
  }

  private fun SyncSchedule.toJson(): JSONObject =
    JSONObject().apply {
      put("id", id)
      put("name", name)
      put("enabled", enabled)
      put("profileIds", JSONArray().apply { profileIds.forEach { put(it) } })
      put("frequency", frequency.name)
      put("intervalHours", intervalHours)
      put("hourOfDay", hourOfDay)
      put("minuteOfHour", minuteOfHour)
      put("daysOfWeek", JSONArray().apply { daysOfWeek.forEach { put(it) } })
      put("wifiOnly", wifiOnly)
      put("requireCharging", requireCharging)
      put("requireBatteryNotLow", requireBatteryNotLow)
      if (lastRunTimestamp != null) put("lastRunTimestamp", lastRunTimestamp)
      if (lastRunResult != null) put("lastRunResult", lastRunResult)
    }

  private fun JSONObject.toSyncSchedule(): SyncSchedule {
    val pIds = mutableListOf<String>()
    optJSONArray("profileIds")?.let { arr ->
      for (i in 0 until arr.length()) {
        pIds.add(arr.getString(i))
      }
    }
    val days = mutableSetOf<Int>()
    optJSONArray("daysOfWeek")?.let { arr ->
      for (i in 0 until arr.length()) {
        days.add(arr.getInt(i))
      }
    }
    val freq = runCatching { ScheduleFrequency.valueOf(optString("frequency")) }
      .getOrDefault(ScheduleFrequency.DAILY_AT_TIME)

    return SyncSchedule(
      id = getString("id"),
      name = getString("name"),
      enabled = optBoolean("enabled", true),
      profileIds = pIds,
      frequency = freq,
      intervalHours = optInt("intervalHours", 6).coerceAtLeast(1),
      hourOfDay = optInt("hourOfDay", 2).coerceIn(0, 23),
      minuteOfHour = optInt("minuteOfHour", 0).coerceIn(0, 59),
      daysOfWeek = if (days.isEmpty()) setOf(1, 2, 3, 4, 5, 6, 7) else days,
      wifiOnly = optBoolean("wifiOnly", true),
      requireCharging = optBoolean("requireCharging", false),
      requireBatteryNotLow = optBoolean("requireBatteryNotLow", true),
      lastRunTimestamp = if (has("lastRunTimestamp")) getLong("lastRunTimestamp") else null,
      lastRunResult = if (has("lastRunResult")) getString("lastRunResult") else null,
    )
  }

  private fun AppSettings.toJson(): JSONObject =
    JSONObject().apply {
      put("themeMode", themeMode.name)
      put("language", language.name)
      put("defaultWifiOnly", defaultWifiOnly)
      put("defaultAllowedSsids", defaultAllowedSsids)
      put("defaultThreadCount", defaultThreadCount)
      put("bufferSizeKb", bufferSizeKb)
      put("autoTuneTransfers", autoTuneTransfers)
      put("debugLoggingEnabled", debugLoggingEnabled)
      put("logRetentionDays", logRetentionDays)
      put("showTaskNotifications", showTaskNotifications)
    }

  private fun JSONObject.toAppSettings(): AppSettings {
    val theme = runCatching { ThemeMode.valueOf(optString("themeMode")) }.getOrDefault(ThemeMode.DARK)
    val lang = runCatching { AppLanguage.valueOf(optString("language")) }.getOrDefault(AppLanguage.SYSTEM)
    val retention = optInt("logRetentionDays", 1).let { days ->
      if (days in listOf(1, 7, 14, 30)) days else 1
    }
    return AppSettings(
      themeMode = theme,
      language = lang,
      defaultWifiOnly = optBoolean("defaultWifiOnly", true),
      defaultAllowedSsids = optString("defaultAllowedSsids", ""),
      defaultThreadCount = optInt("defaultThreadCount", DeviceCapabilities.defaultRecommendedThreads)
        .coerceIn(1, DeviceCapabilities.maxAvailableThreads),
      bufferSizeKb = optInt("bufferSizeKb", 256).coerceIn(64, 1024),
      autoTuneTransfers = optBoolean("autoTuneTransfers", true),
      debugLoggingEnabled = optBoolean("debugLoggingEnabled", false),
      logRetentionDays = retention,
      showTaskNotifications = optBoolean("showTaskNotifications", true),
    )
  }

  companion object {
    private const val KEY_PROFILES = "saved_sync_profiles_v2"
    private const val KEY_SCHEDULES = "saved_sync_schedules_v2"
    private const val KEY_SETTINGS = "saved_app_settings_v2"

    /**
     * Reads /proc/mounts and standard Android directories to discover mounted NFS/network shares
     * and network storage locations (e.g. mounts under /network storage/).
     */
    fun detectMountedShares(): List<String> {
      val mounts = linkedSetOf<String>()
      runCatching {
        BufferedReader(FileReader("/proc/mounts")).useLines { lines ->
          lines.forEach { line ->
            val parts = line.split("\\s+".toRegex())
            if (parts.size >= 3) {
              val mountPoint = parts[1].replace("\\040", " ")
              val fsType = parts[2].lowercase()
              val lowerMount = mountPoint.lowercase()
              if (
                fsType.contains("nfs") ||
                fsType.contains("cifs") ||
                fsType.contains("smb") ||
                lowerMount.contains("network storage") ||
                lowerMount.contains("network_storage") ||
                lowerMount.startsWith("/network") ||
                lowerMount.startsWith("/mnt/nfs") ||
                lowerMount.startsWith("/mnt/share") ||
                lowerMount.startsWith("/mnt/pass_through") ||
                lowerMount.startsWith("/mnt/media_rw") ||
                (mountPoint.startsWith("/storage/") && mountPoint != "/storage/emulated" && !mountPoint.startsWith("/storage/self"))
              ) {
                mounts.add(mountPoint)
              }
            }
          }
        }
      }
      val potentialRoots = listOf(
        "/network storage",
        "/network_storage",
        "/mnt/network storage",
        "/mnt/network_storage",
        "/storage/network storage",
        "/storage/network_storage",
        "/mnt/nfs",
        "/mnt/share",
        "/mnt/pass_through"
      )
      potentialRoots.forEach { rootPath ->
        val rootDir = File(rootPath)
        if (rootDir.exists()) {
          mounts.add(rootDir.absolutePath)
          runCatching {
            rootDir.listFiles()?.filter { it.isDirectory }?.forEach { sub ->
              mounts.add(sub.absolutePath)
              sub.listFiles()?.filter { it.isDirectory }?.forEach { subsub ->
                mounts.add(subsub.absolutePath)
              }
            }
          }
        }
      }
      val commonDirs = listOf(
        "/storage/emulated/0",
        "/storage/emulated/0/DCIM/Camera",
        "/storage/emulated/0/Download",
        "/storage/emulated/0/Documents",
        "/storage/emulated/0/Pictures",
      )
      commonDirs.forEach { path ->
        if (File(path).exists()) {
          mounts.add(path)
        }
      }
      return mounts.toList()
    }
  }
}
