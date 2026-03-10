@echo off
setlocal
echo ========================================
echo   QuaKeHelper 快捷键改绑
echo ========================================
echo.

call "%~dp0ensure_env.bat"
if %errorlevel% neq 0 (
    echo [Error] Environment setup failed.
    pause
    exit /b 1
)

cd /d "%~dp0"
"%PC_PYTHON%" controller.py --rebind

pause
