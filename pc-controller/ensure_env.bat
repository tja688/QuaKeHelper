@echo off
setlocal

set "PC_DIR=%~dp0"
set "PC_VENV=%PC_DIR%venv"
set "PC_PYTHON=%PC_VENV%\Scripts\python.exe"
set "ADB_EXE="

if not exist "%PC_PYTHON%" (
    echo [Setup] Python virtual environment not found, creating one...
    where py >nul 2>&1
    if %errorlevel% equ 0 (
        py -3 -m venv "%PC_VENV%"
    ) else (
        where python >nul 2>&1
        if %errorlevel% equ 0 (
            python -m venv "%PC_VENV%"
        ) else (
            echo [Error] Python 3 was not found.
            exit /b 1
        )
    )
)

if not exist "%PC_PYTHON%" (
    echo [Error] Failed to create Python virtual environment.
    exit /b 1
)

call "%PC_PYTHON%" -c "import websocket, pynput" >nul 2>&1
if errorlevel 1 (
    echo [Setup] Installing controller dependencies...
    call "%PC_PYTHON%" -m pip install -r "%PC_DIR%requirements.txt"
    if errorlevel 1 (
        echo [Error] Failed to install Python dependencies.
        exit /b 1
    )
)

where adb >nul 2>&1
if not errorlevel 1 (
    set "ADB_EXE=adb"
) else if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" (
    set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
) else if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\platform-tools\adb.exe" (
    set "ADB_EXE=%ANDROID_SDK_ROOT%\platform-tools\adb.exe"
) else if defined ANDROID_HOME if exist "%ANDROID_HOME%\platform-tools\adb.exe" (
    set "ADB_EXE=%ANDROID_HOME%\platform-tools\adb.exe"
)

endlocal & set "PC_PYTHON=%PC_PYTHON%" & set "ADB_EXE=%ADB_EXE%"
exit /b 0
