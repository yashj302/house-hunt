# Clearwell

Clearwell is an offline Android cleaner. It walks shared storage on the phone, finds exact duplicate files, groups photos that look alike, and suggests installers, temp files, old downloads, and other items you can review. Nothing is uploaded. Removing a file moves it into Clearwell Trash first, so you can put it back.

The same project also contains House Hunt, a private tracker for apartments and houses you are considering. See [House Hunt](#house-hunt) below.

Android 8.0 (API 26) or newer.

## Screenshots

Sample files on an emulator, after one scan.

| Home | Cleanup |
| --- | --- |
| ![Home after a scan](docs/screenshots/home-results.png) | ![Cleanup suggestions with Trash](docs/screenshots/clean.png) |

| Duplicates | Memory |
| --- | --- |
| ![Exact duplicates with a file marked to keep](docs/screenshots/files.png) | ![Free RAM and visible processes](docs/screenshots/memory.png) |

The home screen also summarizes what the scan found:

![Duplicate and similar-photo totals](docs/screenshots/home-summary.png)

## What a scan does

1. Indexes shared storage. `Android/data` and `Android/obb` are skipped, because Android does not let another app delete those files.
2. Hashes only files that share a size. The hash is SHA-256 of the whole file, so two names are a duplicate set only when the bytes match.
3. Decodes photos and groups near-duplicates by visual distance. The sharper, larger shot is the suggested one to keep.
4. Reads installed apps for size, last opened, and how often each one ran, when usage access is allowed.

Indexing, hashing, and photo decode run on several cores at once (up to 8). The folder walk and the hash of each file still report results as they finish, so Clean and Files fill in during the scan.

Files under 8 KB are skipped unless you turn that on. Tiny cache files otherwise bury real copies, and the scan gets slower.

## Clean, Files, and Trash

**Clean** lists installers, temp files, old downloads, old screenshots, logs, and large files outside the camera roll. Safe items start checked. Review items do not. Camera originals are left out.

**Files** has three tabs:

- **Duplicates** — exact copies. One file in each set is marked as the one to keep.
- **Similar photos** — pictures that look alike. A sensitivity slider loosens or tightens the groups.
- **Trash** — files Clearwell has already moved. Restore them, or delete them forever.

The green bar at the bottom is **Trash**, not a permanent delete. It stays above the navigation bar once something is selected. Permanent delete is on the Trash tab, after you confirm it.

## Permissions

| Access | Why |
| --- | --- |
| All files | Hash every format, and move duplicates, photos, and downloads to Trash. |
| Usage access | Last opened, how often an app ran, and how much data it is keeping. |
| Photos, video, audio | Fallback if All files is denied. A media-only scan misses PDFs and other documents. |

## Build and install

Open this folder in Android Studio. Run the `cleaner` configuration for Clearwell, or `app` for House Hunt. Android Studio uses its own JDK.

From a terminal, point `JAVA_HOME` at JDK 17, then:

```
gradlew.bat :cleaner:assembleDebug :cleaner:testDebugUnitTest
```

Install the debug package on a connected phone or emulator:

```
gradlew.bat :cleaner:installDebug
```

`local.properties` is machine-specific and is not in git. Android Studio writes it when you open the project.

Installable builds are attached to [GitHub releases](https://github.com/yashj302/house-hunt/releases). The 1.0.0 package is signed with the debug key, so it updates a copy you installed from Android Studio.

## House Hunt

House Hunt keeps listings on the phone. You can add a building name, description, rent, and a phone number or email, attach two photos, and drop a location pin from GPS or typed coordinates. Mark a place as shortlisted, contacted, and visited. Search, sort by rent, and compare rents. Export a zip backup and import it later.

Currency defaults to AED. Change it on a listing if the rent is in another currency. Uninstalling the app deletes the listings, so export a backup first if you want to keep them.

```
gradlew.bat :app:assembleDebug
```
