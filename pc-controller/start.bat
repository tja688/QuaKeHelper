@echo off
echo ========================================
echo   QuaKeHelper PC Controller
echo ========================================
echo.

if "%1"=="" (
    echo 用法: start.bat ^<手机IP地址^> [端口]
    echo 示例: start.bat 192.168.1.100
    echo       start.bat 192.168.1.100 8765
    echo.
    set /p HOST="请输入手机 IP 地址: "
) else (
    set HOST=%1
)

if "%2"=="" (
    set PORT=8765
) else (
    set PORT=%2
)

echo 连接到: %HOST%:%PORT%
echo.

cd /d "%~dp0"
.\venv\Scripts\python.exe controller.py --host %HOST% --port %PORT%

pause
