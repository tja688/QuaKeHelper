@echo off
setlocal
echo ========================================
echo   QuaKeHelper PC Controller
echo ========================================
echo.

if "%1"=="" (
    set HOST_ARG=
) else (
    set HOST_ARG=--host %1
)

if "%2"=="" (
    set PORT_ARG=
) else (
    set PORT_ARG=--port %2
)

call "%~dp0ensure_env.bat"
if %errorlevel% neq 0 (
    echo [Error] Environment setup failed.
    pause
    exit /b 1
)

cd /d "%~dp0"
echo Using controller_config.json defaults. Pass args to override.
echo.
"%PC_PYTHON%" controller.py %HOST_ARG% %PORT_ARG%

pause
