# Changelog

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
