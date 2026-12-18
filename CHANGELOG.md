# Changelog

## v2.1.0 — Family-Safe Wallpaper Studio, Unified LAN Networking & Animated In-App Self-Updater

### Highlights
- **Every-Push Automated Releases & Shared Versioning (`version.txt`, `.github/workflows/build-apk.yml`, `scripts/release-notes.sh`)**:
  - Consolidated workflows into a single `build-apk.yml` triggered on every push to `main`, computing `versionCode = MAJOR*10000000 + MINOR*100000 + PATCH*10000 + N` and publishing signed APKs, `SHA256SUMS.txt`, `update.json`, and grouped release notes (`feat:` -> New, `perf:`/`ui:` -> Improved, `fix:` -> Fixed).
- **Animated In-App Update Bottom Sheet & What's New**:
  - Added Material 3 `ModalBottomSheet` update experience with grouped 3-section notes (`New`, `Improved`, `Fixed`), staggered item reveals, inline `Download -> Verify -> Install` progress morphing, HTTP `Range` `.apk.part` resume, 24h `"Later"` snooze banner, active call/transfer deferral, and one-time `"What's new in <version>"` sheet after updates.
- **Family-Friendly Keyless Wallpaper Studio**:
  - Rebuilt around 14 family-safe categories, 6 keyless public sources (Bing `en-IN`, NASA + `/asset`, Wallhaven general/SFW `-girl -woman -women -anime -manga -hentai -nsfw -nude`, Lorem Picsum, Wikimedia Commons with strict artist/license filtering, optional GitHub JSON), locked-ON offline ML Kit face hiding, interactive pinch/pan crop before apply, and `"Report this wallpaper"`.
- **Unified LAN Networking & Connection Doctor (`LanServerManager`, `NetworkAddressResolver`)**:
  - All local wireless servers (`PC Link`, `FTP Server`, `Quick Share`, `APK Share`, `Screen Mirror`) bind `0.0.0.0` on ports `8080–8099`, prioritize active Wi-Fi/Hotspot interfaces, show QR codes with `http://` links, and include a live 6-check Connection Doctor + automatic Wi-Fi reconnect refresh.

## v2.2.0 — Automatic In-Place Self-Updater, Full Offline PDF Toolkit & Consolidated Release CI

### Highlights
- **Automatic Self-Updater (`Settings > About > App updates`)**:
  - Added 4 modes: `Off`, `Notify only`, `Download automatically on Wi-Fi then ask me to install` (default), and `Install automatically when possible`, plus `Wi-Fi only`, `Only while charging`, `Include beta builds` (off by default), and `Check now` with last-checked timestamp.
  - Twice-daily WorkManager checks + 6-hour app-start checks with ETag caching, background APK download, `SHA256SUMS.txt` + signing-certificate verification, and single `"Update ready: tap to install"` notifications.
  - Added `UPDATE_PACKAGES_WITHOUT_USER_ACTION` and Android 13+ `PACKAGE_SOURCE_STORE`, a clear explanation screen before Android's 1-tap confirmation, **Switch to Lite** option on Full builds, fallback-only Play Protect guide, and `SelfUpdatePackageReplacedReceiver` (`MY_PACKAGE_REPLACED`) restoring enabled services, refreshing widgets, and posting `"Updated to vX"` without unwanted app pop-ups.
  - Added **Settings > About > Update test** screen (`UpdateSelfTestScreen`) showing installed `versionCode`, cert SHA-256, latest release, installer source, silent-update eligibility, last 10 install logs, and one-tap **Copy**.
- **Full Offline PDF Toolkit (18+ Tools)**:
  - Upgraded Scanner & PDF Tools into a grouped 100% offline **PDF Toolkit**: Organize (Merge, Split, Rotate, Delete, Reorder, Insert images), Convert to PDF (JPG, Text with 10 fonts, CSV/Excel `.csv`/`.xlsx`/`.xls`, Word `.docx`, PPT `.pptx`), Convert from PDF (PDF to JPG with DPI, PDF to Word `.docx`, PDF to PPT `.pptx`, PDF to Excel `.xlsx`), Optimize & Secure (Compress Low/Med/High, Protect, Unlock, Watermark text/image), Resize JPG, Scan, ID Card, Sign, OCR, Share/Open-With support, PDF Tools widget shortcuts, and built-in offline Self-Test.

## v2.1.0 — Full v2.1 UI Upgrade, App Store (Open Source), Shared Release Versioning & Edge Panel v2

### Highlights
- **v2.1 Category-Wise Material 3 UI & Icons**:
  - Redesigned Home (`DashboardScreen`) with top bar, My Phone card, up to 6 Favorites, and all 11 categories in a borderless `24.dp` tonal 2-column grid using unique theme-derived tonal pairs (`categoryTonalScheme`) and strictly 2 font weights (`Normal` & `SemiBold`).
  - Upgraded `CategoryToolsScreen` with title, 1-line description, horizontal sub-category filter chips, and `24.dp` tonal tool cards grouped by `subCategory` (`ToolRegistry`).
  - Renamed **Apps** -> **App Store (Open Source)** across titles, Home tile (`App Store` / `Open Source`), widgets (`WidgetRegistry`, `DroidHubWidgets`, `WidgetPickerScreen`), search index, tutorials, and docs.
  - Unified **Material Symbols Rounded** (`AppSymbols`, `TonalIconTile`, `AnimatedSymbolIcon`) with outlined idle / filled selected states (`24.dp` in rows, `32.dp` in boxes), Android 13+ monochrome adaptive launcher icon (`ic_launcher`), and solid white notification icon (`ic_stat_droidhub`).
- **Non-Blocking First-Run Setup & Privacy Default**:
  - Added optional `FirstRunPermissionScreen` with per-step **Skip**, top-bar **"Skip all"**, and **"Allow all recommended"** (Shizuku excluded; never blocks launch or repeats at startup).
  - Set **Save recent history** (`saveRecentHistory = false`) to OFF by default, added Settings > Network and privacy switch, and added one-time upgrade purge (`purgeLegacyHistoryOnce`).
- **Smoothness & Performance (`JankStats` + Baseline Profiles)**:
  - Integrated `androidx.metrics:metrics-performance` (`JankStatsMonitor`) tracking active Navigation routes, optimized heavy screens (`DashboardScreen`, `CategoryToolsScreen`, `StoreScreen`, `WallpaperScreen`/`WallpaperSubScreens`), memoized Coil `ImageRequest` caching, and expanded `baseline-prof.txt`.
- **Shared Release Versioning & CI Workflow** (`ReleaseVersioning`, `buildSrc`, `.github/workflows/release.yml`):
  - Unified tag parser (`MAJOR*1,000,000 + MINOR*10,000 + PATCH*100 + N`, supporting `-build.N` and `MAJOR.MINOR`) across Gradle builds, in-app self-updater, and JVM unit tests.
  - Hardened release CI workflow requiring `KEYSTORE_BASE64` decoding to `$GITHUB_WORKSPACE/release.keystore`, publishing `A2Z-DroidHub-lite.apk`, `A2Z-DroidHub-full.apk`, and `SHA256SUMS.txt`.
- **GitHub Self-Updater & Migration Assistant**:
  - ETag-cached GitHub Releases check (`princemdaakif/A2Z-DroidHub`), optional encrypted token support, Beta channel toggle, flavor APK selection, `SHA256SUMS.txt` verification, and pre-install package/SDK/ABI/signing-key checks.
  - Plain-English failure classification with install history log, guided signing-key **Migration Assistant** (SAF JSON export/import + first-run Restore card), `PlayProtectBlockedSheet`, Pro Shizuku scan-skip installer option, and daily `SelfUpdateWorker`.
- **Upgraded Edge Panel (100% Offline, No Accessibility Service)**:
  - Thin customizable handle (`4–16 dp`, left/right side, height, Y%, opacity, haptic feedback, UsageStats fullscreen auto-hide) with panel views attached only while open and Pause/Resume/Stop notification controls.
  - Five interactive tabs (**Apps** up to 20, **Contacts** up to 8 with call/long-press WhatsApp, **Tools**, **Clipboard** up to 30 items with search & pin, **Quick Settings** + Shizuku Pro toggles).
  - Draggable, minimizable, semi-transparent, resizable floating mini-windows (Calculator, Room-backed Notes, Timer, Stopwatch, Unit Converter) with remembered bounds and drag-to-close zone, Light/Dark/AMOLED/Material You themes, Android 12+ blur, JSON backup/restore, `EdgePanelStudioScreen`, and the **Edge Panel** Glance widget (`WidgetRegistry` — 13 total widgets).


## v2.0.0 — Storage Cleaner, Offline Scanner & PDF Tools, Price Tracker & Widget Studio

### Highlights
- **Storage Cleaner** (`ToolCategory.STORAGE_CLEANER`, unified inside `junk_cleaner` with legacy route aliases preserved):
  - Animated storage ring (`StorageStatsManager` & `StatFs`) and 7-category breakdown (Images, Videos, Audio, Documents, Downloads, APKs, Apps).
  - Preview-first cleanup with explicit confirmation before every delete and 7-day MediaStore Trash support on Android 11+.
  - Scans app cache/temp files, large files over 50 MB, two-pass (size -> SHA-256) duplicates with automatic "Keep one" protection, old Downloads APKs, `.tmp`/`.log`/thumbnails/empty folders, aged screenshots & WhatsApp media (30/90/180-day filter), plus an Apps size & last-used view.
  - Weekly background WorkManager scan with `"You can free up X"` alert and Settings controls.
- **Scanner & PDF Tools** (`ToolCategory.UTILITIES`, 100% offline):
  - ML Kit Document Scanner primary flow with automatic CameraX + Sobel 4-corner perspective warp & filter fallback for devices without Google Play Services.
  - ID Card Mode (front + back combined onto one A4 PDF), Images to PDF, Merge PDFs, Split page ranges, Compress (Low/Medium/High with before/after size), Lock & Unlock password encryption, Hand-drawn & Image Signature placement, Page Organizer grid (rotate/reorder/delete), PDF to Images, Text Watermark, and Bundled ML Kit Searchable OCR PDF + `.txt` export.
  - Room `scan_pdf_history` persistence with search, rename, share, and delete.
- **Price Tracker** (`ToolCategory.UTILITIES`):
  - Track products from Amazon, Flipkart, Meesho, Myntra, and Ajio via pasted URLs or direct Android Share Sheet links (`ACTION_SEND`).
  - Short-link follower, per-platform `PriceProvider` extractors with optional affiliate BuildConfig hooks, OkHttp JSON-LD/OpenGraph parsing, offscreen `WebView` fallback, exponential failure backoff, and high-priority `"Price Alerts"` notifications (`BigPictureStyle`, zero duplicate alerts).
  - Vico `compose-m3` price history chart, target price & alert mode editor, configurable periodic WorkManager checks (`15m`/`30m`/`1h`/`6h`), and optional Live Mode foreground service (1-min interval, 5-item cap).
- **Home Screen Widgets & v2.0 Styles** (`WidgetRegistry` — 12 total widgets):
  - Added **Storage Cleaner**, **Scan & PDF**, and **Price Tracker** Glance widgets in Small, Medium, and Large layouts.
  - Added v2.0 widget customization: Transparent (0–100% slider), Glass, Solid, Outline, Dynamic color, Auto/Light/Dark text contrast, corner radius, refresh interval, and one-tap `"Add to home screen"` pinning in each tool's top bar and `WidgetPickerScreen`.
