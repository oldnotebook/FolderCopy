package io.github.oldnotebook.foldercopy.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.oldnotebook.foldercopy.MainActivity
import io.github.oldnotebook.foldercopy.R

/**
 * Handles creation of Android notification channels, ongoing task progress notifications,
 * and expandable task summary notifications in the pulldown notification shade.
 */
object NotificationHelper {
  const val CHANNEL_ID_TASKS = "folder_copy_tasks"
  const val NOTIFICATION_ID_PROGRESS = 1001
  const val NOTIFICATION_ID_SUMMARY_BASE = 2000

  fun ensureNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID_TASKS,
        "Folder Copy Transfers",
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = "Task progress and completion summaries for file transfers"
        setShowBadge(true)
      }
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      manager.createNotificationChannel(channel)
    }
  }

  fun showProgressNotification(
    context: Context,
    profileName: String,
    progress: SyncProgress,
  ) {
    showProgressNotification(
      context = context,
      profileName = profileName,
      statusText = progress.statusMessage,
      filesProcessed = progress.filesProcessed,
      totalFiles = progress.totalFiles,
      bytesTransferred = progress.bytesTransferred,
      totalBytes = progress.totalBytes,
      speedBytesPerSec = progress.speedBytesPerSec,
      elapsedMs = progress.elapsedMs,
      isScanning = progress.status == TransferStatus.SCANNING,
      isDryRun = progress.isDryRun,
    )
  }

  fun showProgressNotification(
    context: Context,
    profileName: String,
    statusText: String,
    filesProcessed: Int,
    totalFiles: Int,
    bytesTransferred: Long,
    totalBytes: Long,
    speedBytesPerSec: Long,
    elapsedMs: Long,
    isScanning: Boolean,
    isDryRun: Boolean,
  ) {
    ensureNotificationChannel(context)
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      0,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val titlePrefix = if (isDryRun) "Folder Copy Preview" else "Folder Copy Transfer"
    val title = "$titlePrefix: ${profileName.ifEmpty { "Sync" }}"
    val progressPercent = if (totalBytes > 0L) {
      ((bytesTransferred * 100) / totalBytes).toInt().coerceIn(0, 100)
    } else if (totalFiles > 0) {
      ((filesProcessed * 100) / totalFiles).toInt().coerceIn(0, 100)
    } else {
      0
    }

    val content = if (isScanning) {
      "Scanning sources... Discovered: $totalFiles files"
    } else {
      "${FolderCopyEngine.formatBytes(bytesTransferred)} / ${FolderCopyEngine.formatBytes(totalBytes)} ($progressPercent%) • ${FolderCopyEngine.formatBytes(speedBytesPerSec)}/s"
    }

    val subText = "Duration: ${FolderCopyEngine.formatDuration(elapsedMs)}"

    val builder = NotificationCompat.Builder(context, CHANNEL_ID_TASKS)
      .setSmallIcon(R.drawable.ic_stat_folder_copy)
      .setContentTitle(title)
      .setContentText(content)
      .setSubText(subText)
      .setContentIntent(pendingIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)

    if (isScanning) {
      builder.setProgress(0, 0, true)
    } else {
      builder.setProgress(100, progressPercent, false)
    }

    runCatching {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_PROGRESS, builder.build())
    }
  }

  fun showTaskSummaryNotification(
    context: Context,
    profileName: String,
    progress: SyncProgress,
  ) {
    showTaskSummaryNotification(
      context = context,
      profileName = profileName,
      status = progress.status,
      isDryRun = progress.isDryRun,
      copiedCount = progress.copiedCount,
      overwrittenCount = progress.overwrittenCount,
      renamedCount = progress.renamedCount,
      skippedCount = progress.skippedCount,
      excludedCount = progress.excludedCount,
      errorCount = progress.errorCount,
      totalBytes = progress.bytesTransferred,
      elapsedMs = progress.elapsedMs,
    )
  }

  fun showTaskSummaryNotification(
    context: Context,
    profileName: String,
    status: TransferStatus,
    isDryRun: Boolean,
    copiedCount: Int,
    overwrittenCount: Int,
    renamedCount: Int,
    skippedCount: Int,
    excludedCount: Int,
    errorCount: Int,
    totalBytes: Long,
    elapsedMs: Long,
  ) {
    ensureNotificationChannel(context)
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      0,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    // Cancel ongoing progress notification
    cancelProgressNotification(context)

    val actionWord = if (isDryRun) "Preview" else "Transfer"
    val safeProfileName = profileName.ifEmpty { "Sync Task" }
    val statusTitle = when (status) {
      TransferStatus.COMPLETED -> "✓ $actionWord Completed: $safeProfileName"
      TransferStatus.CANCELLED -> "⚠ $actionWord Cancelled: $safeProfileName"
      TransferStatus.FAILED -> "✗ $actionWord Failed: $safeProfileName"
      TransferStatus.BLOCKED_WIFI -> "⏳ $actionWord Waiting for Wi-Fi: $safeProfileName"
      else -> "$actionWord Summary: $safeProfileName"
    }

    val durationStr = FolderCopyEngine.formatDuration(elapsedMs)
    val bytesStr = FolderCopyEngine.formatBytes(totalBytes)

    val shortSummary = if (isDryRun) {
      "Dry Run: $copiedCount new, $overwrittenCount would update, $skippedCount unchanged ($durationStr)"
    } else {
      "Done: $copiedCount copied, $overwrittenCount updated, $skippedCount skipped ($durationStr)"
    }

    val bigSummary = buildString {
      appendLine("Profile: $safeProfileName ($actionWord)")
      appendLine("Status: ${status.name}")
      appendLine("Duration: $durationStr • Total Data: $bytesStr")
      appendLine("--------------------------------------")
      if (isDryRun) {
        appendLine("• Would Copy New: $copiedCount")
        appendLine("• Would Overwrite: $overwrittenCount")
      } else {
        appendLine("• Copied (New): $copiedCount")
        appendLine("• Overwritten/Updated: $overwrittenCount")
      }
      if (renamedCount > 0) appendLine("• Renamed: $renamedCount")
      appendLine("• Skipped (Identical/Exists): $skippedCount")
      if (excludedCount > 0) appendLine("• Excluded Folders: $excludedCount")
      if (errorCount > 0) appendLine("• Errors Encountered: $errorCount")
    }

    val summaryNotificationId = NOTIFICATION_ID_SUMMARY_BASE + (safeProfileName.hashCode() and 0x7FFF)

    val builder = NotificationCompat.Builder(context, CHANNEL_ID_TASKS)
      .setSmallIcon(R.drawable.ic_stat_folder_copy)
      .setContentTitle(statusTitle)
      .setContentText(shortSummary)
      .setStyle(NotificationCompat.BigTextStyle().bigText(bigSummary))
      .setContentIntent(pendingIntent)
      .setAutoCancel(true)
      .setOngoing(false)
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)

    runCatching {
      NotificationManagerCompat.from(context).notify(summaryNotificationId, builder.build())
    }
  }

  fun cancelProgressNotification(context: Context) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_PROGRESS)
    }
  }
}
