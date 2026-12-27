# Privacy Policy for Folder Copy

**Effective Date:** December 27, 2026  
**Package Name:** `io.github.oldnotebook.foldercopy`

## Overview

**Folder Copy** ("the App") is a free, open-source, offline folder synchronization and scheduled backup utility for Android.

We do **not** collect, transmit, store remotely, share, or sell any personal data, files, folder paths, Wi-Fi names, usage analytics, or device identifiers.

## Network Access, Third-Party SDKs, and Advertising

- **Zero Internet Access:** The App does **not** declare or request the `android.permission.INTERNET` permission and cannot open external internet connections or transmit data off your device.
- **No Trackers or Ads:** The App contains **no** advertising SDKs, **no** analytics or crash-reporting trackers, and **no** Advertising ID (`AD_ID`).

## Permissions & On-Device Processing

All permissions are processed strictly locally on your device to perform the backup and synchronization tasks you configure:

- **Storage Access Framework (`SAF`):** Grants the App access solely to the specific source and destination folders (local directories, SD cards, or SAF network providers such as CIFS Documents Provider / Material Files) that you explicitly select through Android's system folder picker.
- **Location (`android.permission.ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — Optional, Foreground Only):** Android 8.1+ classifies the connected Wi-Fi network name (SSID) as location-protected metadata. Location permission is requested **only** if you optionally choose to auto-detect or enforce a specific Wi-Fi SSID filter for transfers. Your physical coordinates are never queried, stored, or transmitted, and the App functions without this permission when using "Any Wi-Fi Network" or when Wi-Fi SSID filtering is not used.
- **Network & Wi-Fi State (`ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`):** Used locally to check whether Wi-Fi is connected before running Wi-Fi-restricted transfers.
- **Notifications (`POST_NOTIFICATIONS` — Optional on Android 13+):** Used solely to display local transfer progress and completion summary notifications on your device.
- **Background Scheduling (`WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`):** Used with Android `WorkManager` solely to run and reschedule your configured local backup schedules on your device.
- **All Files Access (`MANAGE_EXTERNAL_STORAGE` — F-Droid Direct-Path Edition Only):** Not present in the Google Play edition. Included only in the F-Droid edition for users who sync raw POSIX or OS-mounted NFS paths (`/mnt/...`, `/storage/...`).
- **Clipboard:** Used solely to write text to your device clipboard when you explicitly tap a **Copy** button (for example, copying logs, an exported settings backup, or an optional tip handle). The App never reads your clipboard automatically.

## Encrypted Profile Backups

When you export your sync profiles and schedules to a `.json` file, the file is saved solely to the location you choose on your device (optionally encrypted locally using AES-256-GCM with a password known only to you).

## Children's Privacy

The App is a general-audience file backup utility and does not collect personal information from anyone, including children under the age of 13.

## Changes to This Privacy Policy

Any future updates to this Privacy Policy will be published in this repository at `PRIVACY_POLICY.md`.

## Contact

If you have questions about this Privacy Policy, please open an issue on the project repository:  
https://github.com/oldnotebook/FolderCopy/issues
