package io.github.oldnotebook.foldercopy.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Process
import java.io.File

/**
 * Snapshot of active network sockets and OS permission audit for the current app process.
 */
data class AppNetworkAuditResult(
  val hasInternetPermission: Boolean,
  val processUid: Int,
  val activeTcpUdpConnections: List<String>,
  val summary: String,
)

/**
 * Result of checking whether the device's current network satisfies a profile's Wi-Fi requirements.
 */
data class WifiCheckResult(
  val allowed: Boolean,
  val isWifiConnected: Boolean,
  val currentSsid: String?,
  val reason: String,
)

/**
 * Verifies active Wi-Fi connectivity and optional Wi-Fi SSID whitelist rules before running a sync.
 */
object WifiNetworkChecker {

  /**
   * Returns the currently connected Wi-Fi SSID (without surrounding quotes), or null if unavailable.
   */
  @Suppress("DEPRECATION")
  fun getCurrentWifiSsid(context: Context): String? {
    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    return runCatching { wifiManager?.connectionInfo?.ssid }
      .getOrNull()
      ?.trim('"')
      ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
  }

  /**
   * Checks if the current network connection satisfies [requireWifi] and [allowedSsidsCsv].
   */
  @Suppress("DEPRECATION")
  fun verifyWifiRequirement(
    context: Context,
    requireWifi: Boolean,
    allowedSsidsCsv: String,
  ): WifiCheckResult {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return WifiCheckResult(
        allowed = !requireWifi,
        isWifiConnected = false,
        currentSsid = null,
        reason = "ConnectivityManager unavailable"
      )

    val activeNetwork = cm.activeNetwork
    val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
    val isWifiOrLan = caps != null && (
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
      )

    // Attempt to read current Wi-Fi SSID if connected
    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val rawSsid = runCatching { wifiManager?.connectionInfo?.ssid }
      .getOrNull()
      ?.trim('"')
      ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

    if (!requireWifi) {
      return WifiCheckResult(
        allowed = true,
        isWifiConnected = isWifiOrLan,
        currentSsid = rawSsid,
        reason = if (isWifiOrLan) "Connected to Wi-Fi${rawSsid?.let { " ($it)" } ?: ""}" else "Wi-Fi not required for this profile"
      )
    }

    if (!isWifiOrLan) {
      return WifiCheckResult(
        allowed = false,
        isWifiConnected = false,
        currentSsid = null,
        reason = "Transfer blocked: Wi-Fi-only is enabled, and device is not on Wi-Fi."
      )
    }

    // Check optional SSID whitelist
    val allowedSsids = allowedSsidsCsv
      .split(",")
      .map { it.trim().trim('"') }
      .filter { it.isNotEmpty() }

    if (allowedSsids.isNotEmpty()) {
      if (rawSsid == null) {
        return WifiCheckResult(
          allowed = false,
          isWifiConnected = true,
          currentSsid = null,
          reason = "Transfer blocked: Allowed Wi-Fi SSID filter is set (${allowedSsids.joinToString()}), but current SSID could not be read (grant Location permission or clear SSID filter)."
        )
      }
      val matches = allowedSsids.any { it.equals(rawSsid, ignoreCase = true) }
      if (!matches) {
        return WifiCheckResult(
          allowed = false,
          isWifiConnected = true,
          currentSsid = rawSsid,
          reason = "Transfer blocked: Connected to '$rawSsid', which is not in allowed Wi-Fi list (${allowedSsids.joinToString()})."
        )
      }
    }

    return WifiCheckResult(
      allowed = true,
      isWifiConnected = true,
      currentSsid = rawSsid,
      reason = "Wi-Fi verified${rawSsid?.let { " ($it)" } ?: ""}"
    )
  }

  /**
   * Audits whether this app requests `android.permission.INTERNET` and scans `/proc/self/net/`
   * for any active TCP/UDP sockets owned by this app process UID for full user transparency.
   */
  fun inspectAppNetworkConnections(context: Context): AppNetworkAuditResult {
    val uid = Process.myUid()
    val hasInternetPerm = context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

    val sockets = mutableListOf<String>()
    listOf("tcp", "tcp6", "udp", "udp6").forEach { proto ->
      val tableFile = File("/proc/self/net/$proto")
      if (tableFile.exists() && tableFile.canRead()) {
        runCatching {
          tableFile.useLines { lines ->
            lines.drop(1).forEach { line ->
              val cols = line.trim().split(Regex("\\s+"))
              // Column index 7 in /proc/net/tcp* is the socket owner UID
              val sockUid = cols.getOrNull(7)?.toIntOrNull()
              if (sockUid == uid) {
                val localHex = cols.getOrNull(1) ?: ""
                val remoteHex = cols.getOrNull(2) ?: ""
                sockets.add("${proto.uppercase()} local=$localHex -> remote=$remoteHex (uid=$uid)")
              }
            }
          }
        }
      }
    }

    val permStatus = if (hasInternetPerm) {
      "INTERNET permission granted"
    } else {
      "No INTERNET permission in manifest (OS blocks all app sockets)"
    }
    val summary = "${sockets.size} active app network connection(s) • $permStatus"
    return AppNetworkAuditResult(
      hasInternetPermission = hasInternetPerm,
      processUid = uid,
      activeTcpUdpConnections = sockets,
      summary = summary
    )
  }
}
