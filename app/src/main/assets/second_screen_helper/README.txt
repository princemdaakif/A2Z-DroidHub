A2Z DroidHub — Second Screen Helper & Virtual Display Notices
=============================================================

HOW TO USE (Windows 10 / Windows 11):
1. Extract this ZIP folder anywhere on your PC.
2. (For an EXTENDED second display instead of mirroring):
   Run "Install-Virtual-Display-Driver.bat" or download the official
   MIT-licensed Virtual Display Driver from:
   https://github.com/VirtualDrivers/Virtual-Display-Driver/releases/latest
   Then open Windows Settings > System > Display and verify "Extend these displays".
3. Double-click "Start-Second-Screen.bat".
4. Allow Windows Firewall access on Private network if prompted (UDP 48731 / TCP 48730).
5. Connect phone and PC to the same Wi-Fi network or Android USB Tethering.
6. Open "Second Screen" in A2Z DroidHub, enter the 6-digit pairing code, pick
   Smooth or Sharp quality, and tap Connect.

OPEN-SOURCE LICENCE NOTICES:
- Virtual Display Driver integration is designed for VirtualDrivers/Virtual-Display-Driver
  (MIT License: https://github.com/VirtualDrivers/Virtual-Display-Driver/blob/master/LICENSE).
  That driver is NOT bundled inside the APK so you always install the official signed
  Windows release directly from the upstream project, in full compliance with MIT and
  Microsoft WDK sample redistribution terms.
- All video frames and touch commands between phone and PC are encrypted with
  RSA-2048 OAEP + AES-256-CBC + HMAC-SHA256 using your 6-digit pairing code.
