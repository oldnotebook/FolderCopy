package io.github.oldnotebook.foldercopy.ui.main

import io.github.oldnotebook.foldercopy.data.AppSettings
import io.github.oldnotebook.foldercopy.data.BackupCrypto
import io.github.oldnotebook.foldercopy.data.ConflictPolicy
import io.github.oldnotebook.foldercopy.data.FolderEndpoint
import io.github.oldnotebook.foldercopy.data.FolderCopyEngine
import io.github.oldnotebook.foldercopy.data.StorageMode
import io.github.oldnotebook.foldercopy.data.SyncProfile
import io.github.oldnotebook.foldercopy.data.ThemeMode
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Test

class MainScreenViewModelTest {

  @Test
  fun formatBytes_and_formatDuration_formatCorrectly() {
    assertEquals("512 B", FolderCopyEngine.formatBytes(512L))
    assertEquals("2.0 KB", FolderCopyEngine.formatBytes(2048L))
    assertEquals("1.00 MB", FolderCopyEngine.formatBytes(1024L * 1024L))
    assertEquals("01:05", FolderCopyEngine.formatDuration(65_000L))
    assertEquals("1:01:01", FolderCopyEngine.formatDuration(3_661_000L))
  }

  @Test
  fun sourceEndpoint_resolvesDedicatedSubfolderName() {
    val cameraSrc = FolderEndpoint(StorageMode.DIRECT_PATH, "/storage/emulated/0/DCIM/Camera", "/storage/emulated/0/DCIM/Camera")
    val safSrc = FolderEndpoint(StorageMode.SAF_URI, "content://authority/tree/primary%3ADownload", "My Files (Download)")
    assertEquals("Camera", cameraSrc.resolveSubfolderName())
    assertEquals("Download", safSrc.resolveSubfolderName())
  }

  @Test
  fun backupCrypto_encryptsAndDecryptsAes256GcmRoundTrip() {
    val sampleJson = """{"schemaVersion":2,"profiles":[{"name":"Test Bundle"}]}"""
    val encrypted = BackupCrypto.encryptBackup(sampleJson, "SuperSecretPassword123!")
    assertTrue(encrypted.contains("\"encrypted\": true"))
    val decrypted = BackupCrypto.decryptBackup(encrypted, "SuperSecretPassword123!")
    assertEquals(sampleJson, decrypted)
  }

  @Test
  fun defaults_useDarkThemeAndMultiSourceProfile() {
    val settings = AppSettings()
    assertEquals(ThemeMode.DARK, settings.themeMode)

    val profile = SyncProfile(
      id = "test-1",
      name = "Multi-Source Bundle",
      sources = listOf(
        FolderEndpoint(StorageMode.DIRECT_PATH, "/sdcard/DCIM/Camera", "Camera"),
        FolderEndpoint(StorageMode.DIRECT_PATH, "/sdcard/Download", "Download")
      ),
      excludedFolders = listOf(".thumbnails", "cache"),
      destination = FolderEndpoint(StorageMode.DIRECT_PATH, "/mnt/nfs/PhoneBackup", "NFS Backup"),
    )
    assertEquals(ConflictPolicy.SKIP_IF_IDENTICAL, profile.conflictPolicy)
    assertEquals(2, profile.sources.size)
    assertEquals(2, profile.excludedFolders.size)
    assertTrue(profile.wifiOnly)
  }
}
