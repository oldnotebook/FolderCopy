# F-Droid Deployment Guide

This repository is pre-configured to meet all **F-Droid inclusion, privacy, and reproducible build requirements** under the **MIT License**.

## What Has Already Been Configured

1. **MIT License**: Standard SPDX-compliant [LICENSE](LICENSE) at the repository root.
2. **No Proprietary Dependencies or Signing Blobs**:
   - `dependenciesInfo { includeInApk = false; includeInBundle = false }` is set in `app/build.gradle.kts` so Android Gradle Plugin does not inject Google's encrypted `DEPENDENCY_INFO_BLOCK` into release APKs.
   - Uses exclusively open-source AndroidX / Kotlin Jetpack libraries from `mavenCentral()` and `google()` (zero Google Play Services, Firebase, analytics, or billing SDKs).
   - Removed `foojay-resolver-convention` and aligned Kotlin/Java target to JVM 17 so F-Droid's isolated offline build servers (OpenJDK 17 or 21+) compile directly without network JDK lookups.
3. **100% Offline Architecture**:
   - Does **not** request `android.permission.INTERNET`.
4. **Fastlane Store Metadata Included**:
   - `fastlane/metadata/android/en-US/title.txt`
   - `fastlane/metadata/android/en-US/short_description.txt` (<= 80 characters)
   - `fastlane/metadata/android/en-US/full_description.txt` (<= 4000 characters)
   - `fastlane/metadata/android/en-US/changelogs/1.txt` (<= 500 characters, matches `versionCode = 1`)
   - `fastlane/metadata/android/en-US/images/icon.png` (512x512 metadata-stripped PNG)
5. **Donation Metadata Preserved**:
   - In-app Settings tab keeps Venmo (`@Naters-V`), CashApp (`$Naters906`), and Monero (`XMR`) links/copy actions using standard Android intents with zero third-party payment SDKs.
   - `fdroid/com.antigravity.foldercopy.yml` includes `Donate:` and `Monero:` metadata fields natively supported by F-Droid.

---

## Publishing Steps

### 1. Initialize Git With Privacy-Safe Author Metadata
Before making your initial commit, configure a repository-local Git author name and noreply email so your personal system username or private email is not embedded in commit history:

```bash
git init
git config user.name "Naters"
git config user.email "noreply@users.noreply.gitlab.com"
```

*(If hosting on GitHub or Codeberg, you can use their provided `@users.noreply.github.com` or `@noreply.codeberg.org` address.)*

### 2. Commit & Tag the Release
F-Droid builds directly from tagged Git commits:

```bash
git add .
git commit -m "Initial public release v1.0"
git tag -a v1.0 -m "Release v1.0"
git branch -M main
git remote add origin <YOUR_PUBLIC_GIT_REPO_URL>
git push -u origin main --tags
```

### 3. Submit to F-Droid
You have two ways to submit to F-Droid:

- **Option A — Quick Request for Packaging (RFP)**:
  Open a new issue at https://gitlab.com/fdroid/rfp/-/issues/new using the *Request for Packaging* template and paste `https://github.com/oldnotebook/FolderCopy`. F-Droid maintainers will pick up the `LICENSE` and `fastlane/` directory automatically.

- **Option B — Direct Merge Request to `fdroiddata` (Faster)**:
  1. Fork https://gitlab.com/fdroid/fdroiddata
  2. Copy `fdroid/com.antigravity.foldercopy.yml` into `metadata/com.antigravity.foldercopy.yml` in your `fdroiddata` fork.
  3. Set `commit:` to the `v1.0` tag (or full commit SHA) and open a Merge Request against `fdroid/fdroiddata`.

### 4. Future Releases
Whenever you publish an update:
1. Increment `versionCode` (e.g., `2`) and `versionName` (e.g., `"1.1"`) in `app/build.gradle.kts`.
2. Add matching release notes in `fastlane/metadata/android/en-US/changelogs/2.txt`.
3. Commit and push a matching Git tag (e.g., `git tag -a v1.1 -m "Release v1.1" && git push --tags`). With `AutoUpdateMode: Version` and `UpdateCheckMode: Tags`, F-Droid's update bot will automatically detect and build new releases.
