"""
QuaKeHelper PC Controller
=========================
PC side controller. It can:
1. Listen for local keyboard/mouse hotkeys and send swipe commands to Android.
2. Receive logical presentation actions from Android and simulate PC keys.

Default local hotkeys:
    Ctrl+Shift+[  -> swipe_up
    Ctrl+Shift+]  -> swipe_down

Configuration:
    controller_config.json stores:
    - connection host/port
    - local_input_binds
    - remote_output_binds

Examples:
    python controller.py
    python controller.py --host 127.0.0.1 --port 8765
    python controller.py --rebind
    python controller.py --print-connection
"""

import argparse
import copy
import json
import os
import sys
import threading
import time
from datetime import datetime


BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DEFAULT_CONFIG_FILE = os.path.join(BASE_DIR, "controller_config.json")

DEFAULT_CONFIG = {
    "connection": {
        "host": "127.0.0.1",
        "port": 8765,
    },
    "local_input_binds": {
        "swipe_up": {
            "type": "keyboard",
            "modifiers": ["ctrl", "shift"],
            "key": "[",
            "description": "Ctrl+Shift+[",
        },
        "swipe_down": {
            "type": "keyboard",
            "modifiers": ["ctrl", "shift"],
            "key": "]",
            "description": "Ctrl+Shift+]",
        },
    },
    "remote_output_binds": {
        "presentation_prev": {
            "type": "special",
            "key": "left",
            "description": "Left Arrow",
        },
        "presentation_next": {
            "type": "special",
            "key": "right",
            "description": "Right Arrow",
        },
    },
}


websocket = None
keyboard = None
mouse = None


def deep_merge_dict(base, override):
    result = copy.deepcopy(base)
    for key, value in override.items():
        if isinstance(value, dict) and isinstance(result.get(key), dict):
            result[key] = deep_merge_dict(result[key], value)
        else:
            result[key] = copy.deepcopy(value)
    return result


def save_controller_config(config_file, config):
    os.makedirs(os.path.dirname(config_file), exist_ok=True)
    with open(config_file, "w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=2, ensure_ascii=False)


def load_controller_config(config_file):
    config = copy.deepcopy(DEFAULT_CONFIG)
    if not os.path.exists(config_file):
        save_controller_config(config_file, config)
        return config

    try:
        with open(config_file, "r", encoding="utf-8") as handle:
            loaded = json.load(handle)
        if isinstance(loaded, dict):
            config = deep_merge_dict(config, loaded)
    except Exception:
        pass

    return config


def get_connection_settings(config_file):
    config = load_controller_config(config_file)
    connection = config.get("connection", {})
    host = str(connection.get("host", DEFAULT_CONFIG["connection"]["host"]))
    port = int(connection.get("port", DEFAULT_CONFIG["connection"]["port"]))
    return host, port


def import_runtime_modules():
    global websocket, keyboard, mouse

    if websocket is not None and keyboard is not None and mouse is not None:
        return

    try:
        import websocket as websocket_module
    except ImportError:
        print("[Error] Missing dependency: websocket-client")
        print("        Run: pip install websocket-client")
        sys.exit(1)

    try:
        from pynput import keyboard as keyboard_module, mouse as mouse_module
    except ImportError:
        print("[Error] Missing dependency: pynput")
        print("        Run: pip install pynput")
        sys.exit(1)

    websocket = websocket_module
    keyboard = keyboard_module
    mouse = mouse_module


class QuaKeController:
    """QuaKeHelper controller process."""

    SPECIAL_KEY_ALIASES = {
        "left": "left",
        "right": "right",
        "up": "up",
        "down": "down",
        "enter": "enter",
        "space": "space",
        "tab": "tab",
        "esc": "esc",
        "escape": "esc",
        "backspace": "backspace",
        "delete": "delete",
        "insert": "insert",
        "home": "home",
        "end": "end",
        "pageup": "page_up",
        "page_up": "page_up",
        "pagedown": "page_down",
        "page_down": "page_down",
        "shift": "shift",
        "shift_l": "shift_l",
        "shift_r": "shift_r",
        "ctrl": "ctrl",
        "ctrl_l": "ctrl_l",
        "ctrl_r": "ctrl_r",
        "alt": "alt",
        "alt_l": "alt_l",
        "alt_r": "alt_r",
        "cmd": "cmd",
        "cmd_l": "cmd_l",
        "cmd_r": "cmd_r",
    }

    def __init__(self, host=None, port=None, config_file=None):
        import_runtime_modules()

        self.config_file = os.path.abspath(config_file or DEFAULT_CONFIG_FILE)
        self.config = load_controller_config(self.config_file)

        default_host, default_port = get_connection_settings(self.config_file)
        self.host = host or default_host
        self.port = int(port if port is not None else default_port)

        self.ws = None
        self.connected = False
        self.running = True
        self.reconnect_delay = 2
        self.pressed_keys = set()

        self.keybinds = deep_merge_dict(
            DEFAULT_CONFIG["local_input_binds"],
            self.config.get("local_input_binds", {}),
        )
        self.remote_output_binds = deep_merge_dict(
            DEFAULT_CONFIG["remote_output_binds"],
            self.config.get("remote_output_binds", {}),
        )
        self.mouse_binds = {}
        self._parse_mouse_binds()

        self.keyboard_sim = keyboard.Controller()

    def save_config(self):
        self.config["connection"] = {
            "host": self.host,
            "port": self.port,
        }
        self.config["local_input_binds"] = self.keybinds
        self.config["remote_output_binds"] = self.remote_output_binds
        save_controller_config(self.config_file, self.config)
        self.log(f"[OK] Config saved to {self.config_file}")

    def _parse_mouse_binds(self):
        self.mouse_binds = {}
        for action, bind in self.keybinds.items():
            if bind.get("type") != "mouse":
                continue

            button_name = str(bind.get("button", "")).lower()
            if button_name in ("xbutton1", "x1", "side1", "back"):
                self.mouse_binds[mouse.Button.x1] = action
            elif button_name in ("xbutton2", "x2", "side2", "forward"):
                self.mouse_binds[mouse.Button.x2] = action

    def connect(self):
        url = f"ws://{self.host}:{self.port}"
        self.log(f"Connecting to {url} ...")

        while self.running:
            try:
                self.ws = websocket.WebSocketApp(
                    url,
                    on_open=self._on_open,
                    on_message=self._on_message,
                    on_error=self._on_error,
                    on_close=self._on_close,
                )
                self.ws.run_forever(ping_interval=10, ping_timeout=5)
            except Exception as exc:
                self.log(f"Connection error: {exc}")

            if self.running:
                self.connected = False
                self.log(f"Retrying in {self.reconnect_delay} seconds...")
                time.sleep(self.reconnect_delay)

    def _on_open(self, ws):
        self.connected = True
        self.log("[OK] Connected to Android device")
        self.log("Local input binds:")
        for action, bind in self.keybinds.items():
            self.log(f"  {bind.get('description', action)} -> {action}")

        self.log("Remote output binds:")
        for action, bind in self.remote_output_binds.items():
            self.log(f"  {action} -> {self.describe_output_binding(bind)}")

    def _on_message(self, ws, message):
        try:
            data = json.loads(message)
        except json.JSONDecodeError:
            self.log(f"[Android] {message}")
            return

        msg_type = data.get("type", "")
        msg_text = data.get("message", "")

        if msg_type == "pong":
            return

        if msg_type == "key_event":
            if msg_text in ("presentation_prev", "volume_up"):
                self.trigger_remote_output("presentation_prev")
                return
            if msg_text in ("presentation_next", "volume_down"):
                self.trigger_remote_output("presentation_next")
                return

        self.log(f"[Android] {msg_type}: {msg_text}")

    def _on_error(self, ws, error):
        self.log(f"WebSocket error: {error}")

    def _on_close(self, ws, close_status, close_msg):
        self.connected = False
        self.log("WebSocket disconnected")

    def send_command(self, command):
        if self.connected and self.ws:
            try:
                self.ws.send(command)
                self.log(f">>> Sent: {command}")
            except Exception as exc:
                self.log(f"Send failed: {exc}")
        else:
            self.log(f"[Warn] Not connected, cannot send: {command}")

    def describe_output_binding(self, binding):
        if not isinstance(binding, dict):
            return "invalid"

        if binding.get("description"):
            return str(binding["description"])

        binding_type = binding.get("type", "special")
        if binding_type == "combo":
            return "+".join(binding.get("keys", []))
        return str(binding.get("key", ""))

    def resolve_output_key(self, token):
        normalized = str(token).strip().lower()
        if not normalized:
            raise ValueError("empty key token")

        if len(normalized) == 1:
            return normalized

        key_name = self.SPECIAL_KEY_ALIASES.get(normalized, normalized)
        if hasattr(keyboard.Key, key_name):
            return getattr(keyboard.Key, key_name)

        raise ValueError(f"unsupported key token: {token}")

    def press_output_binding(self, binding):
        if not isinstance(binding, dict):
            raise ValueError("binding must be an object")

        binding_type = str(binding.get("type", "special")).lower()

        if binding_type == "combo":
            keys = binding.get("keys", [])
            resolved_keys = [self.resolve_output_key(item) for item in keys]
            for item in resolved_keys:
                self.keyboard_sim.press(item)
            for item in reversed(resolved_keys):
                self.keyboard_sim.release(item)
            return

        key_token = binding.get("key", "")
        resolved_key = self.resolve_output_key(key_token)
        self.keyboard_sim.press(resolved_key)
        self.keyboard_sim.release(resolved_key)

    def trigger_remote_output(self, action_name):
        binding = self.remote_output_binds.get(action_name)
        if binding is None:
            self.log(f"[Warn] No remote output binding configured for {action_name}")
            return

        try:
            self.press_output_binding(binding)
            self.log(f"[Remote] {action_name} -> {self.describe_output_binding(binding)}")
        except Exception as exc:
            self.log(f"[Error] Failed to execute {action_name}: {exc}")

    def _normalize_key(self, key):
        if hasattr(key, "char") and key.char:
            return key.char

        if hasattr(key, "vk"):
            if key.vk == 219:
                return "["
            if key.vk == 221:
                return "]"

        return str(key).replace("Key.", "").lower()

    def _check_keyboard_bind(self, current_key):
        for action, bind in self.keybinds.items():
            if bind.get("type") != "keyboard":
                continue

            required_mods = set(bind.get("modifiers", []))
            target_key = bind.get("key", "")

            active_mods = set()
            if any(key_name in self.pressed_keys for key_name in ("ctrl_l", "ctrl_r", "ctrl")):
                active_mods.add("ctrl")
            if any(key_name in self.pressed_keys for key_name in ("shift_l", "shift_r", "shift")):
                active_mods.add("shift")
            if any(key_name in self.pressed_keys for key_name in ("alt_l", "alt_r", "alt")):
                active_mods.add("alt")

            if active_mods == required_mods and current_key == target_key:
                return action

        return None

    def on_key_press(self, key):
        key_name = self._normalize_key(key)
        self.pressed_keys.add(key_name)

        action = self._check_keyboard_bind(key_name)
        if action:
            self.send_command(action)

    def on_key_release(self, key):
        key_name = self._normalize_key(key)
        self.pressed_keys.discard(key_name)

        if key == keyboard.Key.esc:
            self.log("ESC pressed, exiting...")
            self.running = False
            if self.ws:
                self.ws.close()
            return False

        return True

    def on_mouse_click(self, x, y, button, pressed):
        if pressed and button in self.mouse_binds:
            self.send_command(self.mouse_binds[button])

    def start_listeners(self):
        kb_listener = keyboard.Listener(
            on_press=self.on_key_press,
            on_release=self.on_key_release,
        )
        kb_listener.daemon = True
        kb_listener.start()

        if self.mouse_binds:
            ms_listener = mouse.Listener(on_click=self.on_mouse_click)
            ms_listener.daemon = True
            ms_listener.start()
            self.log("Mouse side-button listener started")

        self.log("Keyboard listener started")
        return kb_listener

    def log(self, message):
        timestamp = datetime.now().strftime("%H:%M:%S")
        print(f"[{timestamp}] {message}", flush=True)

    def print_banner(self):
        print()
        print("=" * 54)
        print("  QuaKeHelper PC Controller v1.1")
        print("=" * 54)
        print(f"  Target device: {self.host}:{self.port}")
        print(f"  Config file:   {self.config_file}")
        print("  Local input binds:")
        for action, bind in self.keybinds.items():
            print(f"    {bind.get('description', action):24s} -> {action}")
        print("  Remote output binds:")
        for action, bind in self.remote_output_binds.items():
            print(f"    {action:24s} -> {self.describe_output_binding(bind)}")
        print("  Press ESC to exit")
        print("=" * 54)
        print()

    def run(self):
        self.print_banner()
        listener = self.start_listeners()

        ws_thread = threading.Thread(target=self.connect, daemon=True)
        ws_thread.start()

        try:
            while self.running:
                time.sleep(0.1)
        except KeyboardInterrupt:
            self.log("Ctrl+C received, exiting...")

        self.running = False
        if self.ws:
            self.ws.close()
        self.log("Exited [OK]")
        return listener


def interactive_rebind(controller):
    print("\n=== Local input rebind ===")
    print("Current binds:")
    actions = list(controller.keybinds.keys())
    for index, action in enumerate(actions, start=1):
        bind = controller.keybinds[action]
        print(f"  {index}. {action}: {bind.get('description', action)}")

    print("\nChoose a bind to change (number), or 'q' to quit:")
    choice = input("> ").strip()

    if choice.lower() == "q":
        return

    try:
        selected_index = int(choice) - 1
        action = actions[selected_index]
    except (ValueError, IndexError):
        print("Invalid input")
        return

    print(f"\nEditing '{action}'")
    print("Bind type: 1=keyboard combo  2=mouse side button")
    bind_type = input("> ").strip()

    if bind_type == "1":
        print("Enter modifiers (comma separated, for example ctrl,shift):")
        raw_mods = input("> ").strip()
        modifiers = [item.strip().lower() for item in raw_mods.split(",") if item.strip()]
        print("Enter main key (for example [ or ] or a):")
        key_name = input("> ").strip()
        description = "+".join([item.capitalize() for item in modifiers] + [key_name])
        controller.keybinds[action] = {
            "type": "keyboard",
            "modifiers": modifiers,
            "key": key_name,
            "description": description,
        }
        print(f"[OK] Bound: {description} -> {action}")
    elif bind_type == "2":
        print("Choose mouse button: 1=side button 1(back)  2=side button 2(forward)")
        button_choice = input("> ").strip()
        if button_choice == "1":
            button_name = "xbutton1"
            description = "Mouse Back"
        else:
            button_name = "xbutton2"
            description = "Mouse Forward"

        controller.keybinds[action] = {
            "type": "mouse",
            "button": button_name,
            "description": description,
        }
        print(f"[OK] Bound: {description} -> {action}")
    else:
        print("Invalid bind type")
        return

    controller._parse_mouse_binds()
    controller.save_config()


def main():
    bootstrap_parser = argparse.ArgumentParser(add_help=False)
    bootstrap_parser.add_argument("--config", default=DEFAULT_CONFIG_FILE)
    bootstrap_parser.add_argument("--print-connection", action="store_true")
    bootstrap_args, remaining = bootstrap_parser.parse_known_args()

    config_file = os.path.abspath(bootstrap_args.config)
    config_host, config_port = get_connection_settings(config_file)

    if bootstrap_args.print_connection:
        print(f"{config_host}|{config_port}")
        return

    parser = argparse.ArgumentParser(
        description="QuaKeHelper PC Controller - send swipes to Android and receive presentation actions",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
Examples:
    python controller.py
    python controller.py --host 192.168.1.100
    python controller.py --host 192.168.1.100 --port 8765
    python controller.py --rebind
        """,
        parents=[bootstrap_parser],
    )

    parser.add_argument("--host", default=config_host, help="Android device host")
    parser.add_argument("--port", type=int, default=config_port, help="WebSocket port")
    parser.add_argument("--rebind", action="store_true", help="Edit local input binds")
    args = parser.parse_args(remaining)

    controller = QuaKeController(args.host, args.port, args.config)

    if args.rebind:
        interactive_rebind(controller)
        print("\nContinue running after rebind? (y/n)")
        if input("> ").strip().lower() != "y":
            return

    controller.run()


if __name__ == "__main__":
    main()
