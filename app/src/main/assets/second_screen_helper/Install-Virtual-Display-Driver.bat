@echo off
title Virtual Display Driver (MIT License) - Official Download
echo ===============================================================
echo   A2Z DroidHub — Extended Monitor Driver Setup (Optional)
echo ===============================================================
echo.
echo Windows needs an Indirect Display Driver (IddCx) to create an
echo extra extended virtual screen instead of mirroring your primary
echo monitor.
echo.
echo Recommended open-source driver:
echo   VirtualDrivers / Virtual-Display-Driver (MIT License)
echo   https://github.com/VirtualDrivers/Virtual-Display-Driver
echo.
echo Steps:
echo 1. Your browser will open the official GitHub releases page.
echo 2. Download the signed Windows installer (.exe / .zip) and install it.
echo 3. Confirm you see a 2nd screen in Windows Settings ^> System ^> Display.
echo    (Set Multiple displays = "Extend these displays")
echo 4. Run Start-Second-Screen.bat again.
echo.
start https://github.com/VirtualDrivers/Virtual-Display-Driver/releases/latest
pause
