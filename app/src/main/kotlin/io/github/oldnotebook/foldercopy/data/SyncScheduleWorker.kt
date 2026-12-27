package io.github.oldnotebook.foldercopy.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Background [CoroutineWorker] executed by AndroidX WorkManager to run a scheduled bundle
 * of [SyncProfile] transfers automatically when constraints (Wi-Fi, charging, battery) are met.
 */
class SyncScheduleWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val scheduleId = inputData.getString(KEY_SCHEDULE_ID) ?: return Result.failure()
    val store = ProfileStore(applicationContext)
    val settings = store.loadSettings()
    DebugLogger.isDebugEnabled = settings.debugLoggingEnabled
    DebugLogger.init(applicationContext, settings.logRetentionDays)

    val schedules = store.loadSchedules().toMutableList()
    val scheduleIndex = schedules.indexOfFirst { it.id == scheduleId }
    if (scheduleIndex < 0) return Result.success()

    val schedule = schedules[scheduleIndex]
    if (!schedule.enabled) return Result.success()

    // Verify day-of-week filter for weekly schedules
    if (schedule.frequency == ScheduleFrequency.WEEKLY_ON_DAYS) {
      val cal = Calendar.getInstance()
      val dayIso = when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 1
      }
      if (dayIso !in schedule.daysOfWeek) {
        DebugLogger.debug("Scheduler", "Skipping '${schedule.name}': today (day=$dayIso) is not in selected days.")
        return Result.success()
      }
    }

    val allProfiles = store.loadProfiles().toMutableList()
    val targetProfiles = allProfiles.filter { it.id in schedule.profileIds }
    if (targetProfiles.isEmpty()) {
      DebugLogger.warn("Scheduler", "Schedule '${schedule.name}' has no valid profiles attached.")
      return Result.success()
    }

    DebugLogger.info(
      "Scheduler",
      "Running scheduled bundle '${schedule.name}' (${targetProfiles.size} profile(s))"
    )

    val engine = FolderCopyEngine(applicationContext)
    var totalNew = 0
    var totalUpdated = 0
    var totalSkipped = 0
    var totalErrors = 0
    val failureDetails = mutableListOf<String>()

    for (profile in targetProfiles) {
      val effectiveProfile = if (schedule.wifiOnly) profile.copy(wifiOnly = true) else profile
      val result = engine.runSync(
        profile = effectiveProfile,
        dryRun = false,
        bufferSizeKb = settings.bufferSizeKb,
        autoTune = settings.autoTuneTransfers,
        onProgress = {}
      )
      totalNew += result.copiedCount
      totalUpdated += result.overwrittenCount
      totalSkipped += result.skippedCount
      totalErrors += result.errorCount

      if (result.errorCount > 0 || result.status == TransferStatus.FAILED) {
        failureDetails.add("${profile.name}: ${result.statusMessage}")
        DebugLogger.error("Scheduler", "Profile '${profile.name}' failed: ${result.statusMessage}")
      }

      val pIdx = allProfiles.indexOfFirst { it.id == profile.id }
      if (pIdx >= 0) {
        allProfiles[pIdx] = allProfiles[pIdx].copy(
          lastSyncTimestamp = System.currentTimeMillis(),
          lastSyncSummary = "[Scheduled] ${result.statusMessage}"
        )
      }
    }
    store.saveProfiles(allProfiles)

    val summary = if (totalErrors > 0 && failureDetails.isNotEmpty()) {
      "Failed (${failureDetails.joinToString("; ")}): $totalNew new, $totalUpdated updated, $totalSkipped skipped, $totalErrors errors"
    } else {
      "Ran ${targetProfiles.size} profile(s): $totalNew new, $totalUpdated updated, $totalSkipped skipped" +
        if (totalErrors > 0) ", $totalErrors errors" else ""
    }
    schedules[scheduleIndex] = schedule.copy(
      lastRunTimestamp = System.currentTimeMillis(),
      lastRunResult = summary
    )
    store.saveSchedules(schedules)

    if (settings.showTaskNotifications) {
      NotificationHelper.showTaskSummaryNotification(
        context = applicationContext,
        profileName = "Scheduled: ${schedule.name}",
        status = if (totalErrors > 0) TransferStatus.FAILED else TransferStatus.COMPLETED,
        isDryRun = false,
        copiedCount = totalNew,
        overwrittenCount = totalUpdated,
        renamedCount = 0,
        skippedCount = totalSkipped,
        excludedCount = 0,
        errorCount = totalErrors,
        totalBytes = 0L,
        elapsedMs = 0L,
      )
    }

    return Result.success()
  }

  companion object {
    const val KEY_SCHEDULE_ID = "schedule_id"
  }
}

/**
 * Synchronizes user-configured [SyncSchedule] items with AndroidX [WorkManager].
 */
object ScheduleManager {
  private const val WORK_PREFIX = "folder_copy_schedule_"

  /**
   * Registers or updates all enabled schedules in [WorkManager], and cancels disabled ones.
   */
  fun syncAllWithWorkManager(context: Context, schedules: List<SyncSchedule>) {
    val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return

    schedules.forEach { schedule ->
      val uniqueWorkName = "$WORK_PREFIX${schedule.id}"
      if (!schedule.enabled || schedule.profileIds.isEmpty()) {
        wm.cancelUniqueWork(uniqueWorkName)
      } else {
        val constraints = Constraints.Builder()
          .setRequiredNetworkType(if (schedule.wifiOnly) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED)
          .setRequiresCharging(schedule.requireCharging)
          .setRequiresBatteryNotLow(schedule.requireBatteryNotLow)
          .build()

        val repeatHours = when (schedule.frequency) {
          ScheduleFrequency.EVERY_X_HOURS -> schedule.intervalHours.coerceAtLeast(1).toLong()
          ScheduleFrequency.DAILY_AT_TIME,
          ScheduleFrequency.WEEKLY_ON_DAYS -> 24L
        }

        val initialDelayMs = computeInitialDelayMs(schedule)
        val inputData = Data.Builder()
          .putString(SyncScheduleWorker.KEY_SCHEDULE_ID, schedule.id)
          .build()

        val workRequest = PeriodicWorkRequestBuilder<SyncScheduleWorker>(repeatHours, TimeUnit.HOURS)
          .setConstraints(constraints)
          .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
          .setInputData(inputData)
          .build()

        wm.enqueueUniquePeriodicWork(
          uniqueWorkName,
          ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
          workRequest
        )
        DebugLogger.debug(
          "ScheduleManager",
          "Scheduled '${schedule.name}' (every ${repeatHours}h, initialDelay=${initialDelayMs / 60000}m, wifiOnly=${schedule.wifiOnly})"
        )
      }
    }
  }

  /**
   * Cancels a specific schedule's background job in [WorkManager].
   */
  fun cancelScheduleWork(context: Context, scheduleId: String) {
    runCatching {
      WorkManager.getInstance(context).cancelUniqueWork("$WORK_PREFIX$scheduleId")
    }
  }

  /**
   * Computes milliseconds until the next configured target hour:minute for Daily/Weekly schedules.
   */
  private fun computeInitialDelayMs(schedule: SyncSchedule): Long {
    if (schedule.frequency == ScheduleFrequency.EVERY_X_HOURS) {
      return TimeUnit.MINUTES.toMillis(15)
    }
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, schedule.hourOfDay.coerceIn(0, 23))
      set(Calendar.MINUTE, schedule.minuteOfHour.coerceIn(0, 59))
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      if (before(now)) {
        add(Calendar.DAY_OF_YEAR, 1)
      }
    }
    return (target.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
  }
}
