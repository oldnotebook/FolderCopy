<div style="line-height: 1.5;">

# Folder Copy — App Overview & User Guide

**Folder Copy** is a lightweight, 100% open-source ([MIT-licensed](LICENSE)) Android utility for copying and synchronizing folders between an Android device and any NAS (Synology, TrueNAS, QNAP, Unraid, Windows Share, Samba), SD card, or local directory.

---

## What This App Does

- **Multi-Source to Single Destination**: Select multiple local or remote source folders and a single destination folder. Optional toggle to either create a dedicated subfolder per source or merge all files directly into the destination root (defaults to no subfolder).

- **Subfolder Exclusion**: Specify subfolders inside your source directories (such as `.thumbnails`, `cache`, or `Raw`) to ignore and skip completely.

- **Universal Storage & NAS Support**: Works with both Android's **System Folder Picker (SAF — compatible with Android Files, Samsung My Files, Files by Google, and network storage via CIFS Documents Provider, with built-in `ⓘ What is SAF?` and `ⓘ NAS Setup` tooltips)** and **Direct Mount/File Paths** (e.g., `/mnt/nfs/...` or `/storage/...`).

- **Wi-Fi-Only Protection**: Restrict transfers so they only run when connected to Wi-Fi, with an allowed Wi-Fi SSID selector that automatically defaults to your currently connected Wi-Fi network (supported by an in-app **`ⓘ Why Location?`** explanation dialog).

- **Hardware-Aware Multi-Threading & I/O Buffers**: Dynamically detects the Android device's available CPU threads (`1x` through `Nx` via `Runtime.getRuntime().availableProcessors()`) and provides configurable I/O stream buffer sizes (`64 KB` to `1024 KB`), with built-in **`ⓘ Speed Info`** and **`ⓘ Buffer Info`** tooltips.

- **Live Transfer Monitor & Duration Progress Bar**: Displays real-time file discovery during scanning, transfer speed (`MB/s`), byte/file progress, live elapsed duration counter, and an estimated remaining duration progress bar under **Live Transfer Monitor & Progress**.

- **High-Performance Bulk SAF & NAS Scanner**: Uses direct `ContentResolver` bulk cursor queries for SAF and network folders (e.g., CIFS Documents Provider, Material Files), eliminating thousands of redundant Binder IPC queries and reducing scan times for thousands of remote files from several minutes down to 1–2 seconds.

- **Dedicated Phase Speed Metering**: Resets the transfer timer right when scanning ends so that the transfer speed calculation reflects true real-time throughput instead of being skewed by scan duration.

- **Recurring Schedules & Bundles**: Create multiple background schedules (**Every X Hours**, **Daily**, or **Weekly**) that run one or a bundle of profiles automatically via Android `WorkManager`.

- **Encrypted Single-File Export & Multi-File Append Import**: Save all profile settings to a single `.json` file via a cancelable **Save to File...** dialog (optionally encrypted with AES-256-GCM and a hidden/revealable password), and import one or multiple backup files via **Open File(s)...** to append to your current profile list.

- **Safety Confirmations, Network Transparency, 16 Languages & Themes**: Includes confirmation prompts before running **Sync All** or deleting any profile/schedule, a live **Network Transparency & Active Connections** socket auditor in the **Debug & Logs** tab (verifying `0` app network sockets and no `INTERNET` permission), a filterable diagnostic log viewer, **16 selectable spoken UI languages** (plus System Default and RTL support for Arabic), an easy-on-the-eyes Dark Theme default (with Light Theme in Settings), and optional Venmo / CashApp / Monero tip links.

---

## How To Use The App

### **1. Grant Storage Access (First Run)**

- Under **Connection & Storage Readiness** on the **Profiles** tab, check that storage and Wi-Fi status are ready (tap **`ⓘ What is SAF?`** or **`ⓘ NAS Setup`** anytime).

- If using **Direct Mount Paths** (like `/mnt/nfs/...` or `/storage/emulated/0/...`), tap **Grant All Files Access for Direct Paths**.

- If picking folders exclusively via the **System Folder Picker (SAF)**, no special permission is required.

### **2. Connecting Any NAS (Synology, TrueNAS, QNAP, Windows Share, SMB/CIFS)**

- **Why a Documents Provider is Needed on Android**: Unlike desktop operating systems, Android does not natively mount remote network shares (SMB/CIFS/NFS) as local folders without root privileges. Instead, Android's **Storage Access Framework (SAF)** allows specialized provider apps to expose network shares directly inside Android's native system folder picker.

- **Recommended App: CIFS Documents Provider**:
  1. Install **CIFS Documents Provider** (free and open-source on F-Droid and Google Play) or **Material Files**.
  2. Open CIFS Documents Provider and tap **+** to add your NAS share: enter your NAS local IP address or hostname, share name, and your login username/password.
  3. Once configured, your NAS share is automatically registered into Android's system file picker.

- **Selecting Your NAS in Folder Copy**:
  1. In Folder Copy, tap **+ Pick Source Folder** or **Pick Destination Folder**.
  2. In the system folder picker, open the side drawer menu (☰ top-left) and select your NAS from CIFS Documents Provider.
  3. Choose your folder and tap **Use this folder**.
  4. Folder Copy can now read and write directly to your NAS share with multi-threading and Wi-Fi protection!

> [!IMPORTANT]
> ### ⚠️ Crucial Step for Background & Scheduled Backups (Battery Optimization)
> Android (and Samsung One UI in particular) enforces aggressive background battery restrictions that freeze third-party apps when the phone screen is locked or idle. If CIFS Documents Provider is suspended by the OS, scheduled background backups will fail with:
> `Destination SAF folder is not writable or disconnected` (due to an internal 10-second Binder/IPC connection timeout).
>
> **To ensure 100% reliable scheduled transfers while your device is locked:**
> 1. Open Android **Settings** > **Apps** > **CIFS Documents Provider**.
> 2. Tap **Battery** (or **App battery usage**).
> 3. Select **Unrestricted** (instead of *Optimized* or *Restricted*).
> 4. *(Optional but recommended)* Do the same for **Folder Copy** (**Settings** > **Apps** > **Folder Copy** > **Battery** > **Unrestricted**) so Samsung's background app management never delays your scheduled runs.

- **100% Offline & Private Guarantee**: Folder Copy does not declare the `android.permission.INTERNET` permission and makes zero outgoing connections. By integrating through CIFS Documents Provider via SAF, your transfers stay strictly within your local home network without telemetry or cloud exposure.

### **3. Create or Edit a Transfer Profile (`Profiles` Tab)**

- Under **Transfer Profiles**, tap **+ New Profile** or **Edit** on an existing profile.

- **Add Source Folders**: Tap **+ Pick Source Folder** to select from your NAS share (via CIFS Documents Provider) or device storage. Add as many source folders as you want.

- **Destination Subfolder Option**: Choose whether each source folder creates a dedicated subfolder inside the destination or merges directly into the destination root (defaults to **no subfolder**).

- **Ignore Subfolders**: Tap subfolder preset chips (e.g. `.thumbnails`, `cache`, `Raw`) or tap **Pick Subfolder to Ignore**.

- **Select Destination**: Tap **Pick Destination Folder** to choose your local folder, SD card, or mounted NAS network share. When a network location is selected, multi-threading automatically defaults to a lower thread count to protect NAS rotating disks (HDDs) from head thrashing.

- **Configure Rules**: Enable **Only allow transfer on Wi-Fi** (and optional SSID name), select **Parallel Worker Threads** (`1x`–`Nx`, or tap **`ⓘ Speed Info`** for guidance), and choose your **Existing File Handling** rule (*Skip if identical*, *Always skip existing*, *Always overwrite*, or *Keep both*).

- Tap **Save Profile** (or **Delete** with confirmation to remove an unwanted profile).

### **4. Why Location Access is Needed for Wi-Fi Name Detection**

- **Android OS Security Architecture**: Starting in Android 8.1 (API 27) and strictly enforced in Android 10+ (API 29+), Wi-Fi network SSID (name) and BSSID (router MAC address) are categorized as sensitive location data. Because unique router hardware identifiers can be cross-referenced against global geolocation databases (e.g., Google Location Services, WiGLE) to determine exact physical coordinates without GPS, Android requires `ACCESS_FINE_LOCATION` permission and device Location switched ON before any app can read the connected Wi-Fi name.

- **Operating System Behavior Without Permission**: If location permission is not granted or device location is switched off, Android's system API (`WifiManager`) deliberately returns `"<unknown ssid>"` to protect user privacy, preventing Folder Copy from auto-detecting your network name.

- **100% Offline & Zero-Tracking Guarantee**: Folder Copy does **NOT** track your physical location, connects to no remote servers, and does not declare or request the `android.permission.INTERNET` permission. The Wi-Fi SSID is queried strictly locally on-device to enforce your user-defined Wi-Fi transfer filters. Alternatively, you can always type your Wi-Fi name manually or select **Any Wi-Fi Network** without granting location permission.

### **5. Run or Preview a Transfer (`Profiles` Tab)**

- **Preview (Dry Run)**: Scans all source folders and logs which files would be copied, updated, or skipped under **Live Transfer Monitor & Progress** without writing to the destination.

- **Sync Now**: Lets you confirm (or override) the existing-file rule for that run and starts the multi-threaded transfer.

- **Sync All**: Top-right button that opens a confirmation dialog listing all queued profiles before running them sequentially.

### **6. Schedule Automated Transfers (`Schedules` Tab)**

- Open the **Schedules** tab and tap **+ Schedule**.

- Check one or multiple **Profiles** to bundle into this schedule.

- Pick the frequency (**Every X Hours**, **Daily at HH:MM**, or **Weekly on Selected Days**) and constraints (**Wi-Fi Only**, **Charging**, **Battery Not Low**).

- Tap **Save Schedule** (or use **Run Bundle Now** to test immediately).

### **7. Export & Import Profile Settings (`Settings` Tab)**

- **Export (Single File)**: Optionally enter a **Backup Encryption Password** (tap **Show / Hide** to verify) to encrypt with AES-256-GCM, then tap **Save to File...** to choose the folder and filename (or **Cancel** at any time).

- **Import (Single or Multiple Files)**: Keep **Append imported profiles & schedules to current list** checked to add imported profiles without erasing existing ones, enter the password if encrypted, and tap **Open File(s)...** to select one or multiple `.json` backup files (or **Cancel**).

### **8. Notifications, Diagnostic Logs & Adaptive Auto-Tuning (`Debug & Logs` & `Settings` Tabs)**

- **Pulldown Notifications**: Live task transfer progress and expandable summary notifications in the Android notification shade.

- **Dedicated Pop-out Log Viewer**: Tap **↗ Pop-out Window** from either the **Live Transfer Monitor & Progress** card or the **Debug & Logs** tab to open a full-screen, search-filterable, top/bottom navigable window for viewing live file transfer entries and system diagnostics (eliminating cramped in-page frames).

- **Adaptive I/O Auto-Tuning Engine**: When enabled in Settings (**Adaptive Auto-Tuning (Auto-adjust buffers & thread queue)**), the sync engine dynamically detects large video files (`.mp4`, `.mkv`, etc.), automatically scaling stream buffers up to `1024 KB` (1 MB) and using an anti-thrashing semaphore to maintain single-stream sequential writes for high-bitrate video to NAS storage while small files continue in parallel.

- **Auto-Delete Retention**: Configurable log auto-delete retention in Settings (**1 Day (Default)**, **7 Days**, **14 Days**, **30 Days**), purging internal storage log files older than the chosen duration automatically.

---

## License & Privacy

Released as free and open-source software under the **MIT License** — see [LICENSE](LICENSE) for full text and [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for the privacy policy.

---

## Carbon Footprint & Offset Commitment

All carbon emissions generated from designing, generating, compiling, and testing **Folder Copy** are tracked below and will be offset when the application goes live:

- **AI Code Generation & Reasoning (57 turns)**: `~68.4 g CO2e` (`~0.181 kWh` datacenter compute)

- **SDK/System Image Downloads, 46 Gradle Builds & Physical Device / Emulator Testing**: `~83.0 g CO2e` (`~0.221 kWh` workstation & network energy)

- **Cumulative Development Emissions to Date**: **`151.4 g CO2e` (`0.1514 kg CO2e` / `~0.402 kWh`)** — *updated automatically on every build and change.*

</div>
