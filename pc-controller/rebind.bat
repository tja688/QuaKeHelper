@echo off
echo ========================================
echo   QuaKeHelper 快捷键改绑
echo ========================================
echo.

if "%1"=="" (
    set /p HOST="请输入手机 IP 地址: "
) else (
    set HOST=%1
)

cd /d "%~dp0"
.\venv\Scripts\python.exe controller.py --host %HOST% --rebind

pause
