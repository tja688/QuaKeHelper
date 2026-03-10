# QuaKeHelper

QuaKeHelper is a teleprompter and presentation helper for Quark smart glasses.
It has two parts:

- `android-app/`: runs on the glasses or Android device, intercepts hardware keys, performs swipe gestures, and exposes a WebSocket server.
- `pc-controller/`: runs on Windows, connects to the Android WebSocket server, and simulates configurable PC keys for presentation control.

## What changed in this version

The old mouse-flick-to-scroll implementation is still kept in the Android codebase, but it is temporarily disabled behind an explicit entry guard.

The active control model now uses two hardware key groups:

- Media keys: `MENU` and `MEDIA_PLAY_PAUSE`
- Volume keys: `VOLUME_UP` and `VOLUME_DOWN`

These two key groups can now be combined in software:

- Swap the order inside the media key group
- Swap the order inside the volume key group
- Swap which key group is responsible for:
  - teleprompter screen swipe
  - PC/PPT control

Default Android behavior:

- Media keys control screen swipe
- `MENU` = up swipe
- `MEDIA_PLAY_PAUSE` = down swipe
- Volume keys control PC/PPT
- `VOLUME_UP` = previous slide / left arrow
- `VOLUME_DOWN` = next slide / right arrow

All intercepted keys are consumed by the Accessibility Service to avoid triggering the original media or volume behavior.

## Repository structure

- `android-app/`
  - Android app source
  - Accessibility Service gesture execution
  - On-device WebSocket server
- `pc-controller/`
  - Windows controller
  - Local hotkey sender for Android swipe commands
  - Remote output key simulator for PPT or teleprompter software
- `auto_start.bat`
  - Recommended Windows entry script
  - Reads PC config, prepares `adb forward` when needed, and starts the controller

## Android app

### Main functions

- Intercepts `MENU`, `MEDIA_PLAY_PAUSE`, `VOLUME_UP`, and `VOLUME_DOWN`
- Maps one key group to swipe gestures on Android
- Maps the other key group to logical presentation actions:
  - `presentation_prev`
  - `presentation_next`
- Broadcasts logical actions to the PC controller over WebSocket

### Android UI mapping controls

The app now exposes three mapping toggles on the main screen:

- Key group role toggle
  - Media keys -> swipe, volume keys -> PC control
  - or
  - Volume keys -> swipe, media keys -> PC control
- Media key order toggle
- Volume key order toggle

This allows software-side combinations without changing the hardware.

### Accessibility requirement

After installing or reinstalling the APK, you must enable the Accessibility Service again:

- Settings -> Accessibility -> QuaKeHelper Accessibility Service

Without it, key interception and swipe execution will not work.

## PC controller

### Config file

The PC side now uses a single config file:

- [pc-controller/controller_config.json](./pc-controller/controller_config.json)

It contains:

- `connection.host`
- `connection.port`
- `local_input_binds`
- `remote_output_binds`

Example:

```json
{
  "connection": {
    "host": "127.0.0.1",
    "port": 8765
  },
  "remote_output_binds": {
    "presentation_prev": {
      "type": "special",
      "key": "left",
      "description": "Left Arrow"
    },
    "presentation_next": {
      "type": "special",
      "key": "right",
      "description": "Right Arrow"
    }
  }
}
```

### Remote output binding types

`remote_output_binds` currently supports:

- `special`
  - single special key such as `left`, `right`, `page_up`, `page_down`, `enter`
- `combo`
  - combination such as `ctrl + shift + page_down`

Example combo:

```json
{
  "presentation_next": {
    "type": "combo",
    "keys": ["ctrl", "shift", "page_down"],
    "description": "Ctrl+Shift+PageDown"
  }
}
```

### Local hotkey config

`local_input_binds` controls which PC-side keyboard or mouse buttons send:

- `swipe_up`
- `swipe_down`

These commands still let the PC manually drive the Android teleprompter when needed.

## Windows startup

### Recommended: `auto_start.bat`

Run:

```bat
auto_start.bat
```

What it does:

1. Ensures the Python virtual environment exists
2. Installs dependencies if missing
3. Reads host and port from `pc-controller/controller_config.json`
4. If host is `127.0.0.1`, runs:

```bat
adb forward tcp:<port> tcp:<port>
```

5. Starts the PC controller

### Manual startup

```bat
pc-controller\start.bat
```

Optional overrides:

```bat
pc-controller\start.bat 192.168.1.100 8765
```

### Rebinding local hotkeys

```bat
pc-controller\rebind.bat
```

This edits `local_input_binds` inside `controller_config.json`.

## Python dependencies

The controller auto-installs these when using the provided batch scripts:

- `websocket-client`
- `pynput`

If you want to install manually:

```bat
cd pc-controller
python -m venv venv
venv\Scripts\python.exe -m pip install -r requirements.txt
```

## Android build

Open `android-app/` in Android Studio, or build from command line:

```bat
cd android-app
gradlew.bat assembleDebug
```

Generated APK:

- `android-app/app/build/outputs/apk/debug/app-debug.apk`

## Typical local testing flow

1. Install the Android app
2. Enable the Accessibility Service
3. Start the Android foreground service from the app
4. On Windows, run `auto_start.bat`
5. Confirm the Android UI shows `WebSocket connected`
6. Test the selected key mapping combination

## Notes for future development

- The legacy mouse gesture detector is intentionally preserved in the Android project.
- It is temporarily disabled through an explicit entry isolation constant, not deleted.
- This is deliberate so the old path can be restored or compared later without reimplementation.
