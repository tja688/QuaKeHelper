@echo off
setlocal
title QuaKeHelper PC Controller - Starting...

call "%~dp0pc-controller\ensure_env.bat"
if %errorlevel% neq 0 (
    echo [Error] Environment setup failed.
    pause
    exit /b 1
)

pushd "%~dp0pc-controller"
set "CONN_FILE=%TEMP%\quakehelper_connection.txt"
"%PC_PYTHON%" controller.py --print-connection > "%CONN_FILE%"
for /f "usebackq tokens=1,2 delims=|" %%a in ("%CONN_FILE%") do (
    set HOST=%%a
    set PORT=%%b
)
if exist "%CONN_FILE%" del "%CONN_FILE%"
if not defined HOST set HOST=127.0.0.1
if not defined PORT set PORT=8765
popd

echo [1/2] Preparing connection %HOST%:%PORT%...
if /i "%HOST%"=="127.0.0.1" (
    if defined ADB_EXE (
        "%ADB_EXE%" forward tcp:%PORT% tcp:%PORT%
        if %errorlevel% neq 0 (
            echo [Warning] ADB forward failed.
        ) else (
            echo [OK] ADB forward successful.
        )
    ) else (
        echo [Warning] adb not found, skipping port forwarding.
    )
) else (
    echo [Info] Non-local host configured, skipping adb forward.
)

echo.

cd /d "%~dp0pc-controller"
echo [2/2] Running PC Controller on %HOST%:%PORT%...
"%PC_PYTHON%" controller.py --host %HOST% --port %PORT%

if %errorlevel% neq 0 (
    echo [Error] Controller startup failed.
    pause
)
endlocal
