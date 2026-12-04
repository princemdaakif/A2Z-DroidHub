# A2Z DroidHub

**Device info, open-source apps, phone clone, media tools, and Shizuku Pro utilities in one clean dashboard.**

By **Mohammed Aakif** (`@princemdaakif`)

- **Application ID**: `com.deviceinfo.aakif`
- **Module**: `:app`
- **Minimum Android**: Android 9.0 (API 28) · **Target SDK**: 36
- **Privacy**: Offline-first, zero ads, zero trackers, zero analytics, no user accounts.

## Editions
- **Lite (`lite`)** -> `A2Z-DroidHub-lite.apk`
- **Full (`full`)** -> `A2Z-DroidHub-full.apk`

## Dashboard & Core Features
- **Live Device Summary**: Battery health/capacity/cycles, charge session history, RAM/storage/CPU telemetry, 60/90/120/144 Hz display modes, Home Screen Glance Widgets, and Live Monitor notification.
- **Open-Source App Store**: Open-source essentials, pre-patched ReVanced YouTube & Morphe YouTube with 2-step MicroG install, version rollback, and 6-hour update checks.
- **Quick Share & Phone Clone**: Offline encrypted (AES-256-GCM + SHA-256) transfer over Wi-Fi Direct, LocalOnlyHotspot, or same Wi-Fi with QR + 6-digit pairing, Web Receive, and default-SMS restore.

## Tools

### Device & Hardware
- Phone health check, Used-phone checker, Two-source accuracy check, Offline phone specs lookup
- Hardware tests, Hardware diagnostics suite (touch heatmap, buttons, burn-in, wattage rank)
- Display info & tests, Sensor tools (compass, spirit level, barometer), Signal info, Security check
- Live floating stats overlay, Export device info (text report & high-res spec image)

### Battery & Charging
- Battery tools (usage stats, charging history, health estimate)
- Charger tester (live voltage, current, wattage graph)
- Thermal log (temperature timeline & hottest apps)

### Apps
- App Manager, Bulk uninstaller, Installed app timeline, Disabled & hidden apps
- Screen-time stats & usage limits, Background app monitor, App lock (PIN/biometric)
- APK backup, APK / Split APK installer (`.apk`, `.apks`, `.xapk`), APK share over Wi-Fi

### Network & Privacy
- Private DNS switcher (11 providers + speed test), Local Ad & Tracker Blocker VPN
- App permission audit, Private vault (AES-256 Keystore), Permission Center
- Speed test / Ping / IP, Wi-Fi info, Wi-Fi analyzer, Wi-Fi QR share, Network scanner
- Data usage monitor, Traceroute & DNS lookup, Whois & SSL checker, Bluetooth scanner, IP & DNS leak test, Transfer diagnostics

### Storage & Files
- Storage analyzer & read/write speed test, Junk cleaner, Leftover cleaner
- Large files finder, Duplicate finder (SHA-256), File manager (zip / 7z), Secure delete
- PC Link & FTP server (browse/upload/download storage from PC browser or FTP)

### Media & Camera
- Video Downloader (yt-dlp, FFmpeg, aria2c — YouTube, Instagram, Facebook, X, TikTok, Reddit, Vimeo, Pinterest, Threads, Snapchat, LinkedIn, SoundCloud & more)
- GIF & Video trimmer, Background remover (ML Kit Subject Segmentation), Image compressor, Video compressor (Media3)
- Camera info, Audio tools, Decibel meter, Color picker, Screen mirror

### Utilities & Automation
- QR scanner & generator (ML Kit + vCard + Room history), Document scanner, Text scanner (OCR)
- Clipboard history, Flashlight (SOS/strobe), Stopwatch/timer/world clock, Unit converter & calculator
- Password generator, Quick notes, Text tools & hashes, Screen filters (blue light / extra dim), Quick shortcuts
- Ready-made & custom 3-step Automation (`WHEN -> ONLY IF -> THEN`) with run history

## Pro mode (optional, needs Shizuku)
- Component blocker (disable boot receivers, background services & ad trackers, search & Restore all)
- Advanced installer (silent install, batch `.apk`/`.apks`/`.xapk`/`.apkm`, runtime permission grant, downgrade & low-target-SDK bypass flags)
- Doze & standby manager (standby buckets, deep-sleep whitelist, Aggressive/Balanced/Relaxed presets, deep sleep test with undo)
- Wakeup inspector (idle CPU wakeups, alarms & wakelock drain reports)
- Background job manager (inspect, run now, restrict or cancel scheduled jobs)
- Real Battery Saver toggle, Auto Charge Turn-off (10-second verified hardware charge limit with Alert Mode fallback)
- Force Stop, App Freeze & Batch Permission Grant with protected-app safeguards
- Wireless ADB pairing helper, Hidden Settings launcher, Pro actions log & one-tap Undo snapshots, Pro & Install Tutorials

## Build & Release
```bash
# Build Lite & Full debug APKs
./gradlew assembleDebug

# Run unit tests
./gradlew :app:testDebugUnitTest
```

### GitHub Actions Release Signing
`.github/workflows/release.yml` builds `A2Z-DroidHub-lite.apk` and `A2Z-DroidHub-full.apk` on release publish or manual dispatch. Configure these repository secrets in **GitHub -> Settings -> Secrets and variables -> Actions**:
- `KEYSTORE_BASE64`: single-line base64-encoded `.jks` keystore
- `KEYSTORE_PASSWORD`: keystore password
- `KEY_ALIAS`: signing key alias (`a2z`)
- `KEY_PASSWORD`: key password

## Credits
- **By Mohammed Aakif** (`@princemdaakif`)
- WhatsApp Community available inside **Settings -> About & Community**.
