A2Z DroidHub — Windows PC Monitor Helper
==========================================

How to use:
1. Extract this ZIP folder anywhere on your Windows 10 or Windows 11 PC.
2. Double-click "Start-PC-Monitor.bat" (no Python or third-party install needed).
3. Allow Windows Firewall access on Private network if Windows asks.
4. Note the 6-digit Pairing Code shown in the helper window.
5. Make sure your phone and PC are on the same Wi-Fi or USB tethering network,
   open "PC Monitor" in A2Z DroidHub, pick your PC (or enter its IP),
   type the 6-digit pairing code, and tap Connect.

Notes:
- All stats are sent over an encrypted connection (RSA-2048 key exchange +
  AES-256-CBC + HMAC-SHA256 authenticated with your pairing code).
- CPU, RAM, Disk and Network stats work without Administrator rights.
- CPU temperature depends on your hardware sensors and Windows permissions. If
  Windows blocks WMI thermal sensors, run the helper as Administrator or keep
  LibreHardwareMonitor running in the background; otherwise the phone displays "--".
