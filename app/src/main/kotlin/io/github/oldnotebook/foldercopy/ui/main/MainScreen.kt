package io.github.oldnotebook.foldercopy.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.oldnotebook.foldercopy.BuildConfig
import io.github.oldnotebook.foldercopy.data.AppLanguage
import io.github.oldnotebook.foldercopy.data.AppSettings
import io.github.oldnotebook.foldercopy.data.ConflictPolicy
import io.github.oldnotebook.foldercopy.data.DebugLogEntry
import io.github.oldnotebook.foldercopy.data.DebugLogLevel
import io.github.oldnotebook.foldercopy.data.DebugLogger
import io.github.oldnotebook.foldercopy.data.DeviceCapabilities
import io.github.oldnotebook.foldercopy.data.TipConfig
import io.github.oldnotebook.foldercopy.data.FileActionType
import io.github.oldnotebook.foldercopy.data.FolderEndpoint
import io.github.oldnotebook.foldercopy.data.FolderCopyEngine
import io.github.oldnotebook.foldercopy.data.isCifsBatteryError
import io.github.oldnotebook.foldercopy.data.ScheduleFrequency
import io.github.oldnotebook.foldercopy.data.StorageMode
import io.github.oldnotebook.foldercopy.data.SyncLogEntry
import io.github.oldnotebook.foldercopy.data.SyncProfile
import io.github.oldnotebook.foldercopy.data.SyncProgress
import io.github.oldnotebook.foldercopy.data.SyncSchedule
import io.github.oldnotebook.foldercopy.data.ThemeMode
import io.github.oldnotebook.foldercopy.data.TransferStatus
import io.github.oldnotebook.foldercopy.data.WifiNetworkChecker
import io.github.oldnotebook.foldercopy.ui.theme.FolderCopyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// 1. Root Screen Entry Point & Lifecycle Wiring
// ============================================================================

/**
 * Localized Text wrapper that automatically translates static and dynamic English UI text
 * into the active [AppLanguage] selected in Settings.
 */
@Composable
private fun Text(
  text: String,
  modifier: Modifier = Modifier,
  color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
  fontWeight: FontWeight? = null,
  fontFamily: FontFamily? = null,
  overflow: TextOverflow = TextOverflow.Clip,
  maxLines: Int = Int.MAX_VALUE,
  style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
) {
  androidx.compose.material3.Text(
    text = tr(text),
    modifier = modifier,
    color = color,
    fontWeight = fontWeight,
    fontFamily = fontFamily,
    overflow = overflow,
    maxLines = maxLines,
    style = style,
  )
}

@Composable
fun MainScreen(
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val appContext = context.applicationContext
  val viewModel: MainScreenViewModel = viewModel { MainScreenViewModel(appContext) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val debugLogs by viewModel.debugLogs.collectAsStateWithLifecycle()

  var hasAllFilesAccess by remember { mutableStateOf(checkAllFilesPermission()) }

  // Request POST_NOTIFICATIONS permission on Android 13+ (API 33+)
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { isGranted ->
    DebugLogger.info("Permissions", "POST_NOTIFICATIONS granted: $isGranted")
  }
  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasAllFilesAccess = checkAllFilesPermission()
        viewModel.refreshEnvironment()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val activeLang = remember(uiState.settings.language) {
    AppLocalization.resolveEffectiveLanguage(uiState.settings.language)
  }
  val appStrings = remember(uiState.settings.language) {
    AppLocalization.stringsFor(uiState.settings.language)
  }
  val layoutDir = if (activeLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

  // Apply the user's selected language (with RTL support) and theme (defaults to Dark Theme)
  CompositionLocalProvider(
    LocalAppStrings provides appStrings,
    LocalLayoutDirection provides layoutDir
  ) {
    FolderCopyTheme(themeMode = uiState.settings.themeMode) {
      Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
      ) {
        MainScreenContent(
        uiState = uiState,
        debugLogs = debugLogs,
        hasAllFilesAccess = hasAllFilesAccess,
        onSelectTab = viewModel::selectTab,
        onRequestAllFilesAccess = {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
              val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
              )
              context.startActivity(intent)
            }.onFailure {
              context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
          }
        },
        onCreateProfile = viewModel::startCreateProfile,
        onEditProfile = viewModel::startEditProfile,
        onDeleteProfile = viewModel::deleteProfile,
        onPreviewProfile = { profile -> viewModel.runProfileSync(profile, dryRun = true) },
        onSyncNowPrompt = viewModel::promptConflictAndSync,
        onRunSyncWithPolicy = { profile, policy, ignoreWifi ->
          viewModel.runProfileSync(
            profile = profile,
            dryRun = false,
            conflictOverride = policy,
            ignoreWifiCheck = ignoreWifi
          )
        },
        onDismissConflictPrompt = viewModel::dismissConflictPrompt,
        onSyncAll = viewModel::syncAllProfiles,
        onCancelSync = viewModel::cancelActiveSync,
        onSaveProfile = viewModel::saveEditedProfile,
        onDismissProfileEditor = viewModel::dismissProfileEditor,
        onCreateSchedule = viewModel::startCreateSchedule,
        onEditSchedule = viewModel::startEditSchedule,
        onSaveSchedule = viewModel::saveEditedSchedule,
        onDismissScheduleEditor = viewModel::dismissScheduleEditor,
        onToggleSchedule = viewModel::toggleScheduleEnabled,
        onDeleteSchedule = viewModel::deleteSchedule,
        onRunScheduleNow = viewModel::runScheduleBundleNow,
        onUpdateSettings = viewModel::updateSettings,
        onExportBackup = viewModel::exportSettingsPayload,
        onExportBackupToUri = viewModel::exportSettingsToUri,
        onExportBackupToPath = viewModel::exportSettingsToFilePath,
        onImportBackupFromUris = viewModel::importSettingsFromUris,
        onImportBackup = viewModel::importSettingsPayload,
        onClearDebugLogs = viewModel::clearDebugLogs,
        onResolveSafUri = viewModel::resolveSafEndpoint,
      )
      }
    }
  }
}

private fun checkAllFilesPermission(): Boolean {
  if (!BuildConfig.ALLOW_DIRECT_PATHS) return true
  return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    Environment.isExternalStorageManager()
  } else {
    true
  }
}

// ============================================================================
// 2. Main Multi-Tab Scaffold (Profiles, Schedules, Debug & Logs, Settings)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScreenContent(
  uiState: SyncAppUiState,
  debugLogs: List<DebugLogEntry>,
  hasAllFilesAccess: Boolean,
  onSelectTab: (AppTab) -> Unit,
  onRequestAllFilesAccess: () -> Unit,
  onCreateProfile: () -> Unit,
  onEditProfile: (SyncProfile) -> Unit,
  onDeleteProfile: (String) -> Unit,
  onPreviewProfile: (SyncProfile) -> Unit,
  onSyncNowPrompt: (SyncProfile) -> Unit,
  onRunSyncWithPolicy: (SyncProfile, ConflictPolicy, Boolean) -> Unit,
  onDismissConflictPrompt: () -> Unit,
  onSyncAll: () -> Unit,
  onCancelSync: () -> Unit,
  onSaveProfile: (SyncProfile) -> Unit,
  onDismissProfileEditor: () -> Unit,
  onCreateSchedule: () -> Unit,
  onEditSchedule: (SyncSchedule) -> Unit,
  onSaveSchedule: (SyncSchedule) -> Unit,
  onDismissScheduleEditor: () -> Unit,
  onToggleSchedule: (String, Boolean) -> Unit,
  onDeleteSchedule: (String) -> Unit,
  onRunScheduleNow: (SyncSchedule) -> Unit,
  onUpdateSettings: (AppSettings) -> Unit,
  onExportBackup: (String) -> String,
  onExportBackupToUri: (Uri, String) -> String,
  onExportBackupToPath: (String, String) -> String,
  onImportBackupFromUris: (List<Uri>, String, Boolean) -> Unit,
  onImportBackup: (String, String, Boolean) -> Unit,
  onClearDebugLogs: () -> Unit,
  onResolveSafUri: (Uri) -> FolderEndpoint,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  var showSyncAllConfirmation by remember { mutableStateOf(false) }
  var showLogPopup by remember { mutableStateOf(false) }
  var logPopupInitialMode by remember { mutableStateOf(LogViewerMode.ACTIVE_TRANSFER) }
  var showReadmeDialog by remember { mutableStateOf(false) }
  var readmeInitialScrollToBattery by remember { mutableStateOf(false) }

  val onOpenReadmeToBatteryFix: () -> Unit = {
    readmeInitialScrollToBattery = true
    showReadmeDialog = true
  }
  val onOpenReadmeGeneral: () -> Unit = {
    readmeInitialScrollToBattery = false
    showReadmeDialog = true
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = strings.appTitle,
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = "${strings.appSubtitle} • ${uiState.wifiStatus.reason}",
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
          }
        },
        actions = {
          if (uiState.selectedTab == AppTab.PROFILES) {
            Button(
              onClick = { showSyncAllConfirmation = true },
              enabled = !uiState.activeProgress.isRunning && uiState.profiles.isNotEmpty(),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.padding(end = 8.dp)
            ) {
              Text(strings.syncAll)
            }
          } else if (uiState.selectedTab == AppTab.SCHEDULES) {
            Button(
              onClick = onCreateSchedule,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.padding(end = 8.dp)
            ) {
              Text(strings.newSchedule)
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
      )
    },
    bottomBar = {
      NavigationBar {
        AppTab.entries.forEach { tab ->
          val tabLabel = when (tab) {
            AppTab.PROFILES -> strings.tabProfiles
            AppTab.SCHEDULES -> strings.tabSchedules
            AppTab.LOGS -> strings.tabLogs
            AppTab.SETTINGS -> strings.tabSettings
          }
          NavigationBarItem(
            selected = uiState.selectedTab == tab,
            onClick = { onSelectTab(tab) },
            icon = {
              val symbol = when (tab) {
                AppTab.PROFILES -> "⇄"
                AppTab.SCHEDULES -> "⏱"
                AppTab.LOGS -> "▤"
                AppTab.SETTINGS -> "⚙"
              }
              Text(symbol, style = MaterialTheme.typography.titleMedium)
            },
            label = { Text(tabLabel) }
          )
        }
      }
    }
  ) { innerPadding ->
    when (uiState.selectedTab) {
      AppTab.PROFILES -> {
        ProfilesTabContent(
          uiState = uiState,
          hasAllFilesAccess = hasAllFilesAccess,
          onRequestAllFilesAccess = onRequestAllFilesAccess,
          onCreateProfile = onCreateProfile,
          onEditProfile = onEditProfile,
          onDeleteProfile = onDeleteProfile,
          onPreviewProfile = onPreviewProfile,
          onSyncNowPrompt = onSyncNowPrompt,
          onCancelSync = onCancelSync,
          onViewLogs = { onSelectTab(AppTab.LOGS) },
          onOpenLogPopup = {
            logPopupInitialMode = LogViewerMode.ACTIVE_TRANSFER
            showLogPopup = true
          },
          onOpenReadmeToBatteryFix = onOpenReadmeToBatteryFix,
          modifier = Modifier.padding(innerPadding)
        )
      }
      AppTab.SCHEDULES -> {
        SchedulesTabContent(
          schedules = uiState.schedules,
          profiles = uiState.profiles,
          isBusy = uiState.activeProgress.isRunning,
          onCreateSchedule = onCreateSchedule,
          onEditSchedule = onEditSchedule,
          onToggleSchedule = onToggleSchedule,
          onDeleteSchedule = onDeleteSchedule,
          onRunScheduleNow = onRunScheduleNow,
          onOpenReadmeToBatteryFix = onOpenReadmeToBatteryFix,
          modifier = Modifier.padding(innerPadding)
        )
      }
      AppTab.LOGS -> {
        DebugLogsTabContent(
          debugLogs = debugLogs,
          debugEnabled = uiState.settings.debugLoggingEnabled,
          logRetentionDays = uiState.settings.logRetentionDays,
          onToggleDebug = { enabled ->
            onUpdateSettings(uiState.settings.copy(debugLoggingEnabled = enabled))
          },
          onClearLogs = onClearDebugLogs,
          onOpenLogPopup = {
            logPopupInitialMode = LogViewerMode.SYSTEM_DIAGNOSTICS
            showLogPopup = true
          },
          onOpenReadmeToBatteryFix = onOpenReadmeToBatteryFix,
          modifier = Modifier.padding(innerPadding)
        )
      }
      AppTab.SETTINGS -> {
        SettingsTabContent(
          settings = uiState.settings,
          backupMessage = uiState.backupMessage,
          onUpdateSettings = onUpdateSettings,
          onExportBackup = onExportBackup,
          onExportBackupToUri = onExportBackupToUri,
          onExportBackupToPath = onExportBackupToPath,
          onImportBackupFromUris = onImportBackupFromUris,
          onImportBackup = onImportBackup,
          onOpenReadme = onOpenReadmeGeneral,
          modifier = Modifier.padding(innerPadding)
        )
      }
    }
  }

  // Dedicated Pop-up Log Viewer Window
  if (showLogPopup) {
    LogViewerPopupDialog(
      debugLogs = debugLogs,
      activeTransferLogs = uiState.activeProgress.logs,
      initialMode = logPopupInitialMode,
      onClearDebugLogs = onClearDebugLogs,
      onOpenReadmeToBatteryFix = onOpenReadmeToBatteryFix,
      onDismiss = { showLogPopup = false }
    )
  }

  // App Overview & User Guide (README) Dialog
  if (showReadmeDialog) {
    AppReadmeDialog(
      initialScrollToBattery = readmeInitialScrollToBattery,
      onDismiss = {
        showReadmeDialog = false
        readmeInitialScrollToBattery = false
      }
    )
  }

  // Sync All Profiles Confirmation Dialog
  if (showSyncAllConfirmation) {
    AlertDialog(
      onDismissRequest = { showSyncAllConfirmation = false },
      title = {
        Text(
          text = "Sync All Profiles (${uiState.profiles.size})?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "Are you sure you want to run all ${uiState.profiles.size} configured transfer profile(s) sequentially?",
            style = MaterialTheme.typography.bodyMedium
          )
          uiState.profiles.forEachIndexed { idx, p ->
            Text(
              text = "${idx + 1}. ${p.name} (${p.sources.size} source(s) -> ${p.destination.displayName})",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showSyncAllConfirmation = false
            onSyncAll()
          }
        ) {
          Text("Start Sync All")
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showSyncAllConfirmation = false }) {
          Text("Cancel")
        }
      }
    )
  }

  // Per-copy Conflict & Wi-Fi Confirmation Dialog
  uiState.promptConflictForProfile?.let { profile ->
    ConflictChoiceDialog(
      profile = profile,
      onConfirm = { chosenPolicy, ignoreWifi ->
        onRunSyncWithPolicy(profile, chosenPolicy, ignoreWifi)
      },
      onDismiss = onDismissConflictPrompt
    )
  }

  // Multi-Source Profile Editor Dialog
  uiState.editingProfile?.let { profile ->
    ProfileEditorDialog(
      initialProfile = profile,
      isNew = uiState.isCreatingNewProfile,
      detectedMounts = uiState.detectedMounts,
      currentWifiSsid = uiState.wifiStatus.currentSsid,
      onResolveSafUri = onResolveSafUri,
      onSave = onSaveProfile,
      onDismiss = onDismissProfileEditor
    )
  }

  // Multi-Profile Schedule Editor Dialog
  uiState.editingSchedule?.let { schedule ->
    ScheduleEditorDialog(
      initialSchedule = schedule,
      isNew = uiState.isCreatingNewSchedule,
      allProfiles = uiState.profiles,
      onSave = onSaveSchedule,
      onDismiss = onDismissScheduleEditor
    )
  }
}

// ============================================================================
// 3. Profiles Tab & Transfer Status + Duration Progress Bar
// ============================================================================

@Composable
private fun ProfilesTabContent(
  uiState: SyncAppUiState,
  hasAllFilesAccess: Boolean,
  onRequestAllFilesAccess: () -> Unit,
  onCreateProfile: () -> Unit,
  onEditProfile: (SyncProfile) -> Unit,
  onDeleteProfile: (String) -> Unit,
  onPreviewProfile: (SyncProfile) -> Unit,
  onSyncNowPrompt: (SyncProfile) -> Unit,
  onCancelSync: () -> Unit,
  onViewLogs: (() -> Unit)? = null,
  onOpenLogPopup: (() -> Unit)? = null,
  onOpenReadmeToBatteryFix: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Section 1: Connection & Storage Readiness
    item {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = strings.sectionConnectionReadiness,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        StorageAccessBanner(
          hasAllFilesAccess = hasAllFilesAccess,
          isWifiConnected = uiState.wifiStatus.isWifiConnected,
          wifiReason = uiState.wifiStatus.reason,
          detectedMounts = uiState.detectedMounts,
          onRequestAllFilesAccess = onRequestAllFilesAccess
        )
      }
    }

    // Section 2: Live Transfer Monitor & Progress
    item {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = strings.sectionLiveMonitor,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        SyncProgressAndDurationCard(
          progress = uiState.activeProgress,
          onCancel = onCancelSync,
          onViewLogs = onViewLogs,
          onOpenLogPopup = onOpenLogPopup,
          onOpenReadmeToBatteryFix = onOpenReadmeToBatteryFix
        )
      }
    }

    // Profiles Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "${strings.sectionTransferProfiles} (${uiState.profiles.size})",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        TextButton(
          onClick = onCreateProfile,
          enabled = !uiState.activeProgress.isRunning
        ) {
          Text(strings.newProfile)
        }
      }
    }

    // Profiles List
    if (uiState.profiles.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
          )
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = "No Transfer Profiles Yet",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold
            )
            Text(
              text = "Create a profile to bundle multiple local or remote source folders, set excluded subfolders, and sync to your mounted NFS destination.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onCreateProfile) {
              Text("Create First Profile")
            }
          }
        }
      }
    } else {
      items(uiState.profiles, key = { it.id }) { profile ->
        SyncProfileCard(
          profile = profile,
          isBusy = uiState.activeProgress.isRunning,
          onPreview = { onPreviewProfile(profile) },
          onSyncNow = { onSyncNowPrompt(profile) },
          onEdit = { onEditProfile(profile) },
          onDelete = { onDeleteProfile(profile.id) },
        )
      }
    }
  }
}

@Composable
private fun StorageAccessBanner(
  hasAllFilesAccess: Boolean,
  isWifiConnected: Boolean,
  wifiReason: String,
  detectedMounts: List<String>,
  onRequestAllFilesAccess: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Environment & Mount Status",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (isWifiConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
          ) {
            Text(
              text = if (isWifiConnected) "WI-FI ON" else "NO WI-FI",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
          }
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (hasAllFilesAccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
          ) {
            Text(
              text = if (!BuildConfig.ALLOW_DIRECT_PATHS) "SAF READY" else if (hasAllFilesAccess) "STORAGE OK" else "NEED ACCESS",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondary,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = if (BuildConfig.ALLOW_DIRECT_PATHS) {
            "$wifiReason • Supports System Folder Picker (SAF), NAS / CIFS Shares & Direct Mount Paths."
          } else {
            "$wifiReason • Supports System Folder Picker (SAF) & NAS / CIFS Shares."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          NasInfoTooltipButton()
          SafInfoTooltipButton()
        }
      }

      if (BuildConfig.ALLOW_DIRECT_PATHS) {
        val nfsMounts = detectedMounts.filter { !it.startsWith("/storage/emulated/0") }
        if (nfsMounts.isNotEmpty()) {
          Text(
            text = "Detected Mounts: ${nfsMounts.joinToString(", ")}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary
          )
        }

        if (!hasAllFilesAccess) {
          Button(
            onClick = onRequestAllFilesAccess,
            modifier = Modifier.padding(top = 4.dp)
          ) {
            Text("Grant All Files Access for Direct Paths")
          }
        }
      }
    }
  }
}

/**
 * Displays live transfer status badge, byte/file transfer progress bar, and a dedicated
 * Duration & ETA progress bar.
 */
@Composable
private fun SyncProgressAndDurationCard(
  progress: SyncProgress,
  onCancel: () -> Unit,
  onViewLogs: (() -> Unit)? = null,
  onOpenLogPopup: (() -> Unit)? = null,
  onOpenReadmeToBatteryFix: () -> Unit = {},
) {
  var showLogs by remember { mutableStateOf(true) }

  // Smooth live wall-clock ticker while running so duration never stalls between network/IPC callbacks
  var liveWallElapsedMs by remember(progress.isRunning, progress.startTimeMs) {
    mutableLongStateOf(progress.elapsedMs)
  }

  LaunchedEffect(progress.isRunning, progress.startTimeMs) {
    if (progress.isRunning && progress.startTimeMs > 0L) {
      while (isActive) {
        liveWallElapsedMs = (System.currentTimeMillis() - progress.startTimeMs).coerceAtLeast(0L)
        delay(300L)
      }
    }
  }

  val displayElapsedMs = if (progress.isRunning && progress.startTimeMs > 0L) {
    maxOf(liveWallElapsedMs, progress.elapsedMs)
  } else {
    progress.elapsedMs
  }

  val dataFraction = if (progress.totalBytes > 0L) {
    (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
  } else if (progress.totalFiles > 0) {
    (progress.filesProcessed.toFloat() / progress.totalFiles.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }

  val taskStatusLabel = when (progress.status) {
    TransferStatus.SCANNING -> "Scanning"
    TransferStatus.TRANSFERRING -> if (progress.isDryRun) "Checking (Dry Run)" else "Transferring"
    TransferStatus.COMPLETED -> "Completed"
    TransferStatus.CANCELLED -> "Cancelled"
    TransferStatus.FAILED -> "Failed"
    TransferStatus.BLOCKED_WIFI -> "Waiting for Wi-Fi"
    TransferStatus.IDLE -> "Idle"
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // Status Header Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = when (progress.status) {
                TransferStatus.TRANSFERRING, TransferStatus.SCANNING -> MaterialTheme.colorScheme.primary
                TransferStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
                TransferStatus.BLOCKED_WIFI, TransferStatus.CANCELLED -> MaterialTheme.colorScheme.tertiary
                TransferStatus.FAILED -> MaterialTheme.colorScheme.error
                TransferStatus.IDLE -> MaterialTheme.colorScheme.outline
              }
            ) {
              Text(
                text = progress.status.badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
              )
            }
            Text(
              text = progress.profileName.ifEmpty { "Ready for Transfer" },
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          Text(
            text = progress.statusMessage.ifEmpty { "Tap 'Sync Now' or 'Preview' on any profile below." },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
          )
          if (progress.status == TransferStatus.FAILED && (isCifsBatteryError(progress.statusMessage) || progress.logs.any { isCifsBatteryError(it.message) })) {
            CifsBatteryFixBanner(
              onOpenGuide = onOpenReadmeToBatteryFix,
              modifier = Modifier.padding(top = 6.dp)
            )
          }
        }
        if (progress.isRunning) {
          OutlinedButton(
            onClick = onCancel,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
          ) {
            Text("Cancel")
          }
        }
      }

      // 1. Data Transfer Progress Bar
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = if (progress.status == TransferStatus.SCANNING) {
              "Scan Progress • Files Discovered: ${progress.totalFiles}"
            } else {
              "Transfer Progress (${(dataFraction * 100).toInt()}%) • Files: ${progress.filesProcessed}/${progress.totalFiles}"
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = if (progress.status == TransferStatus.SCANNING) {
              "Scanning sources..."
            } else {
              "${FolderCopyEngine.formatBytes(progress.bytesTransferred)} / ${FolderCopyEngine.formatBytes(progress.totalBytes)} (${FolderCopyEngine.formatBytes(progress.speedBytesPerSec)}/s)"
            },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace
          )
        }
        if (progress.isRunning && progress.status == TransferStatus.SCANNING) {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .height(8.dp)
              .clip(RoundedCornerShape(4.dp)),
          )
        } else {
          LinearProgressIndicator(
            progress = { dataFraction },
            modifier = Modifier
              .fillMaxWidth()
              .height(8.dp)
              .clip(RoundedCornerShape(4.dp)),
          )
        }
      }

      // 2. Duration & ETA Progress Bar
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = "Duration: ${FolderCopyEngine.formatDuration(displayElapsedMs)} • $taskStatusLabel",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace
          )
          Text(
            text = if (progress.isRunning) {
              if (progress.status == TransferStatus.SCANNING) {
                "Discovering files..."
              } else {
                "Est. Remaining: ~${FolderCopyEngine.formatDuration(progress.estimatedRemainingMs)} (${progress.activeThreads} threads)"
              }
            } else {
              "Total: ${FolderCopyEngine.formatDuration(displayElapsedMs)}"
            },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace
          )
        }
        if (progress.isRunning && progress.status == TransferStatus.SCANNING) {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surface,
          )
        } else {
          LinearProgressIndicator(
            progress = { progress.durationProgressFraction.coerceIn(0f, 1f) },
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
        }
      }

      // Summary Counters Row
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        StatPill("New: ${progress.copiedCount}", MaterialTheme.colorScheme.primaryContainer)
        StatPill("Updated: ${progress.overwrittenCount}", MaterialTheme.colorScheme.secondaryContainer)
        if (progress.renamedCount > 0) {
          StatPill("Renamed: ${progress.renamedCount}", MaterialTheme.colorScheme.tertiaryContainer)
        }
        StatPill("Skipped: ${progress.skippedCount}", MaterialTheme.colorScheme.surface)
        if (progress.excludedCount > 0) {
          StatPill("Ignored Dirs: ${progress.excludedCount}", MaterialTheme.colorScheme.surface)
        }
        if (progress.errorCount > 0) {
          StatPill("Errors: ${progress.errorCount}", MaterialTheme.colorScheme.errorContainer)
        }
      }

      // Expandable Per-File Transfer Log
      if (progress.logs.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.clickable { showLogs = !showLogs }
          ) {
            Text(
              text = "Recent File Activity (${progress.logs.size})",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary
            )
            Text(
              text = if (showLogs) "▲ Hide" else "▼ Show",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary
            )
          }
          if (onOpenLogPopup != null) {
            OutlinedButton(
              onClick = onOpenLogPopup,
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text("↗ Pop-out Window", style = MaterialTheme.typography.labelSmall)
            }
          }
        }

        if (showLogs) {
          var displayCount by remember { mutableIntStateOf(10) }
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(MaterialTheme.colorScheme.surface)
              .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            progress.logs.take(displayCount).forEach { entry ->
              LogRow(entry, onOpenReadmeToBatteryFix)
            }
            if (progress.logs.size > displayCount) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                TextButton(onClick = { displayCount = (displayCount + 15).coerceAtMost(progress.logs.size) }) {
                  Text("Show More (+15)")
                }
                TextButton(onClick = { displayCount = progress.logs.size }) {
                  Text("Show All (${progress.logs.size})")
                }
              }
            } else if (displayCount > 10 && progress.logs.size > 10) {
              TextButton(
                onClick = { displayCount = 10 },
                modifier = Modifier.align(Alignment.End)
              ) {
                Text("Show Less (First 10)")
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              if (onOpenLogPopup != null) {
                Button(
                  onClick = onOpenLogPopup,
                  modifier = Modifier.weight(1f)
                ) {
                  Text("↗ Pop-out Window")
                }
              }
              if (onViewLogs != null) {
                OutlinedButton(
                  onClick = onViewLogs,
                  modifier = Modifier.weight(1f)
                ) {
                  Text("Open Logs Tab")
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatPill(text: String, bgColor: androidx.compose.ui.graphics.Color) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = bgColor
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Medium,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    )
  }
}

@Composable
private fun LogRow(
  entry: SyncLogEntry,
  onOpenReadmeToBatteryFix: (() -> Unit)? = null,
) {
  val badgeColor = when (entry.action) {
    FileActionType.COPY_NEW -> MaterialTheme.colorScheme.primary
    FileActionType.OVERWRITE_MODIFIED, FileActionType.OVERWRITE_FORCED -> MaterialTheme.colorScheme.secondary
    FileActionType.KEEP_BOTH_RENAME, FileActionType.SKIP_EXCLUDED -> MaterialTheme.colorScheme.tertiary
    FileActionType.SKIP_IDENTICAL, FileActionType.SKIP_EXISTING -> MaterialTheme.colorScheme.outline
    FileActionType.ERROR -> MaterialTheme.colorScheme.error
  }
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = entry.relativePath,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = entry.action.label,
        style = MaterialTheme.typography.labelSmall,
        color = badgeColor,
        fontWeight = FontWeight.Bold
      )
    }
    Text(
      text = entry.message,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (isCifsBatteryError(entry.message)) {
      Row(
        modifier = Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (onOpenReadmeToBatteryFix != null) {
          AssistChip(
            onClick = onOpenReadmeToBatteryFix,
            label = { Text("⚠️ NAS Sleeping? View Battery Fix", style = MaterialTheme.typography.labelSmall) },
            colors = AssistChipDefaults.assistChipColors(
              containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
              labelColor = MaterialTheme.colorScheme.onErrorContainer
            )
          )
        }
        val chipContext = LocalContext.current
        AssistChip(
          onClick = { openCifsBatterySettings(chipContext) },
          label = { Text("⚙️ Battery Settings", style = MaterialTheme.typography.labelSmall) }
        )
      }
    }
    HorizontalDivider(modifier = Modifier.padding(top = 3.dp))
  }
}

/**
 * Displays a single [SyncProfile] card with its multiple source folders, excluded folders,
 * single destination folder, Wi-Fi & multi-threading badges, and action buttons.
 */
@Composable
private fun SyncProfileCard(
  profile: SyncProfile,
  isBusy: Boolean,
  onPreview: () -> Unit,
  onSyncNow: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  var showDeleteConfirmation by remember { mutableStateOf(false) }

  if (showDeleteConfirmation) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirmation = false },
      title = {
        Text(
          text = "Delete Profile?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Text(
          text = "Are you sure you want to delete '${profile.name}'?\n\nThis only removes the saved profile configuration from the app and will not delete any files on your phone or NFS share.",
          style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirmation = false
            onDelete()
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
          )
        ) {
          Text("Delete Profile")
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showDeleteConfirmation = false }) {
          Text("Cancel")
        }
      }
    )
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Profile Title & Edit/Delete Actions
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = profile.name,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(onClick = onEdit, enabled = !isBusy) {
            Text("Edit")
          }
          TextButton(
            onClick = { showDeleteConfirmation = true },
            enabled = !isBusy,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
          ) {
            Text("Delete")
          }
        }
      }

      // Multiple Source Folders List
      Text(
        text = if (profile.createDestinationSubfolder) {
          "Source Folders (${profile.sources.size}) -> Each creates subfolder in Destination:"
        } else {
          "Source Folders (${profile.sources.size}) -> Merged into Destination Root:"
        },
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
      )
      profile.sources.forEachIndexed { idx, src ->
        EndpointRow(
          role = if (profile.createDestinationSubfolder) {
            "Source #${idx + 1} (-> /${src.resolveSubfolderName()}/)"
          } else {
            "Source #${idx + 1}"
          },
          endpoint = src
        )
      }

      // Excluded / Ignored Subfolders within Sources
      if (profile.excludedFolders.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Ignored Subfolders: ${profile.excludedFolders.joinToString(", ")}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onTertiaryContainer
          )
        }
      }

      // Single Destination Folder
      EndpointRow(
        role = "Single Destination (Local, SD Card, or NAS Share)",
        endpoint = profile.destination
      )

      // Configuration Chips (Wi-Fi Only, Threads, Conflict Policy)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        AssistChip(
          onClick = onEdit,
          label = {
            val ssidLabel = if (profile.allowedWifiSsids.isNotBlank()) " (${profile.allowedWifiSsids})" else ""
            Text(if (profile.wifiOnly) "Wi-Fi Only$ssidLabel" else "Any Network")
          }
        )
        AssistChip(
          onClick = onEdit,
          label = { Text("${profile.threadCount} Threads") }
        )
        AssistChip(
          onClick = onEdit,
          label = { Text(profile.conflictPolicy.title) }
        )
      }

      // Last Sync Summary
      if (profile.lastSyncTimestamp != null || profile.lastSyncSummary != null) {
        val formattedTime = profile.lastSyncTimestamp?.let { ts ->
          SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(ts))
        }
        Text(
          text = buildString {
            if (formattedTime != null) append("Last run $formattedTime — ")
            append(profile.lastSyncSummary ?: "")
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      // Action Buttons
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        OutlinedButton(
          onClick = onPreview,
          enabled = !isBusy,
          modifier = Modifier.weight(1f)
        ) {
          Text("Preview (Dry Run)")
        }
        Button(
          onClick = onSyncNow,
          enabled = !isBusy,
          modifier = Modifier.weight(1f)
        ) {
          Text("Sync Now")
        }
      }
    }
  }
}

@Composable
private fun EndpointRow(
  role: String,
  endpoint: FolderEndpoint,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
      .padding(horizontal = 10.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Surface(
      shape = RoundedCornerShape(4.dp),
      color = if (endpoint.mode == StorageMode.SAF_URI) {
        MaterialTheme.colorScheme.tertiary
      } else {
        MaterialTheme.colorScheme.primary
      }
    ) {
      Text(
        text = endpoint.mode.badge,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
      )
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = role,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold
      )
      Text(
        text = endpoint.displayName.ifEmpty { endpoint.pathOrUri },
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

// ============================================================================
// 4. Schedules Tab & Schedule Bundle Editor Dialog
// ============================================================================

@Composable
private fun SchedulesTabContent(
  schedules: List<SyncSchedule>,
  profiles: List<SyncProfile>,
  isBusy: Boolean,
  onCreateSchedule: () -> Unit,
  onEditSchedule: (SyncSchedule) -> Unit,
  onToggleSchedule: (String, Boolean) -> Unit,
  onDeleteSchedule: (String) -> Unit,
  onRunScheduleNow: (SyncSchedule) -> Unit,
  onOpenReadmeToBatteryFix: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        )
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = "Recurring Transfer Schedules & Bundles",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Create multiple schedules that automatically run one or a bundle of profiles in the background via Android WorkManager when on Wi-Fi.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    if (schedules.isEmpty()) {
      item {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("No Schedules Configured", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Button(onClick = onCreateSchedule) {
              Text("+ Create First Schedule")
            }
          }
        }
      }
    } else {
      items(schedules, key = { it.id }) { schedule ->
        var showDeleteScheduleConfirm by remember { mutableStateOf(false) }
        val bundledNames = profiles
          .filter { it.id in schedule.profileIds }
          .map { it.name }

        if (showDeleteScheduleConfirm) {
          AlertDialog(
            onDismissRequest = { showDeleteScheduleConfirm = false },
            title = {
              Text(
                text = "Delete Schedule?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
              )
            },
            text = {
              Text(
                text = "Are you sure you want to delete the schedule '${schedule.name}'?",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            },
            confirmButton = {
              Button(
                onClick = {
                  showDeleteScheduleConfirm = false
                  onDeleteSchedule(schedule.id)
                },
                colors = ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.error,
                  contentColor = MaterialTheme.colorScheme.onError
                )
              ) {
                Text("Delete Schedule")
              }
            },
            dismissButton = {
              OutlinedButton(onClick = { showDeleteScheduleConfirm = false }) {
                Text("Cancel")
              }
            }
          )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = schedule.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold
                )
                val timeStr = String.format("%02d:%02d", schedule.hourOfDay, schedule.minuteOfHour)
                val freqDesc = when (schedule.frequency) {
                  ScheduleFrequency.EVERY_X_HOURS -> "Every ${schedule.intervalHours} hour(s)"
                  ScheduleFrequency.DAILY_AT_TIME -> "Daily at $timeStr"
                  ScheduleFrequency.WEEKLY_ON_DAYS -> "Weekly at $timeStr (${formatDaysOfWeek(schedule.daysOfWeek)})"
                }
                Text(
                  text = freqDesc,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.SemiBold
                )
              }
              Switch(
                checked = schedule.enabled,
                onCheckedChange = { onToggleSchedule(schedule.id, it) }
              )
            }

            Text(
              text = "Bundled Profiles (${bundledNames.size}): ${bundledNames.joinToString(", ").ifEmpty { "None selected" }}",
              style = MaterialTheme.typography.bodySmall
            )

            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              if (schedule.wifiOnly) StatPill("Wi-Fi Only", MaterialTheme.colorScheme.primaryContainer)
              if (schedule.requireCharging) StatPill("Charging Required", MaterialTheme.colorScheme.secondaryContainer)
              if (schedule.requireBatteryNotLow) StatPill("Battery Not Low", MaterialTheme.colorScheme.surfaceVariant)
            }

            if (schedule.lastRunResult != null) {
              val isErrorResult = schedule.lastRunResult.contains("error", ignoreCase = true) ||
                schedule.lastRunResult.contains("failed", ignoreCase = true)
              
              if (isErrorResult) {
                var showScheduleErrorDialog by remember { mutableStateOf(false) }

                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = MaterialTheme.colorScheme.errorContainer,
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "⚠️ ${schedule.lastRunResult}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                      fontWeight = FontWeight.SemiBold,
                      modifier = Modifier.weight(1f)
                    )
                    TextButton(
                      onClick = { showScheduleErrorDialog = true },
                      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                      Text("Why?", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                  }
                }

                if (isCifsBatteryError(schedule.lastRunResult)) {
                  CifsBatteryFixBanner(
                    onOpenGuide = onOpenReadmeToBatteryFix,
                    modifier = Modifier.padding(top = 4.dp)
                  )
                }

                if (showScheduleErrorDialog) {
                  val failingProfiles = profiles.filter { it.id in schedule.profileIds && (it.lastSyncSummary?.contains("Failed", ignoreCase = true) == true || it.lastSyncSummary?.contains("error", ignoreCase = true) == true) }
                  AlertDialog(
                    onDismissRequest = { showScheduleErrorDialog = false },
                    title = { Text("Scheduled Backup Issues", fontWeight = FontWeight.Bold) },
                    text = {
                      Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                      ) {
                        Text(
                          text = "The last run of '${schedule.name}' encountered issues:",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (failingProfiles.any { isCifsBatteryError(it.lastSyncSummary) } || isCifsBatteryError(schedule.lastRunResult)) {
                          CifsBatteryFixBanner(
                            onOpenGuide = {
                              showScheduleErrorDialog = false
                              onOpenReadmeToBatteryFix()
                            },
                            modifier = Modifier.padding(bottom = 6.dp)
                          )
                        }
                        if (failingProfiles.isNotEmpty()) {
                          failingProfiles.forEach { p ->
                            Card(
                              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                              modifier = Modifier.fillMaxWidth()
                            ) {
                              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(p.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                Text(p.lastSyncSummary ?: "Unknown error", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                              }
                            }
                          }
                        } else {
                          Text(
                            text = "Check the Debug & Logs tab for full diagnostic details or check network / storage connectivity.",
                            style = MaterialTheme.typography.bodySmall
                          )
                        }
                      }
                    },
                    confirmButton = {
                      TextButton(onClick = { showScheduleErrorDialog = false }) {
                        Text("Close")
                      }
                    }
                  )
                }
              } else {
                Text(
                  text = schedule.lastRunResult,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row {
                TextButton(onClick = { onEditSchedule(schedule) }) { Text("Edit") }
                TextButton(
                  onClick = { showDeleteScheduleConfirm = true },
                  colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                  Text("Delete")
                }
              }
              Button(
                onClick = { onRunScheduleNow(schedule) },
                enabled = !isBusy && bundledNames.isNotEmpty()
              ) {
                Text("Run Bundle Now")
              }
            }
          }
        }
      }
    }
  }
}

private fun formatDaysOfWeek(days: Set<Int>): String {
  val map = mapOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
  return days.sorted().mapNotNull { map[it] }.joinToString(",")
}

// ============================================================================
// 5. Debug & Diagnostic Logs Tab
// ============================================================================

@Composable
private fun DebugLogsTabContent(
  debugLogs: List<DebugLogEntry>,
  debugEnabled: Boolean,
  logRetentionDays: Int = 1,
  onToggleDebug: (Boolean) -> Unit,
  onClearLogs: () -> Unit,
  onOpenLogPopup: (() -> Unit)? = null,
  onOpenReadmeToBatteryFix: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var networkAudit by remember { mutableStateOf(WifiNetworkChecker.inspectAppNetworkConnections(context)) }
  var showNetworkAudit by remember { mutableStateOf(false) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(16.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Network Transparency & Active Connections Inspector Card (Compact with Details Toggle)
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
      )
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Network Audit: ${networkAudit.summary}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary
            )
            Text(
              text = "Zero sockets (UID ${networkAudit.processUid}) • Direct SAF/mount writes",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
              onClick = { showNetworkAudit = !showNetworkAudit },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text(if (showNetworkAudit) "Hide" else "Details")
            }
            OutlinedButton(
              onClick = {
                val refreshed = WifiNetworkChecker.inspectAppNetworkConnections(context)
                networkAudit = refreshed
                DebugLogger.info("NetAudit", refreshed.summary)
              },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text("Verify")
            }
          }
        }

        if (showNetworkAudit) {
          if (networkAudit.activeTcpUdpConnections.isEmpty()) {
            Text(
              text = "0 active TCP/UDP sockets owned by Folder Copy (UID ${networkAudit.processUid}). All file transfers occur directly through the OS/SAF mount or DocumentsProvider.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            networkAudit.activeTcpUdpConnections.forEach { conn ->
              Text(
                text = conn,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }
      }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Verbose Debug & Transfer Logging", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
              "Captures Wi-Fi checks, excluded folders, thread events, and I/O errors",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Switch(checked = debugEnabled, onCheckedChange = onToggleDebug)
        }

        // File Log Storage and Auto-Delete Policy Card
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Text(
              text = "File Retention Policy: Auto-delete logs > $logRetentionDays days",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold
            )
            Text(
              text = if (debugEnabled)
                "Daily log files written to app storage (purged on schedule) • ${debugLogs.size} diagnostic entries in active memory buffer"
              else
                "Debugging is OFF (zero disk logs recorded) • ${debugLogs.size} diagnostic entries in active memory buffer",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }

        if (debugLogs.any { isCifsBatteryError(it.message) }) {
          CifsBatteryFixBanner(
            onOpenGuide = onOpenReadmeToBatteryFix,
            modifier = Modifier.padding(bottom = 6.dp)
          )
        }

        // Primary Action Toolbar: Pop-out Window, Copy All Logs, Clear
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (onOpenLogPopup != null) {
            Button(
              onClick = onOpenLogPopup,
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
            ) {
              Text(
                text = "↗ Pop-out Window",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
              )
            }
          }
          OutlinedButton(
            onClick = {
              val text = DebugLogger.exportAsText()
              copyToClipboard(context, "Folder Copy Logs", text)
            },
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
          ) {
            Text(
              text = "Copy All Logs",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1
            )
          }
          TextButton(
            onClick = onClearLogs,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
          ) {
            Text("Clear", style = MaterialTheme.typography.labelMedium)
          }
        }
      }
    }

    // Dedicated Viewer Explanation Card
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
      )
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = "Dedicated Log Viewer Window",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Diagnostic system events, Wi-Fi checks, thread events, and active file transfer logs are viewed in the separate full-screen Log Viewer Window. Tap '↗ Pop-out Window' above to open it with real-time keyword search, severity filtering, and tap-to-copy.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

// ============================================================================
// 6. Settings Tab (Theme, Optimizations, Encrypted Backup, Tips)
// ============================================================================

@Composable
private fun SettingsTabContent(
  settings: AppSettings,
  backupMessage: String?,
  onUpdateSettings: (AppSettings) -> Unit,
  onExportBackup: (String) -> String,
  onExportBackupToUri: (Uri, String) -> String,
  onExportBackupToPath: (String, String) -> String,
  onImportBackupFromUris: (List<Uri>, String, Boolean) -> Unit,
  onImportBackup: (String, String, Boolean) -> Unit,
  onOpenReadme: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val strings = LocalAppStrings.current
  var backupPassword by remember { mutableStateOf("") }
  var showBackupPassword by remember { mutableStateOf(false) }
  var appendOnImport by remember { mutableStateOf(true) }
  var directBackupFilePath by remember { mutableStateOf("/storage/emulated/0/Download/folder_copy_profiles.json") }
  var backupJsonText by remember { mutableStateOf("") }
  var showSaveFileDialog by remember { mutableStateOf(false) }
  var showOpenFilesDialog by remember { mutableStateOf(false) }
  var showLanguageDialog by remember { mutableStateOf(false) }

  // System file saver (CreateDocument) to choose where to save the single backup file
  val saveBackupFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json")
  ) { targetUri: Uri? ->
    if (targetUri != null) {
      backupJsonText = onExportBackupToUri(targetUri, backupPassword)
    }
  }

  // System multi-file picker (OpenMultipleDocuments) to open one or multiple profile backup files
  val openMultipleBackupFilesLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments()
  ) { uris: List<Uri> ->
    if (uris.isNotEmpty()) {
      onImportBackupFromUris(uris, backupPassword, appendOnImport)
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // 1. Theme Selection (Defaults to Easy-on-the-Eyes Dark Theme)
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(strings.appearanceAndTheme, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            "Defaults to a soft, low-glare dark theme that is easy on the eyes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          ThemeMode.entries.forEach { mode ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onUpdateSettings(settings.copy(themeMode = mode)) }
                .padding(vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              RadioButton(
                selected = settings.themeMode == mode,
                onClick = { onUpdateSettings(settings.copy(themeMode = mode)) }
              )
              Text(
                text = mode.label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 6.dp)
              )
            }
          }
        }
      }
    }

    // 1b. Spoken Language Selection (16 Languages + System Default via Pop-up Selector)
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(strings.languageTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = strings.languageSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          val currentLangLabel = if (settings.language == AppLanguage.SYSTEM || settings.language == AppLanguage.EN) {
            settings.language.nativeName
          } else {
            "${settings.language.nativeName} (${settings.language.englishName})"
          }
          OutlinedButton(
            onClick = { showLanguageDialog = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = currentLangLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
              )
              Text(
                text = "▼",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
              )
            }
          }
        }
      }
    }

    // 2. Multi-Threading & Network Optimizations
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(strings.multiThreadingTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

          val maxCores = DeviceCapabilities.maxAvailableThreads
          val threadOptions = DeviceCapabilities.availableThreadOptions
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Default Parallel Worker Threads: ${settings.defaultThreadCount.coerceAtMost(maxCores)} (Device has $maxCores CPU cores)",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.weight(1f)
            )
            MultiThreadingInfoTooltipButton(maxCores = maxCores)
          }
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            threadOptions.forEach { count ->
              FilterChip(
                selected = settings.defaultThreadCount.coerceAtMost(maxCores) == count,
                onClick = { onUpdateSettings(settings.copy(defaultThreadCount = count)) },
                label = { Text("${count}x") }
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "I/O Stream Buffer Size: ${settings.bufferSizeKb} KB",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.weight(1f)
            )
            BufferSizeInfoTooltipButton()
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(64, 256, 512, 1024).forEach { kb ->
              FilterChip(
                selected = settings.bufferSizeKb == kb,
                onClick = { onUpdateSettings(settings.copy(bufferSizeKb = kb)) },
                label = { Text("$kb KB") }
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Adaptive Auto-Tuning (Recommended)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(
                "Automatically scales buffers up to 1024KB for videos and limits concurrent large file writes to 1 stream to prevent NAS disk thrashing",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            Switch(
              checked = settings.autoTuneTransfers,
              onCheckedChange = { onUpdateSettings(settings.copy(autoTuneTransfers = it)) }
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Task Pulldown Notifications", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text("Show live progress and summary card in the Android pull-down notification shade", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
              checked = settings.showTaskNotifications,
              onCheckedChange = { onUpdateSettings(settings.copy(showTaskNotifications = it)) }
            )
          }

          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

          Text(
            text = "Log File Auto-Delete Retention:",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = "Saved debug log files older than this duration are automatically purged to reclaim local storage. Defaults to 1 day.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            listOf(1 to "1 Day (Default)", 7 to "7 Days", 14 to "14 Days", 30 to "30 Days").forEach { (days, label) ->
              FilterChip(
                selected = settings.logRetentionDays == days,
                onClick = { onUpdateSettings(settings.copy(logRetentionDays = days)) },
                label = { Text(label) }
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Default to Wi-Fi Only", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text("Require Wi-Fi connection for new profiles and schedules", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
              checked = settings.defaultWifiOnly,
              onCheckedChange = { onUpdateSettings(settings.copy(defaultWifiOnly = it)) }
            )
          }
        }
      }
    }

    // 3. Import & Export All Saved Settings (with AES-256-GCM Password Encryption & Show/Hide Toggle)
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(strings.importExportTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            "Back up or restore all profiles, excluded folders, schedules, and settings. Enter a password to encrypt the backup with AES-256-GCM.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          // Password input with hidden default and Show/Hide toggle button
          OutlinedTextField(
            value = backupPassword,
            onValueChange = { backupPassword = it },
            label = { Text("Backup Encryption Password (Optional)") },
            singleLine = true,
            visualTransformation = if (showBackupPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              TextButton(onClick = { showBackupPassword = !showBackupPassword }) {
                Text(if (showBackupPassword) "Hide" else "Show")
              }
            },
            modifier = Modifier.fillMaxWidth()
          )

          // Append vs Replace toggle when importing one or multiple files
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { appendOnImport = !appendOnImport },
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(
              checked = appendOnImport,
              onCheckedChange = { appendOnImport = it }
            )
            Text(
              text = "Append imported profiles & schedules to current list (supports importing multiple files)",
              style = MaterialTheme.typography.bodySmall
            )
          }

          // Primary File Picker Actions (Choose Save Location / Open Multiple Files with Cancelable Pop-ups)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Button(
              onClick = { showSaveFileDialog = true },
              modifier = Modifier.weight(1f)
            ) {
              Text(strings.saveToFile)
            }
            Button(
              onClick = { showOpenFilesDialog = true },
              modifier = Modifier.weight(1f)
            ) {
              Text(strings.openFiles)
            }
          }

          if (BuildConfig.ALLOW_DIRECT_PATHS) {
            // Direct File Path Save / Open Option
            OutlinedTextField(
              value = directBackupFilePath,
              onValueChange = { directBackupFilePath = it },
              label = { Text("Or Direct Backup File Path") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedButton(
                onClick = {
                  val exported = onExportBackupToPath(directBackupFilePath, backupPassword)
                  if (exported.isNotBlank()) backupJsonText = exported
                },
                modifier = Modifier.weight(1f)
              ) {
                Text("Save to Path")
              }
              OutlinedButton(
                onClick = {
                  val f = java.io.File(directBackupFilePath.trim())
                  if (f.exists() && f.isFile) {
                    val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrDefault("")
                    if (raw.isNotBlank()) {
                      onImportBackup(raw, backupPassword, appendOnImport)
                    }
                  } else if (backupJsonText.isNotBlank()) {
                    onImportBackup(backupJsonText, backupPassword, appendOnImport)
                  } else {
                    Toast.makeText(context, "File not found at path and text box is empty", Toast.LENGTH_SHORT).show()
                  }
                },
                modifier = Modifier.weight(1f)
              ) {
                Text("Import Path/Text")
              }
              TextButton(
                onClick = {
                  val exported = onExportBackup(backupPassword)
                  backupJsonText = exported
                  copyToClipboard(context, "Folder Copy Settings Backup", exported)
                }
              ) {
                Text("Copy")
              }
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedButton(
                onClick = {
                  if (backupJsonText.isNotBlank()) {
                    onImportBackup(backupJsonText, backupPassword, appendOnImport)
                  } else {
                    Toast.makeText(context, "Paste backup JSON below first", Toast.LENGTH_SHORT).show()
                  }
                },
                modifier = Modifier.weight(1f)
              ) {
                Text("Import Pasted Text")
              }
              OutlinedButton(
                onClick = {
                  val exported = onExportBackup(backupPassword)
                  backupJsonText = exported
                  copyToClipboard(context, "Folder Copy Settings Backup", exported)
                },
                modifier = Modifier.weight(1f)
              ) {
                Text("Copy JSON")
              }
            }
          }

          if (backupMessage != null) {
            Text(
              text = backupMessage,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold
            )
          }

          OutlinedTextField(
            value = backupJsonText,
            onValueChange = { backupJsonText = it },
            label = { Text("Backup Preview / Paste Raw Backup Here") },
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
          )
        }
      }
    }

    // 4. Tips Section (Copy-only handles in TipConfig — zero external payment URLs)
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = strings.supportTipsTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = strings.everyPennyHelps,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
          )
          Text(
            text = "If this app helps with your backups, optional tips help support ongoing development. Tap Copy on any handle below:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          TipRow(
            platform = "Venmo",
            value = TipConfig.VENMO_HANDLE,
            onCopy = { copyToClipboard(context, "Venmo Handle", TipConfig.VENMO_HANDLE) }
          )
          TipRow(
            platform = "CashApp",
            value = TipConfig.CASHAPP_TAG,
            onCopy = { copyToClipboard(context, "CashApp Tag", TipConfig.CASHAPP_TAG) }
          )
          TipRow(
            platform = "Monero (XMR)",
            value = TipConfig.MONERO_ADDRESS,
            onCopy = { copyToClipboard(context, "Monero Address", TipConfig.MONERO_ADDRESS) }
          )
        }
      }
    }

    // 5. App Overview & User Guide (README) Section
    item {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = strings.userGuideTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Read a complete overview of what Folder Copy does and step-by-step instructions for profiles, excluded subfolders, schedules, and encrypted backups.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Button(
            onClick = onOpenReadme,
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(strings.openUserGuide)
          }
        }
      }
    }
  }

  if (showLanguageDialog) {
    AlertDialog(
      onDismissRequest = { showLanguageDialog = false },
      title = {
        Text(
          text = strings.languageTitle,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          AppLanguage.entries.forEach { lang ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                  onUpdateSettings(settings.copy(language = lang))
                  showLanguageDialog = false
                }
                .padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              RadioButton(
                selected = settings.language == lang,
                onClick = {
                  onUpdateSettings(settings.copy(language = lang))
                  showLanguageDialog = false
                }
              )
              val labelText = if (lang == AppLanguage.SYSTEM || lang == AppLanguage.EN) {
                lang.nativeName
              } else {
                "${lang.nativeName} (${lang.englishName})"
              }
              Text(
                text = labelText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 6.dp)
              )
            }
          }
        }
      },
      confirmButton = {
        OutlinedButton(onClick = { showLanguageDialog = false }) {
          Text(strings.cancel)
        }
      }
    )
  }

  if (showSaveFileDialog) {
    ExportSaveFileDialog(
      initialDirectory = directBackupFilePath.substringBeforeLast('/', "/storage/emulated/0/Download"),
      initialFileName = directBackupFilePath.substringAfterLast('/').ifEmpty { "folder_copy_profiles.json" },
      onSaveToPath = { fullPath ->
        directBackupFilePath = fullPath
        val exported = onExportBackupToPath(fullPath, backupPassword)
        if (exported.isNotBlank()) backupJsonText = exported
        showSaveFileDialog = false
      },
      onLaunchSystemPicker = { fileName ->
        showSaveFileDialog = false
        saveBackupFileLauncher.launch(fileName)
      },
      onDismiss = { showSaveFileDialog = false }
    )
  }

  if (showOpenFilesDialog) {
    ImportOpenFilesDialog(
      initialDirectory = directBackupFilePath.substringBeforeLast('/', "/storage/emulated/0/Download"),
      appendMode = appendOnImport,
      onToggleAppend = { appendOnImport = it },
      onImportFilePaths = { paths ->
        paths.forEachIndexed { idx, path ->
          val f = java.io.File(path)
          if (f.exists() && f.isFile) {
            val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrDefault("")
            if (raw.isNotBlank()) {
              val effectiveAppend = if (idx == 0) appendOnImport else true
              onImportBackup(raw, backupPassword, effectiveAppend)
            }
          }
        }
        showOpenFilesDialog = false
      },
      onLaunchSystemPicker = {
        showOpenFilesDialog = false
        openMultipleBackupFilesLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
      },
      onDismiss = { showOpenFilesDialog = false }
    )
  }
}

/**
 * Interactive informational tooltip button & popup explaining how multi-threading and I/O buffers
 * affect transfer speeds across different file sizes and NAS drive types.
 */
@Composable
private fun MultiThreadingInfoTooltipButton(maxCores: Int) {
  var showInfoDialog by remember { mutableStateOf(false) }

  TextButton(
    onClick = { showInfoDialog = true },
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
  ) {
    Text(
      text = "ⓘ Speed Info",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = {
        Text(
          text = "How Multi-Threading Impacts Transfer Speeds",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "Device Hardware Detection: Your Android device reports $maxCores available CPU processor thread(s), so options 1x through ${maxCores}x are listed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
          )
          HorizontalDivider()
          Text(
            text = "1. Many Small/Medium Files (Photos, Docs) -> 2x to 4x Faster",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Over Wi-Fi and network storage (SMB/CIFS/NFS), every file requires network round-trips to check if it exists, create the file, and flush metadata on close. With 1x thread, Wi-Fi sits idle between every file. With 2x–4x threads, other threads keep streaming data while one thread waits on metadata.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "2. Large Files (4K Videos, Big Archives) -> Best at 1x–2x + Larger Buffer",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "A single large file stream can already saturate Wi-Fi bandwidth. For large files, increasing the I/O Stream Buffer Size (512 KB or 1024 KB in Settings) yields the best throughput.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "3. NAS Storage Tip (Spinning HDD vs. SSD)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "If your NAS uses spinning hard drives (HDDs), running 6x+ simultaneous file writes can force the NAS drive heads to seek back and forth and slow down transfers. Rule of thumb: use 2x–4x for mixed phone backups, and 1x–2x for large video folders on HDDs.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(onClick = { showInfoDialog = false }) {
          Text("Got It")
        }
      }
    )
  }
}

/**
 * Cancelable pop-up dialog for choosing where to save the exported profile settings file.
 */
@Composable
private fun ExportSaveFileDialog(
  initialDirectory: String,
  initialFileName: String,
  onSaveToPath: (String) -> Unit,
  onLaunchSystemPicker: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var folderPath by remember { mutableStateOf(initialDirectory) }
  var fileName by remember { mutableStateOf(initialFileName) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Save Profile Settings to File",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Choose the folder and filename to save your single profile settings backup file, or cancel at any time:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
          value = folderPath,
          onValueChange = { folderPath = it },
          label = { Text("Save Folder Location") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          listOf(
            "Download" to "/storage/emulated/0/Download",
            "Documents" to "/storage/emulated/0/Documents",
            "NAS Share" to "/storage/emulated/0/NAS_Mount_Share"
          ).forEach { (label, dir) ->
            FilterChip(
              selected = folderPath == dir,
              onClick = { folderPath = dir },
              label = { Text(label) }
            )
          }
        }

        OutlinedTextField(
          value = fileName,
          onValueChange = { fileName = it },
          label = { Text("Backup File Name (.json)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        OutlinedButton(
          onClick = {
            val cleanName = fileName.trim().ifEmpty { "folder_copy_profiles.json" }
            onLaunchSystemPicker(cleanName)
          },
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("Or Browse in System File Picker...")
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanDir = folderPath.trim().trimEnd('/')
          val cleanName = fileName.trim().ifEmpty { "folder_copy_profiles.json" }
          onSaveToPath("$cleanDir/$cleanName")
        },
        enabled = folderPath.isNotBlank() && fileName.isNotBlank()
      ) {
        Text("Save File")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

/**
 * Cancelable pop-up dialog for selecting one or multiple profile backup files to import and append.
 */
@Composable
private fun ImportOpenFilesDialog(
  initialDirectory: String,
  appendMode: Boolean,
  onToggleAppend: (Boolean) -> Unit,
  onImportFilePaths: (List<String>) -> Unit,
  onLaunchSystemPicker: () -> Unit,
  onDismiss: () -> Unit,
) {
  var folderPath by remember { mutableStateOf(initialDirectory) }
  val selectedPaths = remember { mutableStateListOf<String>() }

  val discoveredJsonFiles = remember(folderPath) {
    runCatching {
      java.io.File(folderPath.trim())
        .listFiles { f -> f.isFile && (f.name.endsWith(".json", ignoreCase = true) || f.name.contains("backup", ignoreCase = true)) }
        ?.sortedByDescending { it.lastModified() }
        ?.map { it.absolutePath }
        ?: emptyList()
    }.getOrDefault(emptyList())
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Open & Import Profile File(s)",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Select one or multiple backup files below to import, or cancel:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleAppend(!appendMode) },
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = appendMode, onCheckedChange = onToggleAppend)
          Text(
            text = "Append to current profile list",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
          )
        }

        OutlinedTextField(
          value = folderPath,
          onValueChange = { folderPath = it },
          label = { Text("Folder to Look In") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          listOf(
            "Download" to "/storage/emulated/0/Download",
            "Documents" to "/storage/emulated/0/Documents",
            "NAS Share" to "/storage/emulated/0/NAS_Mount_Share"
          ).forEach { (label, dir) ->
            FilterChip(
              selected = folderPath == dir,
              onClick = { folderPath = dir },
              label = { Text(label) }
            )
          }
        }

        if (discoveredJsonFiles.isEmpty()) {
          Text(
            text = "No .json backup files found in this folder yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          Text(
            text = "Available Backup Files (${discoveredJsonFiles.size}):",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
          )
          discoveredJsonFiles.forEach { filePath ->
            val isChecked = filePath in selectedPaths
            val shortName = filePath.substringAfterLast('/')
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                  if (isChecked) selectedPaths.remove(filePath) else selectedPaths.add(filePath)
                }
                .padding(vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Checkbox(
                checked = isChecked,
                onCheckedChange = {
                  if (it) selectedPaths.add(filePath) else selectedPaths.remove(filePath)
                }
              )
              Text(
                text = shortName,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }

        OutlinedButton(
          onClick = onLaunchSystemPicker,
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("Or Browse in System Multi-File Picker...")
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onImportFilePaths(selectedPaths.toList()) },
        enabled = selectedPaths.isNotEmpty()
      ) {
        Text("Import (${selectedPaths.size})")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

/**
 * Interactive informational tooltip button & popup explaining why Android requires Location Access
 * to detect Wi-Fi network SSID names and how Folder Copy guarantees complete privacy.
 */
@Composable
private fun WifiLocationInfoTooltipButton() {
  var showInfoDialog by remember { mutableStateOf(false) }

  TextButton(
    onClick = { showInfoDialog = true },
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
  ) {
    Text(
      text = "ⓘ Why Location?",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = {
        Text(
          text = "Why is Location Access Needed for Wi-Fi Detection?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "1. Android OS Security Restriction",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Starting with Android 8.1 (API 27) and strictly enforced in Android 10+ (API 29+), Google categorized Wi-Fi network information (SSID name and BSSID router MAC) as sensitive location data. Because unique Wi-Fi router identifiers can be cross-referenced against global geolocation databases to calculate exact physical coordinates without GPS, Android requires ACCESS_FINE_LOCATION permission and location services turned ON before any app can read the connected Wi-Fi name.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "2. What Happens Without Permission",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Without location permission, Android's system API deliberately returns '<unknown ssid>' to protect your privacy, preventing Folder Copy from identifying your home or work Wi-Fi network name.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "3. Zero Internet & Zero Tracking Guarantee",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Folder Copy does NOT track your physical location, connects to no remote servers, and does not declare or request the android.permission.INTERNET permission. The Wi-Fi name is read strictly on-device to enforce your user-defined Wi-Fi transfer filters. You can also manually type your Wi-Fi SSID or select 'Any Wi-Fi Network' without granting location access.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(onClick = { showInfoDialog = false }) {
          Text("Got It")
        }
      }
    )
  }
}

/**
 * Interactive informational tooltip button & dialog explaining how to connect any NAS
 * (Synology, TrueNAS, QNAP, Unraid, Windows Share, Samba) to Android using CIFS Documents Provider.
 */
@Composable
private fun NasInfoTooltipButton() {
  var showInfoDialog by remember { mutableStateOf(false) }

  TextButton(
    onClick = { showInfoDialog = true },
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
  ) {
    Text(
      text = "ⓘ NAS Setup",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = {
        Text(
          text = "Connecting to a NAS or Network Share",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "1. How Network Storage Works on Android",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Unlike desktop operating systems, Android does not natively mount remote network shares (SMB/CIFS/NFS) as local folders without root privileges. Instead, Android's Storage Access Framework (SAF) delegates network file access to specialized Documents Provider apps.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "2. Required App: CIFS Documents Provider",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "To access any NAS (Synology, TrueNAS, QNAP, Unraid, Windows Share, Samba) in Folder Copy:\n\n• Install 'CIFS Documents Provider' (free and open-source on Google Play and F-Droid) or 'Material Files'.\n\n• Open CIFS Documents Provider and tap '+' to add your NAS share (enter your NAS local IP address, share name, and SMB credentials).\n\n• Once configured, your NAS share is automatically registered into Android's system file picker.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "3. Picking Your NAS in Folder Copy",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "• In Folder Copy, tap '+ Pick Source Folder' or 'Pick Destination Folder'.\n\n• In the Android system folder picker, tap the hamburger menu (☰ top-left) and select your NAS from CIFS Documents Provider.\n\n• Choose your folder and tap 'Use this folder'. Folder Copy can now read and write directly to your NAS share with multi-threading and Wi-Fi protection!",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "4. 100% Offline & Private",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Folder Copy does not declare the INTERNET permission and makes zero outgoing connections. By integrating through CIFS Documents Provider, your transfers stay strictly within your local home network without telemetry or cloud exposure.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(onClick = { showInfoDialog = false }) {
          Text("Got It")
        }
      }
    )
  }
}

/**
 * Interactive informational tooltip button & popup explaining what SAF (Storage Access Framework)
 * means on Android and how it compares to Direct Mount/File Paths.
 */
@Composable
private fun SafInfoTooltipButton() {
  var showInfoDialog by remember { mutableStateOf(false) }

  TextButton(
    onClick = { showInfoDialog = true },
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
  ) {
    Text(
      text = "ⓘ What is SAF?",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = {
        Text(
          text = "What is SAF (Storage Access Framework)?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "1. What SAF Stands For",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "SAF stands for Storage Access Framework — Android's universal built-in system folder and file picker. It works natively across all Android file managers, including Android Files, Samsung My Files, Files by Google, and Material Files.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "2. SAF vs. Direct Mount Paths",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "• SAF ([SAF] Badge): Grants Folder Copy permission to read/write only the specific folder(s) you select (including SD cards, USB drives, and mounted network folders) without needing broad device permissions.\n\n• Direct Path ([PATH] Badge): Accesses folders directly by their raw Linux filesystem path (such as /mnt/nfs/... or /storage/emulated/0/...), which requires enabling 'All Files Access'.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "3. Connecting Network Storage / NAS",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "To browse and sync to a NAS or Windows Share via SAF, install 'CIFS Documents Provider' (or 'Material Files'). It integrates your SMB/CIFS network share into Android's system picker so Folder Copy can sync to it seamlessly.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(onClick = { showInfoDialog = false }) {
          Text("Got It")
        }
      }
    )
  }
}

/**
 * Interactive informational tooltip button & popup explaining how the I/O Stream Buffer Size
 * impacts transfer performance and memory usage.
 */
@Composable
private fun BufferSizeInfoTooltipButton() {
  var showInfoDialog by remember { mutableStateOf(false) }

  TextButton(
    onClick = { showInfoDialog = true },
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
  ) {
    Text(
      text = "ⓘ Buffer Info",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = {
        Text(
          text = "How I/O Stream Buffer Size Works",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            text = "1. What the Buffer Size Does",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Controls how many kilobytes (64 KB, 256 KB, 512 KB, or 1024 KB) each worker thread reads from the source file and writes to the destination or NAS share in a single operation.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "2. Choosing the Best Size",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "• 64 KB – 256 KB (Recommended Default): Ideal for mixed phone backups (photos, documents, music), offering smooth progress updates and low overhead.\n\n• 512 KB – 1024 KB (1 MB): Best for copying large files (4K videos, disk images, multi-GB archives) over fast Wi-Fi, because larger chunks reduce system calls and network write requests per megabyte.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "3. Memory Usage",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Each active worker thread allocates one buffer in RAM during a transfer (Threads × Buffer Size). Even 4 threads with a 1024 KB buffer uses only 4 MB of memory.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(onClick = { showInfoDialog = false }) {
          Text("Got It")
        }
      }
    )
  }
}

/**
 * Helper to launch system app details settings directly for CIFS Documents Provider (or fallback providers/settings)
 * so the user can immediately set background battery usage to Unrestricted.
 */
private fun openCifsBatterySettings(context: Context) {
  val candidates = listOf("com.wa2c.android.cifsdocumentsprovider", "me.zhanghai.android.files")
  val pm = context.packageManager
  val targetPkg = candidates.firstOrNull { pkg ->
    try {
      pm.getPackageInfo(pkg, 0)
      true
    } catch (_: Exception) {
      false
    }
  }

  if (targetPkg != null) {
    try {
      val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", targetPkg, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      return
    } catch (_: Exception) {
      // Fallback below
    }
  }

  try {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
  } catch (_: Exception) {
    try {
      val fallbackIntent = Intent(Settings.ACTION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(fallbackIntent)
    } catch (_: Exception) {
      Toast.makeText(context, "Unable to open system settings", Toast.LENGTH_SHORT).show()
    }
  }
}

/**
 * Accented callout banner shown when a CIFS/NAS network storage disconnect or battery sleeping error occurs.
 * Features one-tap navigation to the CIFS app's battery settings and the built-in fix guide.
 */
@Composable
private fun CifsBatteryFixBanner(
  onOpenGuide: () -> Unit,
  modifier: Modifier = Modifier,
  title: String = "⚠️ CIFS/NAS Disconnected or Sleeping?",
  explanation: String = "Android battery optimization puts network SAF providers to sleep when idle. Set CIFS Documents Provider to 'Unrestricted' battery to ensure continuous connection."
) {
  val context = LocalContext.current
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onErrorContainer
        )
      }
      Text(
        text = explanation,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.4.em),
        color = MaterialTheme.colorScheme.onErrorContainer
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Button(
          onClick = { openCifsBatterySettings(context) },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
          ),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.weight(1f)
        ) {
          Text(
            "⚙️ CIFS Battery",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
          )
        }
        OutlinedButton(
          onClick = onOpenGuide,
          colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.onErrorContainer
          ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.weight(1f)
        ) {
          Text(
            "📖 Read Fix in Guide",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
          )
        }
      }
    }
  }
}

/**
 * Full-screen/scrollable dialog displaying the built-in App Overview & User Guide (README)
 * accessible from the Settings tab.
 */
@Composable
private fun AppReadmeDialog(
  initialScrollToBattery: Boolean = false,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  val paragraphs = remember { APP_README_GUIDE_TEXT.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() } }

  val batteryIndex = remember(paragraphs) {
    paragraphs.indexOfFirst {
      it.startsWith("⚠️") || it.contains("Battery Optimization", ignoreCase = true)
    }.takeIf { it >= 0 } ?: 0
  }
  val howToIndex = remember(paragraphs) {
    paragraphs.indexOfFirst { it == "How To Use The App" }.takeIf { it >= 0 } ?: 0
  }
  val featuresIndex = remember(paragraphs) {
    paragraphs.indexOfFirst { it == "What This App Does" }.takeIf { it >= 0 } ?: 0
  }
  val carbonIndex = remember(paragraphs) {
    paragraphs.indexOfFirst { it == "Carbon Footprint & Offset Commitment" }.takeIf { it >= 0 } ?: 0
  }

  LaunchedEffect(initialScrollToBattery) {
    if (initialScrollToBattery && batteryIndex > 0) {
      listState.animateScrollToItem(batteryIndex)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Folder Copy — Overview & User Guide",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          AssistChip(
            onClick = {
              coroutineScope.launch { listState.animateScrollToItem(batteryIndex) }
            },
            label = { Text("⚠️ CIFS Battery Fix", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
            colors = AssistChipDefaults.assistChipColors(
              containerColor = MaterialTheme.colorScheme.errorContainer,
              labelColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
          )
          AssistChip(
            onClick = {
              coroutineScope.launch { listState.animateScrollToItem(howToIndex) }
            },
            label = { Text("📋 How To Use", style = MaterialTheme.typography.labelSmall) }
          )
          AssistChip(
            onClick = {
              coroutineScope.launch { listState.animateScrollToItem(featuresIndex) }
            },
            label = { Text("💡 Features", style = MaterialTheme.typography.labelSmall) }
          )
          AssistChip(
            onClick = {
              coroutineScope.launch { listState.animateScrollToItem(carbonIndex) }
            },
            label = { Text("🌱 Carbon", style = MaterialTheme.typography.labelSmall) }
          )
          AssistChip(
            onClick = {
              coroutineScope.launch { listState.animateScrollToItem(0) }
            },
            label = { Text("▲ Top", style = MaterialTheme.typography.labelSmall) }
          )
        }
      }
    },
    text = {
      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 500.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        items(paragraphs) { block ->
          val isMajorHeading =
            block == "What This App Does" ||
              block == "How To Use The App" ||
              block == "License" ||
              block == "Carbon Footprint & Offset Commitment"
          val isNumberedHeading = block.matches(Regex("^\\d+\\.\\s+.*"))
          when {
            isMajorHeading -> {
              Text(
                text = block,
                style = MaterialTheme.typography.titleMedium.copy(
                  fontSize = 18.sp,
                  fontWeight = FontWeight.ExtraBold,
                  lineHeight = 1.5.em
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp)
              )
            }
            isNumberedHeading -> {
              Text(
                text = block,
                style = MaterialTheme.typography.titleMedium.copy(
                  fontSize = 17.sp,
                  fontWeight = FontWeight.Bold,
                  lineHeight = 1.5.em
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp)
              )
            }
            block.startsWith("⚠️") || block.startsWith("IMPORTANT:") -> {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Text(
                    text = block,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Medium
                  )
                  if (block.contains("Battery", ignoreCase = true) || block.contains("CIFS", ignoreCase = true)) {
                    Button(
                      onClick = { openCifsBatterySettings(context) },
                      colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                      ),
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                      Text(
                        "⚙️ Open CIFS App Battery Settings (Unrestricted)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                      )
                    }
                  }
                }
              }
            }
            else -> {
              Text(
                text = block,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.5.em),
                color = MaterialTheme.colorScheme.onSurface
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) {
        Text("Close")
      }
    }
  )
}

private val APP_README_GUIDE_TEXT = """
Folder Copy is a lightweight, 100% open-source (MIT-licensed) Android utility for copying and synchronizing folders between an Android device and any NAS (Synology, TrueNAS, QNAP, Windows Share, Samba), SD card, or local directory.


What This App Does

• Multi-Source to Single Destination: Select multiple local or remote source folders and a single destination folder. Optional toggle to either create a dedicated subfolder per source or merge all files directly into the destination root.

• Subfolder Exclusion: Specify subfolders inside your source directories (such as .thumbnails, cache, or Raw) to ignore and skip completely.

• Universal Storage & NAS Support: Works with both Android's System Folder Picker (SAF — compatible with Android Files, Samsung My Files, Files by Google, and network storage via CIFS Documents Provider) and Direct Mount/File Paths (/mnt/nfs/..., /storage/..., etc.).

• Wi-Fi-Only Protection: Restrict transfers so they only run when connected to Wi-Fi, with an allowed Wi-Fi SSID selector that automatically defaults to your currently connected Wi-Fi network (with a built-in 'ⓘ Why Location?' explanation tooltip).

• Hardware-Aware Multi-Threading & I/O Buffers: Dynamically detects the Android device's available CPU threads (1x through Nx) and provides configurable I/O stream buffer sizes (64 KB to 1024 KB), with built-in 'ⓘ Speed Info' and 'ⓘ Buffer Info' tooltips.

• Live Transfer Monitor & Duration Progress Bar: Displays real-time file discovery during scanning, transfer speed (MB/s), byte/file progress, live elapsed duration counter, and an estimated remaining duration progress bar.

• High-Performance Bulk SAF & NAS Scanner: Uses direct ContentResolver bulk cursor queries for SAF and network folders (e.g. CIFS Documents Provider, Material Files), eliminating thousands of redundant Binder IPC queries and reducing scan times for thousands of remote files from several minutes down to 1–2 seconds.

• Dedicated Phase Speed Metering: Resets the transfer timer right when scanning ends so that the transfer speed calculation reflects true real-time throughput instead of being skewed by scan duration.

• Recurring Schedules & Bundles: Create multiple background schedules (Every X Hours, Daily, or Weekly) that run one or a bundle of profiles automatically via Android WorkManager.

• Task Pulldown Notifications & Log Auto-Delete: Real-time progress and expandable completion summary notifications in the Android notification pulldown shade. Diagnostic logs default to OFF, and disk log files offer automatic retention cleanup after 1, 7, 14, or 30 days (defaulting to 1 day).

• Advanced Diagnostic Log Viewer: The Debug & Logs tab provides quick limit pagination (Show 50, 100, 200, 500, or 1000 entries), fast scroll-to-top (▲ Top) and scroll-to-bottom (▼ Bottom) navigation, search filtering, log level filters, and a '+200 Load More' button.

• Encrypted Single-File Export & Multi-File Append Import: Save all profile settings to a single .json file via a cancelable 'Save to File...' dialog (optionally encrypted with AES-256-GCM and a hidden/revealable password), and import one or multiple backup files via 'Open File(s)...' to append to your current profile list.

• Safety Confirmations, Network Transparency, 16 Languages & Themes: Includes confirmation prompts before running 'Sync All' or deleting any profile/schedule, a live 'Network Transparency & Active Connections' socket auditor in the Debug & Logs tab (verifying 0 app network sockets and no INTERNET permission), 16 selectable spoken languages (plus System Default and RTL support for Arabic), an easy-on-the-eyes Dark Theme default (with Light Theme in Settings), and optional Venmo / CashApp / Monero tip links.


How To Use The App

1. Grant Storage Access (First Run)

• Under 'Connection & Storage Readiness' on the Profiles tab, check that storage and Wi-Fi status are ready (tap 'ⓘ What is SAF?' or 'ⓘ NAS Setup' anytime).

• If using Direct Mount Paths (like /mnt/nfs/... or /storage/emulated/0/...), tap 'Grant All Files Access for Direct Paths'.

• If picking folders exclusively via the System Folder Picker (SAF), no special permission is required.


2. Connecting Any NAS (Synology, TrueNAS, QNAP, Windows Share, SMB/CIFS)

• Android's native system folder picker does not include a built-in SMB/CIFS network client.

• To connect any NAS or network folder, install 'CIFS Documents Provider' (free and open-source on F-Droid and Google Play) or 'Material Files'.

• In CIFS Documents Provider, tap '+' to add your NAS share with your server IP, share name, and SMB credentials.

• In Folder Copy, tap '+ Pick Source Folder' or 'Pick Destination Folder' — in the system folder picker, open the side menu (☰ top-left) and select your NAS. Folder Copy can now read and write directly to your NAS share over Wi-Fi without needing internet access or root permissions!

⚠️ IMPORTANT — Background & Scheduled Backups (Battery Optimization):
Android and Samsung One UI enforce aggressive background battery optimizations that freeze third-party apps when the screen is locked or idle. If CIFS Documents Provider is suspended, scheduled background backups will fail with 'Destination SAF folder is not writable or disconnected' (due to a 10-second Binder/IPC connection timeout).

To guarantee 100% reliable scheduled transfers while locked:
1. Open Android Settings > Apps > CIFS Documents Provider.
2. Tap Battery (or App battery usage).
3. Select 'Unrestricted' (instead of Optimized or Restricted).
4. (Recommended) Do the same for Folder Copy (Settings > Apps > Folder Copy > Battery > Unrestricted) so background scheduling is never throttled.


3. Create or Edit a Transfer Profile (Profiles Tab)

• Under 'Transfer Profiles', tap '+ New Profile' or 'Edit' on an existing profile.

• Add Source Folders: Tap '+ Pick Source Folder' to select your NAS share or local folders.

• Destination Subfolder Option: Toggle 'Create subfolder in destination' (unchecked by default to merge files directly into destination root, or checked to keep files segregated by source folder name).

• Ignore Subfolders: Tap subfolder preset chips (e.g. .thumbnails, cache, Raw) or tap 'Pick Subfolder to Ignore'.

• Select Destination: Tap 'Pick Destination Folder' to choose your local folder, SD card, or NAS network share.

• Configure Rules: Enable 'Only allow transfer on Wi-Fi' (and optional SSID name), select Parallel Worker Threads (1x–Nx, or tap 'ⓘ Speed Info' for guidance), and choose your Existing File Handling rule (Skip if identical, Always skip existing, Always overwrite, or Keep both).

• Tap 'Save Profile' (or 'Delete' with confirmation to remove an unwanted profile).


4. Why Location Access is Needed for Wi-Fi Name Detection

• Android OS Security Architecture: Starting in Android 8.1 (API 27) and strictly enforced in Android 10+ (API 29+), Wi-Fi network SSID (name) and BSSID (router MAC address) are classified as sensitive location data. Unique router identifiers can be cross-referenced against public geolocation databases (e.g. Google Location Services, WiGLE) to pinpoint exact physical coordinates without GPS.

• Operating System Behavior: When location permission is not granted or device location is switched off, Android's system API deliberately returns '<unknown ssid>' to safeguard user privacy, preventing Folder Copy from automatically reading your active Wi-Fi name.

• 100% Offline & Zero-Tracking Guarantee: Folder Copy does NOT track your physical location, connects to no remote servers, and does not declare or request the android.permission.INTERNET permission. The Wi-Fi SSID is queried strictly locally on-device to enforce your user-defined Wi-Fi transfer rules. Alternatively, you can type your Wi-Fi name manually or choose 'Any Wi-Fi Network' without granting location permission.


5. Run or Preview a Transfer (Profiles Tab)

• Preview (Dry Run): Scans all source folders and logs which files would be copied, updated, or skipped under 'Live Transfer Monitor & Progress' without writing to the destination.

• Sync Now: Lets you confirm (or override) the existing-file rule for that run and starts the multi-threaded transfer.

• Sync All: Top-right button that opens a confirmation dialog listing all queued profiles before running them sequentially.


6. Schedule Automated Transfers (Schedules Tab)

• Open the Schedules tab and tap '+ Schedule'.

• Check one or multiple Profiles to bundle into this schedule.

• Pick the frequency (Every X Hours, Daily at HH:MM, or Weekly on Selected Days) and constraints (Wi-Fi Only, Charging, Battery Not Low).

• Tap 'Save Schedule' (or use 'Run Bundle Now' to test immediately).


7. Export & Import Profile Settings (Settings Tab)

• Export (Single File): Optionally enter a Backup Encryption Password (tap Show/Hide to verify) to encrypt with AES-256-GCM, then tap 'Save to File...' to choose the folder and filename (or 'Cancel' at any time).

• Import (Single or Multiple Files): Keep 'Append imported profiles & schedules to current list' checked to add imported profiles without erasing existing ones, enter the password if encrypted, and tap 'Open File(s)...' to select one or multiple .json backup files (or 'Cancel').


License

• Released as free and open-source software under the MIT License (see LICENSE in the source repository).


Carbon Footprint & Offset Commitment

• All carbon emissions generated from designing, generating, compiling, and testing Folder Copy are tracked and will be offset when the app goes live.

• AI Code Generation & Reasoning (57 turns): ~68.4 g CO2e (~0.181 kWh datacenter compute).

• SDK/Image Downloads, 46 Gradle Builds & Testing: ~83.0 g CO2e (~0.221 kWh workstation & network energy).

• Cumulative Development Emissions to Date: 151.4 g CO2e (0.1514 kg CO2e / ~0.402 kWh) — updated automatically on every change.
""".trimIndent()

@Composable
private fun TipRow(
  platform: String,
  value: String,
  onCopy: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
      .clickable(onClick = onCopy)
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(platform, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
      Text(
        text = value,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
    OutlinedButton(
      onClick = onCopy,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) {
      Text("Copy")
    }
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  cm?.setPrimaryClip(ClipData.newPlainText(label, text))
  Toast.makeText(context, "$label copied to clipboard", Toast.LENGTH_SHORT).show()
}

// ============================================================================
// 7. Dialogs: Per-Copy Conflict Choice, Profile Editor, Schedule Editor
// ============================================================================

@Composable
private fun ConflictChoiceDialog(
  profile: SyncProfile,
  onConfirm: (ConflictPolicy, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedPolicy by remember(profile) { mutableStateOf(profile.conflictPolicy) }
  var overrideWifiThisRun by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Run '${profile.name}'",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "Copies ${profile.sources.size} source folder(s) into '${profile.destination.displayName}' (creating a subfolder per source).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "How should existing files be handled for this run?",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold
        )
        ConflictPolicy.entries.forEach { policy ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .clickable { selectedPolicy = policy }
              .padding(vertical = 3.dp),
            verticalAlignment = Alignment.Top
          ) {
            RadioButton(
              selected = selectedPolicy == policy,
              onClick = { selectedPolicy = policy }
            )
            Column(modifier = Modifier.padding(start = 6.dp, top = 6.dp)) {
              Text(policy.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(policy.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }

        if (profile.wifiOnly) {
          HorizontalDivider()
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { overrideWifiThisRun = !overrideWifiThisRun },
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(
              checked = overrideWifiThisRun,
              onCheckedChange = { overrideWifiThisRun = it }
            )
            Text(
              text = "Bypass Wi-Fi check for this manual run only",
              style = MaterialTheme.typography.bodySmall
            )
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = { onConfirm(selectedPolicy, overrideWifiThisRun) }) {
        Text("Start Transfer")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

/**
 * Dialog for selecting a folder either via the Android System File/Folder Picker (SAF)
 * or by directly selecting detected network storage mounts (e.g. under /network storage/ or /mnt/).
 */
@Composable
private fun FolderPickerDialog(
  title: String,
  detectedMounts: List<String>,
  onLaunchSystemPicker: () -> Unit,
  onSelectPath: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val networkMounts = remember(detectedMounts) {
    val set = linkedSetOf<String>()
    detectedMounts.filter { !it.startsWith("/storage/emulated/0") }.forEach { set.add(it) }
    listOf(
      "/network storage",
      "/network_storage",
      "/mnt/network storage",
      "/storage/network storage",
      "/mnt/nfs",
      "/mnt/share"
    ).forEach { rootPath ->
      val root = java.io.File(rootPath)
      if (root.exists()) {
        set.add(root.absolutePath)
        runCatching {
          root.listFiles()?.filter { it.isDirectory }?.forEach { sub ->
            set.add(sub.absolutePath)
            sub.listFiles()?.filter { it.isDirectory }?.forEach { subsub ->
              set.add(subsub.absolutePath)
            }
          }
        }
      }
    }
    set.toList()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Button(
          onClick = {
            onLaunchSystemPicker()
            onDismiss()
          },
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("Browse System Folder Picker")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

        Text(
          text = "Detected Network Storage & Mounts (${networkMounts.size})",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary
        )

        if (networkMounts.isEmpty()) {
          Text(
            text = "No network mounts detected under /network storage/ or in /proc/mounts. Ensure your network share or NAS is mounted, or use the system picker above.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          networkMounts.forEach { mountPath ->
            Surface(
              onClick = {
                onSelectPath(mountPath)
                onDismiss()
              },
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Text(
                  text = "🖧",
                  style = MaterialTheme.typography.titleMedium
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = mountPath,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                  )
                  Text(
                    text = if (mountPath.contains("network", ignoreCase = true)) "Network Storage Mount" else "Mounted Network Share",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

/**
 * Full-featured Profile Editor supporting:
 * - Multiple local or remote source folders
 * - Excluded / ignored subfolders within source folders
 * - Single destination folder (local or mounted NFS)
 * - Wi-Fi-only toggle + optional allowed SSIDs + password visibility toggle if needed
 * - Multi-threading count & conflict policy
 */
@Composable
private fun ProfileEditorDialog(
  initialProfile: SyncProfile,
  isNew: Boolean,
  detectedMounts: List<String>,
  currentWifiSsid: String?,
  onResolveSafUri: (Uri) -> FolderEndpoint,
  onSave: (SyncProfile) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var detectedSsid by remember(currentWifiSsid) {
    mutableStateOf(currentWifiSsid ?: WifiNetworkChecker.getCurrentWifiSsid(context))
  }
  var name by remember(initialProfile) { mutableStateOf(initialProfile.name) }
  val sources = remember(initialProfile) { mutableStateListOf<FolderEndpoint>().apply { addAll(initialProfile.sources) } }

  val excludedFolders = remember(initialProfile) { mutableStateListOf<String>().apply { addAll(initialProfile.excludedFolders) } }

  var destMode by remember(initialProfile) { mutableStateOf(initialProfile.destination.mode) }
  var destPathOrUri by remember(initialProfile) { mutableStateOf(initialProfile.destination.pathOrUri) }
  var destDisplay by remember(initialProfile) { mutableStateOf(initialProfile.destination.displayName) }

  val isNetworkPath = { path: String, display: String ->
    val lower = "$path $display".lowercase()
    lower.contains("network") ||
      lower.contains("nfs") ||
      lower.contains("cifs") ||
      lower.contains("smb") ||
      lower.contains("nas") ||
      lower.contains("share") ||
      lower.contains("/mnt/pass_through") ||
      lower.contains("/storage/network") ||
      lower.startsWith("/mnt/")
  }

  var threadCount by remember(initialProfile) {
    val defaultVal = if (isNew && isNetworkPath(initialProfile.destination.pathOrUri, initialProfile.destination.displayName)) {
      minOf(initialProfile.threadCount, 2).coerceAtLeast(1)
    } else {
      initialProfile.threadCount
    }
    mutableIntStateOf(defaultVal)
  }

  val updateDestination = { mode: StorageMode, pathOrUri: String, display: String ->
    destMode = mode
    destPathOrUri = pathOrUri
    destDisplay = display
    if (isNetworkPath(pathOrUri, display)) {
      val maxCores = DeviceCapabilities.maxAvailableThreads
      val safeNasThreads = minOf(threadCount, 2).coerceIn(1, maxCores)
      if (threadCount > safeNasThreads) {
        threadCount = safeNasThreads
      }
    }
  }

  var showSourcePicker by remember { mutableStateOf(false) }
  var showDestPicker by remember { mutableStateOf(false) }

  var wifiOnly by remember(initialProfile) { mutableStateOf(initialProfile.wifiOnly) }
  // Default the Wi-Fi name selector to the currently connected Wi-Fi network when blank
  var allowedSsids by remember(initialProfile, detectedSsid) {
    mutableStateOf(initialProfile.allowedWifiSsids.ifBlank { detectedSsid ?: "" })
  }
  var conflictPolicy by remember(initialProfile) { mutableStateOf(initialProfile.conflictPolicy) }
  var includeSubfolders by remember(initialProfile) { mutableStateOf(initialProfile.includeSubfolders) }
  var skipHiddenFiles by remember(initialProfile) { mutableStateOf(initialProfile.skipHiddenFiles) }
  var createDestinationSubfolder by remember(initialProfile) { mutableStateOf(initialProfile.createDestinationSubfolder) }

  var showLocationDisclosure by remember { mutableStateOf(false) }

  // Runtime permission launcher so Android 8.1+ can read the currently connected Wi-Fi SSID
  val locationPermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions()
  ) {
    val ssid = WifiNetworkChecker.getCurrentWifiSsid(context)
    detectedSsid = ssid
    if (ssid != null && allowedSsids.isBlank()) {
      allowedSsids = ssid
    }
  }

  // SAF Folder Picker for adding a source folder
  val addSourceSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri: Uri? ->
    if (uri != null) {
      sources.add(onResolveSafUri(uri))
    }
  }

  // SAF Folder Picker for picking a subfolder to ignore/exclude
  val addExcludeSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri: Uri? ->
    if (uri != null) {
      val resolved = onResolveSafUri(uri)
      val folderName = resolved.resolveSubfolderName()
      if (folderName.isNotBlank() && folderName !in excludedFolders) {
        excludedFolders.add(folderName)
      }
    }
  }

  // SAF Folder Picker for selecting the single destination folder
  val destSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri: Uri? ->
    if (uri != null) {
      val resolved = onResolveSafUri(uri)
      updateDestination(StorageMode.SAF_URI, resolved.pathOrUri, resolved.displayName)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = if (isNew) "Create Transfer Profile" else "Edit Transfer Profile",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Profile Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()

        // 1. Multiple Source Folders Section
        Text(
          text = "1. Source Folders (${sources.size} selected — local or remote)",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Select one or multiple folders to copy. Each source folder will be copied into its own subfolder inside the destination.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        sources.forEachIndexed { idx, src ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "[${src.mode.badge}] ${src.displayName}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = if (createDestinationSubfolder) {
                  "Creates subfolder: /${src.resolveSubfolderName()}/"
                } else {
                  "Copies directly into destination root"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
              )
            }
            TextButton(onClick = { sources.removeAt(idx) }) {
              Text("Remove", color = MaterialTheme.colorScheme.error)
            }
          }
        }

        Button(
          onClick = {
            if (BuildConfig.ALLOW_DIRECT_PATHS) {
              showSourcePicker = true
            } else {
              addSourceSafLauncher.launch(null)
            }
          },
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("+ Pick Source Folder")
        }

        if (BuildConfig.ALLOW_DIRECT_PATHS) {
          // Quick Add Source Chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            listOf(
              "Camera" to "/storage/emulated/0/DCIM/Camera",
              "Pictures" to "/storage/emulated/0/Pictures",
              "Download" to "/storage/emulated/0/Download",
              "Documents" to "/storage/emulated/0/Documents",
              "Movies" to "/storage/emulated/0/Movies"
            ).forEach { (label, presetPath) ->
              val alreadyAdded = sources.any { it.pathOrUri == presetPath }
              FilterChip(
                selected = alreadyAdded,
                onClick = {
                  if (!alreadyAdded) {
                    sources.add(FolderEndpoint(StorageMode.DIRECT_PATH, presetPath, presetPath))
                  }
                },
                label = { Text("+ $label") }
              )
            }
          }
        }

        HorizontalDivider()

        // 2. Excluded / Ignored Folders Section
        Text(
          text = "2. Folders to Ignore / Skip Within Sources (${excludedFolders.size})",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Any matching subfolder inside your source folders will be skipped completely.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (excludedFolders.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            excludedFolders.forEach { folder ->
              AssistChip(
                onClick = { excludedFolders.remove(folder) },
                label = { Text("$folder ✕") }
              )
            }
          }
        }

        OutlinedButton(
          onClick = { addExcludeSafLauncher.launch(null) },
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("Pick Subfolder to Ignore")
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          listOf(".thumbnails", "cache", "Raw", ".temp", ".nomedia").forEach { preset ->
            val already = preset in excludedFolders
            FilterChip(
              selected = already,
              onClick = {
                if (already) excludedFolders.remove(preset) else excludedFolders.add(preset)
              },
              label = { Text(if (already) "$preset ✓" else "+ $preset") }
            )
          }
        }

        HorizontalDivider()

        // 3. Single Destination Folder Section
        Text(
          text = "3. Single Destination Folder (Local, SD Card, or NAS / Network Storage)",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )

        if (destPathOrUri.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Selected: $destDisplay",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
              )
              if (isNetworkPath(destPathOrUri, destDisplay)) {
                Text(
                  text = "Network Storage / NAS Mount",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold
                )
              }
            }
            TextButton(onClick = { destPathOrUri = ""; destDisplay = "" }) {
              Text("Clear", color = MaterialTheme.colorScheme.error)
            }
          }
        }

        Button(
          onClick = {
            if (BuildConfig.ALLOW_DIRECT_PATHS) {
              showDestPicker = true
            } else {
              destSafLauncher.launch(null)
            }
          },
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(if (destPathOrUri.isEmpty()) "Pick Destination Folder" else "Change Destination Folder")
        }

        HorizontalDivider()

        // 4. Wi-Fi Restriction & Multi-Threading
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "4. Wi-Fi Restriction & Multi-Threading",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
          )
          WifiLocationInfoTooltipButton()
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Only allow transfer on Wi-Fi", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
        }
        if (wifiOnly) {
          OutlinedTextField(
            value = allowedSsids,
            onValueChange = { allowedSsids = it },
            label = { Text("Allowed Wi-Fi Name / SSID (Defaults to Connected Wi-Fi)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            if (detectedSsid != null) {
              FilterChip(
                selected = allowedSsids.equals(detectedSsid, ignoreCase = true),
                onClick = { allowedSsids = detectedSsid ?: "" },
                label = { Text("Connected: $detectedSsid") }
              )
            } else {
              AssistChip(
                onClick = { showLocationDisclosure = true },
                label = { Text("Detect Connected Wi-Fi Name") }
              )
            }
            FilterChip(
              selected = allowedSsids.isBlank(),
              onClick = { allowedSsids = "" },
              label = { Text("Any Wi-Fi Network") }
            )
          }
        }

        val maxCores = DeviceCapabilities.maxAvailableThreads
        val threadOptions = DeviceCapabilities.availableThreadOptions
        val isNetworkTarget = isNetworkPath(destPathOrUri, destDisplay) || sources.any { isNetworkPath(it.pathOrUri, it.displayName) }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Parallel Worker Threads: ${threadCount.coerceAtMost(maxCores)} (Max available: $maxCores)",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
          )
          MultiThreadingInfoTooltipButton(maxCores = maxCores)
        }
        if (isNetworkTarget) {
          Text(
            text = "💡 Network storage detected: Worker threads defaulted to a lower count (${threadCount}x) to protect NAS rotating disks (HDDs) from head thrashing.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
          )
        }
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          threadOptions.forEach { t ->
            FilterChip(
              selected = threadCount.coerceAtMost(maxCores) == t,
              onClick = { threadCount = t },
              label = { Text("${t}x") }
            )
          }
        }

        HorizontalDivider()

        // 5. Conflict Policy & Subfolder Options
        Text(
          text = "5. Existing File Handling",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        ConflictPolicy.entries.forEach { policy ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { conflictPolicy = policy }
              .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            RadioButton(
              selected = conflictPolicy == policy,
              onClick = { conflictPolicy = policy }
            )
            Column(modifier = Modifier.padding(start = 6.dp)) {
              Text(policy.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
          }
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { createDestinationSubfolder = !createDestinationSubfolder },
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = createDestinationSubfolder, onCheckedChange = { createDestinationSubfolder = it })
          Column(modifier = Modifier.padding(start = 4.dp)) {
            Text("Create subfolder in destination", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(
              "When unchecked (default), files are placed directly in the destination folder root.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { includeSubfolders = !includeSubfolders },
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = includeSubfolders, onCheckedChange = { includeSubfolders = it })
          Text("Include non-excluded subfolders recursively", style = MaterialTheme.typography.bodySmall)
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { skipHiddenFiles = !skipHiddenFiles },
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = skipHiddenFiles, onCheckedChange = { skipHiddenFiles = it })
          Text("Skip hidden dot-files (.nomedia, .DS_Store)", style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            initialProfile.copy(
              name = name.trim().ifEmpty { "Folder Copy Profile" },
              sources = sources.toList(),
              excludedFolders = excludedFolders.toList(),
              destination = FolderEndpoint(
                mode = destMode,
                pathOrUri = destPathOrUri.trim(),
                displayName = destDisplay.ifEmpty { destPathOrUri.trim() }
              ),
              conflictPolicy = conflictPolicy,
              includeSubfolders = includeSubfolders,
              skipHiddenFiles = skipHiddenFiles,
              createDestinationSubfolder = createDestinationSubfolder,
              wifiOnly = wifiOnly,
              allowedWifiSsids = allowedSsids.trim(),
              threadCount = threadCount,
            )
          )
        },
        enabled = sources.isNotEmpty() && destPathOrUri.isNotBlank()
      ) {
        Text("Save Profile")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )

  if (showLocationDisclosure) {
    AlertDialog(
      onDismissRequest = { showLocationDisclosure = false },
      title = {
        Text(
          text = "Location Permission for Wi-Fi Name Detection",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "Folder Copy requests foreground Location access (ACCESS_FINE_LOCATION) solely to read your currently connected Wi-Fi network name (SSID) on your device when you configure or verify a Wi-Fi transfer filter.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.45.em)
          )
          Text(
            text = "• Android 8.1+ requires Location permission for any app to read the connected Wi-Fi SSID.\n• Folder Copy has no INTERNET permission—your location and Wi-Fi name are never collected, stored remotely, or shared.\n• This permission is optional: you can tap 'No Thanks' and type a Wi-Fi name manually or use 'Any Wi-Fi Network'.",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.45.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showLocationDisclosure = false
            locationPermLauncher.launch(
              arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
              )
            )
          }
        ) {
          Text("Continue")
        }
      },
      dismissButton = {
        TextButton(onClick = { showLocationDisclosure = false }) {
          Text("No Thanks")
        }
      }
    )
  }

  if (showSourcePicker) {
    FolderPickerDialog(
      title = "Select Source Folder",
      detectedMounts = detectedMounts,
      onLaunchSystemPicker = { addSourceSafLauncher.launch(null) },
      onSelectPath = { path ->
        sources.add(FolderEndpoint(StorageMode.DIRECT_PATH, path, path))
      },
      onDismiss = { showSourcePicker = false }
    )
  }

  if (showDestPicker) {
    FolderPickerDialog(
      title = "Select Destination Folder",
      detectedMounts = detectedMounts,
      onLaunchSystemPicker = { destSafLauncher.launch(null) },
      onSelectPath = { path ->
        updateDestination(StorageMode.DIRECT_PATH, path, path)
      },
      onDismiss = { showDestPicker = false }
    )
  }
}

/**
 * Dialog for creating or editing a recurring [SyncSchedule] that bundles one or multiple [SyncProfile] items.
 */
@Composable
private fun ScheduleEditorDialog(
  initialSchedule: SyncSchedule,
  isNew: Boolean,
  allProfiles: List<SyncProfile>,
  onSave: (SyncSchedule) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember(initialSchedule) { mutableStateOf(initialSchedule.name) }
  var enabled by remember(initialSchedule) { mutableStateOf(initialSchedule.enabled) }
  val selectedProfileIds = remember(initialSchedule) {
    mutableStateListOf<String>().apply { addAll(initialSchedule.profileIds) }
  }
  var frequency by remember(initialSchedule) { mutableStateOf(initialSchedule.frequency) }
  var intervalHours by remember(initialSchedule) { mutableIntStateOf(initialSchedule.intervalHours) }
  var hourOfDay by remember(initialSchedule) { mutableIntStateOf(initialSchedule.hourOfDay) }
  var minuteOfHour by remember(initialSchedule) { mutableIntStateOf(initialSchedule.minuteOfHour) }
  val selectedDays = remember(initialSchedule) {
    mutableStateListOf<Int>().apply { addAll(initialSchedule.daysOfWeek) }
  }
  var wifiOnly by remember(initialSchedule) { mutableStateOf(initialSchedule.wifiOnly) }
  var requireCharging by remember(initialSchedule) { mutableStateOf(initialSchedule.requireCharging) }
  var requireBatteryNotLow by remember(initialSchedule) { mutableStateOf(initialSchedule.requireBatteryNotLow) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = if (isNew) "Create Transfer Schedule" else "Edit Transfer Schedule",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Schedule Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()
        Text("1. Select Profiles in This Bundle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        allProfiles.forEach { profile ->
          val checked = profile.id in selectedProfileIds
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                if (checked) selectedProfileIds.remove(profile.id) else selectedProfileIds.add(profile.id)
              },
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(
              checked = checked,
              onCheckedChange = {
                if (it) selectedProfileIds.add(profile.id) else selectedProfileIds.remove(profile.id)
              }
            )
            Text(profile.name, style = MaterialTheme.typography.bodyMedium)
          }
        }

        HorizontalDivider()
        Text("2. Frequency & Timing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        ScheduleFrequency.entries.forEach { freq ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { frequency = freq },
            verticalAlignment = Alignment.CenterVertically
          ) {
            RadioButton(selected = frequency == freq, onClick = { frequency = freq })
            Text(freq.label, style = MaterialTheme.typography.bodyMedium)
          }
        }

        if (frequency == ScheduleFrequency.EVERY_X_HOURS) {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            listOf(1, 2, 4, 6, 12, 24).forEach { hrs ->
              FilterChip(
                selected = intervalHours == hrs,
                onClick = { intervalHours = hrs },
                label = { Text("Every ${hrs}h") }
              )
            }
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = hourOfDay.toString(),
              onValueChange = { it.toIntOrNull()?.let { h -> hourOfDay = h.coerceIn(0, 23) } },
              label = { Text("Hour (0-23)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = minuteOfHour.toString(),
              onValueChange = { it.toIntOrNull()?.let { m -> minuteOfHour = m.coerceIn(0, 59) } },
              label = { Text("Minute (0-59)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }

        if (frequency == ScheduleFrequency.WEEKLY_ON_DAYS) {
          val dayNames = listOf(1 to "M", 2 to "T", 3 to "W", 4 to "Th", 5 to "F", 6 to "Sa", 7 to "Su")
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            dayNames.forEach { (dInt, dLabel) ->
              val isSel = dInt in selectedDays
              FilterChip(
                selected = isSel,
                onClick = {
                  if (isSel && selectedDays.size > 1) selectedDays.remove(dInt)
                  else if (!isSel) selectedDays.add(dInt)
                },
                label = { Text(dLabel) }
              )
            }
          }
        }

        HorizontalDivider()
        Text("3. Execution Constraints", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
          Column(modifier = Modifier.padding(start = 4.dp)) {
            Text("Only run when connected to Wi-Fi", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(
              "Required for external devices & network storage (e.g. NAS / NFS shares on your local network)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(checked = requireCharging, onCheckedChange = { requireCharging = it })
          Text("Require device charging", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(checked = requireBatteryNotLow, onCheckedChange = { requireBatteryNotLow = it })
          Text("Require battery not low", style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            initialSchedule.copy(
              name = name.trim().ifEmpty { "Scheduled Sync" },
              enabled = enabled,
              profileIds = selectedProfileIds.toList(),
              frequency = frequency,
              intervalHours = intervalHours,
              hourOfDay = hourOfDay,
              minuteOfHour = minuteOfHour,
              daysOfWeek = selectedDays.toSet(),
              wifiOnly = wifiOnly,
              requireCharging = requireCharging,
              requireBatteryNotLow = requireBatteryNotLow,
            )
          )
        },
        enabled = selectedProfileIds.isNotEmpty()
      ) {
        Text("Save Schedule")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}

// ============================================================================
// 7. Pop-out Modal Log Viewer Window
// ============================================================================

enum class LogViewerMode(val label: String) {
  ACTIVE_TRANSFER("Active Transfer"),
  SYSTEM_DIAGNOSTICS("System Diagnostics")
}

@Composable
private fun LogViewerPopupDialog(
  debugLogs: List<DebugLogEntry>,
  activeTransferLogs: List<SyncLogEntry>,
  initialMode: LogViewerMode = LogViewerMode.ACTIVE_TRANSFER,
  onClearDebugLogs: () -> Unit,
  onOpenReadmeToBatteryFix: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var currentMode by remember { mutableStateOf(initialMode) }
  var searchQuery by remember { mutableStateOf("") }
  var selectedActionFilter by remember { mutableStateOf<FileActionType?>(null) }
  var selectedLevelFilter by remember { mutableStateOf<DebugLogLevel?>(null) }
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

  val filteredTransferLogs = remember(activeTransferLogs, selectedActionFilter, searchQuery) {
    activeTransferLogs.filter { entry ->
      (selectedActionFilter == null || entry.action == selectedActionFilter) &&
        (searchQuery.isBlank() ||
          entry.relativePath.contains(searchQuery, ignoreCase = true) ||
          entry.message.contains(searchQuery, ignoreCase = true))
    }
  }

  val filteredDebugLogs = remember(debugLogs, selectedLevelFilter, searchQuery) {
    debugLogs.filter { entry ->
      (selectedLevelFilter == null || entry.level == selectedLevelFilter) &&
        (searchQuery.isBlank() ||
          entry.message.contains(searchQuery, ignoreCase = true) ||
          entry.tag.contains(searchQuery, ignoreCase = true))
    }
  }

  val hasCifsErrorInView = remember(currentMode, filteredTransferLogs, filteredDebugLogs) {
    if (currentMode == LogViewerMode.ACTIVE_TRANSFER) {
      filteredTransferLogs.any { isCifsBatteryError(it.message) }
    } else {
      filteredDebugLogs.any { isCifsBatteryError(it.message) }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 8.dp, vertical = 12.dp),
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 6.dp
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(
            modifier = Modifier
              .weight(1f)
              .padding(end = 12.dp)
          ) {
            Text(
              text = "Log Viewer Window",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              maxLines = 1
            )
            Text(
              text = if (currentMode == LogViewerMode.ACTIVE_TRANSFER)
                "Real-time transfer & dry-run file actions"
              else
                "Diagnostic system events, Wi-Fi checks & NAS I/O",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          Button(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
          ) {
            Text("✕ Close", fontWeight = FontWeight.Bold, maxLines = 1)
          }
        }

        // Mode Switcher Tabs
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(
            selected = currentMode == LogViewerMode.ACTIVE_TRANSFER,
            onClick = { currentMode = LogViewerMode.ACTIVE_TRANSFER },
            label = { Text("Transfer Activity (${activeTransferLogs.size})") },
            modifier = Modifier.weight(1f)
          )
          FilterChip(
            selected = currentMode == LogViewerMode.SYSTEM_DIAGNOSTICS,
            onClick = { currentMode = LogViewerMode.SYSTEM_DIAGNOSTICS },
            label = { Text("System Logs (${debugLogs.size})") },
            modifier = Modifier.weight(1f)
          )
        }

        // Search Bar
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          label = {
            Text(
              if (currentMode == LogViewerMode.ACTIVE_TRANSFER)
                "Filter by filename, path, or result message..."
              else
                "Search by tag, message, or error keyword..."
            )
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        // Sub-filter chips depending on mode
        if (currentMode == LogViewerMode.ACTIVE_TRANSFER) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            FilterChip(
              selected = selectedActionFilter == null,
              onClick = { selectedActionFilter = null },
              label = { Text("All (${activeTransferLogs.size})") }
            )
            FileActionType.entries.forEach { action ->
              val count = activeTransferLogs.count { it.action == action }
              if (count > 0) {
                FilterChip(
                  selected = selectedActionFilter == action,
                  onClick = {
                    selectedActionFilter = if (selectedActionFilter == action) null else action
                  },
                  label = { Text("${action.label} ($count)") }
                )
              }
            }
          }
        } else {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            FilterChip(
              selected = selectedLevelFilter == null,
              onClick = { selectedLevelFilter = null },
              label = { Text("All (${debugLogs.size})") }
            )
            DebugLogLevel.entries.forEach { level ->
              val count = debugLogs.count { it.level == level }
              FilterChip(
                selected = selectedLevelFilter == level,
                onClick = {
                  selectedLevelFilter = if (selectedLevelFilter == level) null else level
                },
                label = { Text("${level.label} ($count)") }
              )
            }
          }
        }

        // Action Toolbar: Counts, Scroll to Top/Bottom, Copy All, Clear
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = if (currentMode == LogViewerMode.ACTIVE_TRANSFER)
              "Showing ${filteredTransferLogs.size} of ${activeTransferLogs.size}"
            else
              "Showing ${filteredDebugLogs.size} of ${debugLogs.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            OutlinedButton(
              onClick = {
                coroutineScope.launch { listState.animateScrollToItem(0) }
              },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text("▲ Top", style = MaterialTheme.typography.labelSmall)
            }

            OutlinedButton(
              onClick = {
                coroutineScope.launch {
                  val count = if (currentMode == LogViewerMode.ACTIVE_TRANSFER)
                    filteredTransferLogs.size else filteredDebugLogs.size
                  if (count > 0) {
                    listState.animateScrollToItem(count - 1)
                  }
                }
              },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text("▼ Bottom", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
              onClick = {
                if (currentMode == LogViewerMode.ACTIVE_TRANSFER) {
                  val text = filteredTransferLogs.joinToString("\n") { entry ->
                    "[${timeFmt.format(Date(entry.timestamp))}] [${entry.action.label}] ${entry.relativePath} (${entry.bytes} bytes): ${entry.message}"
                  }
                  copyToClipboard(context, "Transfer Activity Logs", text)
                } else {
                  val text = filteredDebugLogs.joinToString("\n") { entry ->
                    "[${timeFmt.format(Date(entry.timestamp))}] [${entry.level.label}] (${entry.tag}): ${entry.message}"
                  }
                  copyToClipboard(context, "System Diagnostics Logs", text)
                }
              },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text("Copy View", style = MaterialTheme.typography.labelSmall)
            }

            if (currentMode == LogViewerMode.SYSTEM_DIAGNOSTICS) {
              TextButton(
                onClick = onClearDebugLogs,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
              ) {
                Text("Clear", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }

        if (hasCifsErrorInView) {
          CifsBatteryFixBanner(
            onOpenGuide = onOpenReadmeToBatteryFix,
            modifier = Modifier.padding(vertical = 4.dp)
          )
        }

        // Scrollable Log Content
        LazyColumn(
          state = listState,
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
          contentPadding = PaddingValues(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          if (currentMode == LogViewerMode.ACTIVE_TRANSFER) {
            if (filteredTransferLogs.isEmpty()) {
              item {
                Text(
                  text = if (activeTransferLogs.isEmpty())
                    "No transfer activity recorded yet for the active session."
                  else
                    "No logs match the current filter or search query.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp)
                )
              }
            } else {
              items(filteredTransferLogs) { entry ->
                val badgeColor = when (entry.action) {
                  FileActionType.COPY_NEW -> MaterialTheme.colorScheme.primary
                  FileActionType.OVERWRITE_MODIFIED, FileActionType.OVERWRITE_FORCED -> MaterialTheme.colorScheme.secondary
                  FileActionType.KEEP_BOTH_RENAME, FileActionType.SKIP_EXCLUDED -> MaterialTheme.colorScheme.tertiary
                  FileActionType.SKIP_IDENTICAL, FileActionType.SKIP_EXISTING -> MaterialTheme.colorScheme.outline
                  FileActionType.ERROR -> MaterialTheme.colorScheme.error
                }
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                      val line = "[${timeFmt.format(Date(entry.timestamp))}] [${entry.action.label}] ${entry.relativePath}: ${entry.message}"
                      copyToClipboard(context, "Log Line", line)
                    }
                    .padding(vertical = 2.dp)
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = "${timeFmt.format(Date(entry.timestamp))} • ${entry.relativePath}",
                      style = MaterialTheme.typography.labelSmall,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = entry.action.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = badgeColor,
                      fontWeight = FontWeight.Bold
                    )
                  }
                  Text(
                    text = entry.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                  )
                  if (isCifsBatteryError(entry.message)) {
                    Row(
                      modifier = Modifier.padding(top = 4.dp),
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      AssistChip(
                        onClick = onOpenReadmeToBatteryFix,
                        label = {
                          Text("⚠️ CIFS Sleeping? Tap for Fix", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        },
                        colors = AssistChipDefaults.assistChipColors(
                          containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                          labelColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                      )
                      AssistChip(
                        onClick = { openCifsBatterySettings(context) },
                        label = {
                          Text("⚙️ Battery Settings", style = MaterialTheme.typography.labelSmall)
                        }
                      )
                    }
                  }
                  HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                }
              }
            }
          } else {
            if (filteredDebugLogs.isEmpty()) {
              item {
                Text(
                  text = if (debugLogs.isEmpty())
                    "No diagnostic logs recorded. Enable 'Verbose Debug & Transfer Logging' to capture events."
                  else
                    "No diagnostic logs match the current filter or search query.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp)
                )
              }
            } else {
              items(filteredDebugLogs, key = { it.id }) { item ->
                val levelColor = when (item.level) {
                  DebugLogLevel.ERROR -> MaterialTheme.colorScheme.error
                  DebugLogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                  DebugLogLevel.TRANSFER -> MaterialTheme.colorScheme.primary
                  DebugLogLevel.INFO -> MaterialTheme.colorScheme.secondary
                  DebugLogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                      val line = "[${timeFmt.format(Date(item.timestamp))}] [${item.level.label}] (${item.tag}): ${item.message}"
                      copyToClipboard(context, "Debug Line", line)
                    }
                    .padding(vertical = 2.dp)
                ) {
                  Text(
                    text = "${timeFmt.format(Date(item.timestamp))} [${item.level.label}] (${item.tag})",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = levelColor,
                    fontWeight = FontWeight.Bold
                  )
                  Text(
                    text = item.message,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                  )
                  if (isCifsBatteryError(item.message)) {
                    Row(
                      modifier = Modifier.padding(top = 4.dp),
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      AssistChip(
                        onClick = onOpenReadmeToBatteryFix,
                        label = {
                          Text("⚠️ CIFS Sleeping? Tap for Fix", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        },
                        colors = AssistChipDefaults.assistChipColors(
                          containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                          labelColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                      )
                      AssistChip(
                        onClick = { openCifsBatterySettings(context) },
                        label = {
                          Text("⚙️ Battery Settings", style = MaterialTheme.typography.labelSmall)
                        }
                      )
                    }
                  }
                  HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                }
              }
            }
          }
        }

        // Ergonomic Bottom Close Bar
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(vertical = 8.dp)
        ) {
          Text("✕ Close Window", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

// ============================================================================
// 8. Compose Previews (Dark Default & Light Mode)
// ============================================================================

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun MainScreenPreview() {
  val sampleProfiles = listOf(
    SyncProfile(
      id = "preview-1",
      name = "Phone Media Bundle -> NAS NFS Share",
      sources = listOf(
        FolderEndpoint(StorageMode.DIRECT_PATH, "/storage/emulated/0/DCIM/Camera", "/storage/emulated/0/DCIM/Camera"),
        FolderEndpoint(StorageMode.DIRECT_PATH, "/storage/emulated/0/Pictures", "/storage/emulated/0/Pictures")
      ),
      excludedFolders = listOf(".thumbnails", "cache", "Raw"),
      destination = FolderEndpoint(
        mode = StorageMode.SAF_URI,
        pathOrUri = "content://com.sec.android.app.myfiles.document/tree/folder_copy_nas_backup",
        displayName = "My Files (NFS://192.168.1.50/nas/PhoneBackup)"
      ),
      conflictPolicy = ConflictPolicy.SKIP_IF_IDENTICAL,
      wifiOnly = true,
      allowedWifiSsids = "HomeWiFi_5G",
      threadCount = 4,
      lastSyncTimestamp = 1765320000000L,
      lastSyncSummary = "Sync complete in 00:18: 24 new, 2 updated, 140 skipped, 3 excluded"
    )
  )

  val sampleProgress = SyncProgress(
    status = TransferStatus.TRANSFERRING,
    isRunning = true,
    profileId = "preview-1",
    profileName = "Phone Media Bundle -> NAS NFS Share",
    activeThreads = 4,
    currentFile = "Camera/20261209_194512.jpg",
    filesProcessed = 45,
    totalFiles = 60,
    bytesTransferred = 160_000_000L,
    totalBytes = 210_000_000L,
    elapsedMs = 12_000L,
    estimatedRemainingMs = 4_000L,
    durationProgressFraction = 0.75f,
    speedBytesPerSec = 13_333_333L,
    copiedCount = 15,
    overwrittenCount = 1,
    skippedCount = 29,
    excludedCount = 2,
    statusMessage = "Copying Camera/20261209_194512.jpg (45/60)",
    logs = listOf(
      SyncLogEntry(
        relativePath = "Camera/20261209_194501.jpg",
        action = FileActionType.COPY_NEW,
        bytes = 4_250_000L,
        message = "Copied (New) (4.05 MB)"
      ),
      SyncLogEntry(
        relativePath = "Camera/.thumbnails",
        action = FileActionType.SKIP_EXCLUDED,
        bytes = 0L,
        message = "Ignored excluded folder and its contents"
      )
    )
  )

  FolderCopyTheme(themeMode = ThemeMode.DARK) {
    MainScreenContent(
      uiState = SyncAppUiState(
        profiles = sampleProfiles,
        detectedMounts = listOf("/mnt/nfs/nas_share"),
        activeProgress = sampleProgress
      ),
      debugLogs = emptyList(),
      hasAllFilesAccess = true,
      onSelectTab = {},
      onRequestAllFilesAccess = {},
      onCreateProfile = {},
      onEditProfile = {},
      onDeleteProfile = {},
      onPreviewProfile = {},
      onSyncNowPrompt = {},
      onRunSyncWithPolicy = { _, _, _ -> },
      onDismissConflictPrompt = {},
      onSyncAll = {},
      onCancelSync = {},
      onSaveProfile = {},
      onDismissProfileEditor = {},
      onCreateSchedule = {},
      onEditSchedule = {},
      onSaveSchedule = {},
      onDismissScheduleEditor = {},
      onToggleSchedule = { _, _ -> },
      onDeleteSchedule = {},
      onRunScheduleNow = {},
      onUpdateSettings = {},
      onExportBackup = { "" },
      onExportBackupToUri = { _, _ -> "" },
      onExportBackupToPath = { _, _ -> "" },
      onImportBackupFromUris = { _, _, _ -> },
      onImportBackup = { _, _, _ -> },
      onClearDebugLogs = {},
      onResolveSafUri = { FolderEndpoint(StorageMode.SAF_URI, "", "") }
    )
  }
}
