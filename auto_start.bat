@echo off
setlocal
title QuaKeHelper PC Controller - Starting...

echo [1/2] ADB forwarding (8765)...
adb forward tcp:8765 tcp:8765
if %errorlevel% neq 0 (
    echo [Warning] ADB forward failed.
) else (
    echo [OK] ADB forward successful.
)

echo.

cd /d "%~dp0pc-controller"
echo [2/2] Running PC Controller on 127.0.0.1:8765...
".\venv\Scripts\python.exe" controller.py --host 127.0.0.1 --port 8765

if %errorlevel% neq 0 (
    echo [Error] Controller startup failed.
    pause
)
endlocal
