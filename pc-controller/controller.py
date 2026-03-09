"""
QuaKeHelper PC Controller
=========================
PC 端控制器 - 监听键盘/鼠标快捷键，通过 WebSocket 发送滑动指令到 Android 设备

默认快捷键:
    Ctrl+Shift+[  → 上滑 (swipe_up)
    Ctrl+Shift+]  → 下滑 (swipe_down)

支持改绑，包括鼠标侧键 (XBUTTON1, XBUTTON2)

依赖安装:
    pip install websocket-client pynput

用法:
    python controller.py --host <手机IP> --port 8765
"""

import argparse
import json
import sys
import time
import threading
import os
from datetime import datetime

try:
    import websocket
except ImportError:
    print("❌ 缺少依赖: websocket-client")
    print("   请运行: pip install websocket-client")
    sys.exit(1)

try:
    from pynput import keyboard, mouse
except ImportError:
    print("❌ 缺少依赖: pynput")
    print("   请运行: pip install pynput")
    sys.exit(1)


class QuaKeController:
    """PC 端 QuaKeHelper 控制器"""

    def __init__(self, host, port, config_file=None):
        self.host = host
        self.port = port
        self.ws = None
        self.connected = False
        self.running = True
        self.reconnect_delay = 2  # seconds
        self.config_file = config_file or os.path.join(
            os.path.dirname(os.path.abspath(__file__)), "keybinds.json"
        )

        # 当前按下的修饰键
        self.pressed_keys = set()

        # 默认快捷键绑定
        self.keybinds = {
            "swipe_up": {
                "type": "keyboard",
                "modifiers": ["ctrl", "shift"],
                "key": "[",
                "description": "Ctrl+Shift+["
            },
            "swipe_down": {
                "type": "keyboard",
                "modifiers": ["ctrl", "shift"],
                "key": "]",
                "description": "Ctrl+Shift+]"
            }
        }

        # 加载自定义按键绑定
        self.load_keybinds()

        # 鼠标侧键绑定
        self.mouse_binds = {}
        self._parse_mouse_binds()

        # 初始化键盘模拟控制器 (用于处理来自手机的指令)
        self.keyboard_sim = keyboard.Controller()

    def load_keybinds(self):
        """从配置文件加载快捷键绑定"""
        if os.path.exists(self.config_file):
            try:
                with open(self.config_file, 'r', encoding='utf-8') as f:
                    saved = json.load(f)
                    self.keybinds.update(saved)
                    self.log(f"✓ 已加载自定义快捷键配置: {self.config_file}")
            except Exception as e:
                self.log(f"⚠ 加载配置失败: {e}, 使用默认配置")

    def save_keybinds(self):
        """保存当前快捷键绑定到配置文件"""
        try:
            with open(self.config_file, 'w', encoding='utf-8') as f:
                json.dump(self.keybinds, f, indent=2, ensure_ascii=False)
            self.log(f"✓ 快捷键配置已保存到 {self.config_file}")
        except Exception as e:
            self.log(f"✗ 保存配置失败: {e}")

    def _parse_mouse_binds(self):
        """解析鼠标按键绑定"""
        self.mouse_binds = {}
        for action, bind in self.keybinds.items():
            if bind.get("type") == "mouse":
                btn = bind.get("button", "").lower()
                if btn in ("xbutton1", "x1", "side1", "back"):
                    self.mouse_binds[mouse.Button.x1] = action
                elif btn in ("xbutton2", "x2", "side2", "forward"):
                    self.mouse_binds[mouse.Button.x2] = action

    # ---- WebSocket ----

    def connect(self):
        """连接到 Android 设备的 WebSocket 服务器"""
        url = f"ws://{self.host}:{self.port}"
        self.log(f"正在连接到 {url} ...")

        while self.running:
            try:
                self.ws = websocket.WebSocketApp(
                    url,
                    on_open=self._on_open,
                    on_message=self._on_message,
                    on_error=self._on_error,
                    on_close=self._on_close
                )
                self.ws.run_forever(ping_interval=10, ping_timeout=5)

            except Exception as e:
                self.log(f"连接异常: {e}")

            if self.running:
                self.connected = False
                self.log(f"将在 {self.reconnect_delay} 秒后重连...")
                time.sleep(self.reconnect_delay)

    def _on_open(self, ws):
        self.connected = True
        self.log("✓ 已连接到 Android 设备!")
        self.log(f"快捷键绑定:")
        for action, bind in self.keybinds.items():
            self.log(f"  {bind['description']} → {action}")

    def _on_message(self, ws, message):
        try:
            data = json.loads(message)
            msg_type = data.get("type", "")
            msg_text = data.get("message", "")
            if msg_type == "pong":
                return  # 静默处理心跳
            
            # 处理来自手机的按键事件
            if msg_type == "key_event":
                if msg_text == "volume_up":
                    self.log("[Remote] 收到音量+ -> 模拟按下: ← (Left)")
                    self.keyboard_sim.press(keyboard.Key.left)
                    self.keyboard_sim.release(keyboard.Key.left)
                elif msg_text == "volume_down":
                    self.log("[Remote] 收到音量- -> 模拟按下: → (Right)")
                    self.keyboard_sim.press(keyboard.Key.right)
                    self.keyboard_sim.release(keyboard.Key.right)
                return

            self.log(f"[Android] {msg_type}: {msg_text}")
        except:
            self.log(f"[Android] {message}")

    def _on_error(self, ws, error):
        self.log(f"WebSocket错误: {error}")

    def _on_close(self, ws, close_status, close_msg):
        self.connected = False
        self.log("WebSocket 已断开")

    def send_command(self, command):
        """发送指令到 Android"""
        if self.connected and self.ws:
            try:
                self.ws.send(command)
                self.log(f">>> 发送: {command}")
            except Exception as e:
                self.log(f"发送失败: {e}")
        else:
            self.log(f"⚠ 未连接，无法发送: {command}")

    # ---- 输入监听 ----

    def _normalize_key(self, key):
        """将 pynput 按键对象转换为字符串"""
        if hasattr(key, 'char') and key.char:
            return key.char
        elif hasattr(key, 'vk'):
            # 特殊按键映射
            vk = key.vk
            if vk == 219:  # [
                return '['
            elif vk == 221:  # ]
                return ']'
        name = str(key).replace("Key.", "").lower()
        return name

    def _check_keyboard_bind(self, current_key):
        """检查当前按键组合是否匹配绑定"""
        for action, bind in self.keybinds.items():
            if bind.get("type") != "keyboard":
                continue

            required_mods = set(bind.get("modifiers", []))
            target_key = bind.get("key", "")

            # 检查修饰键
            active_mods = set()
            if any(k in self.pressed_keys for k in ("ctrl_l", "ctrl_r", "ctrl")):
                active_mods.add("ctrl")
            if any(k in self.pressed_keys for k in ("shift_l", "shift_r", "shift", "shift_r")):
                active_mods.add("shift")
            if any(k in self.pressed_keys for k in ("alt_l", "alt_r", "alt")):
                active_mods.add("alt")

            if active_mods == required_mods and current_key == target_key:
                return action

        return None

    def on_key_press(self, key):
        """键盘按下事件"""
        key_name = self._normalize_key(key)
        self.pressed_keys.add(key_name)

        action = self._check_keyboard_bind(key_name)
        if action:
            self.send_command(action)

    def on_key_release(self, key):
        """键盘释放事件"""
        key_name = self._normalize_key(key)
        self.pressed_keys.discard(key_name)

        # ESC 退出
        if key == keyboard.Key.esc:
            self.log("ESC 按下，准备退出...")
            self.running = False
            if self.ws:
                self.ws.close()
            return False

    def on_mouse_click(self, x, y, button, pressed):
        """鼠标按键事件"""
        if pressed and button in self.mouse_binds:
            action = self.mouse_binds[button]
            self.send_command(action)

    def start_listeners(self):
        """启动键盘和鼠标监听"""
        # 键盘监听
        kb_listener = keyboard.Listener(
            on_press=self.on_key_press,
            on_release=self.on_key_release
        )
        kb_listener.daemon = True
        kb_listener.start()

        # 鼠标监听（仅在有鼠标绑定时）
        if self.mouse_binds:
            ms_listener = mouse.Listener(on_click=self.on_mouse_click)
            ms_listener.daemon = True
            ms_listener.start()
            self.log("鼠标侧键监听已启动")

        self.log("键盘监听已启动")
        return kb_listener

    # ---- 工具 ----

    def log(self, message):
        """带时间戳的日志输出"""
        ts = datetime.now().strftime("%H:%M:%S")
        print(f"[{ts}] {message}")

    def run(self):
        """启动控制器"""
        self.print_banner()

        # 启动键盘/鼠标监听
        listener = self.start_listeners()

        # 在后台线程中连接 WebSocket
        ws_thread = threading.Thread(target=self.connect, daemon=True)
        ws_thread.start()

        # 主线程等待退出
        try:
            while self.running:
                time.sleep(0.1)
        except KeyboardInterrupt:
            self.log("\n收到 Ctrl+C，正在退出...")

        self.running = False
        if self.ws:
            self.ws.close()
        self.log("已退出 ✓")

    def print_banner(self):
        """打印启动横幅"""
        print()
        print("=" * 50)
        print("  ⚡ QuaKeHelper PC Controller v1.0")
        print("=" * 50)
        print(f"  目标设备: {self.host}:{self.port}")
        print(f"  快捷键绑定:")
        for action, bind in self.keybinds.items():
            print(f"    {bind['description']:20s} → {action}")
        print(f"  按 ESC 退出")
        print("=" * 50)
        print()


def interactive_rebind(controller):
    """交互式改绑快捷键"""
    print("\n=== 快捷键改绑 ===")
    print("当前绑定:")
    for i, (action, bind) in enumerate(controller.keybinds.items()):
        print(f"  {i+1}. {action}: {bind['description']}")

    print("\n选择要修改的绑定 (输入数字), 或 'q' 退出:")
    choice = input("> ").strip()

    if choice.lower() == 'q':
        return

    try:
        idx = int(choice) - 1
        actions = list(controller.keybinds.keys())
        if 0 <= idx < len(actions):
            action = actions[idx]
            print(f"\n修改 '{action}' 的绑定")
            print("绑定类型: 1=键盘组合  2=鼠标侧键")
            bind_type = input("> ").strip()

            if bind_type == "1":
                print("输入修饰键 (逗号分隔, 如 ctrl,shift):")
                mods = [m.strip().lower() for m in input("> ").split(",")]
                print("输入主键 (如 [ 或 ] 或 a):")
                key = input("> ").strip()
                desc = "+".join([m.capitalize() for m in mods]) + "+" + key

                controller.keybinds[action] = {
                    "type": "keyboard",
                    "modifiers": mods,
                    "key": key,
                    "description": desc
                }
                print(f"✓ 已绑定: {desc} → {action}")

            elif bind_type == "2":
                print("选择鼠标按键: 1=侧键1(后退)  2=侧键2(前进)")
                btn = input("> ").strip()
                btn_name = "xbutton1" if btn == "1" else "xbutton2"
                desc = "Mouse " + ("Back" if btn == "1" else "Forward")

                controller.keybinds[action] = {
                    "type": "mouse",
                    "button": btn_name,
                    "description": desc
                }
                print(f"✓ 已绑定: {desc} → {action}")

            controller.save_keybinds()
            controller._parse_mouse_binds()

    except (ValueError, IndexError):
        print("无效输入")


def main():
    parser = argparse.ArgumentParser(
        description="QuaKeHelper PC Controller - 通过快捷键远程控制 Android 手势",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
示例:
    python controller.py --host 192.168.1.100
    python controller.py --host 192.168.1.100 --port 8765
    python controller.py --host 192.168.1.100 --rebind
        """
    )

    parser.add_argument("--host", required=True, help="Android 设备 IP 地址")
    parser.add_argument("--port", type=int, default=8765, help="WebSocket 端口 (默认: 8765)")
    parser.add_argument("--rebind", action="store_true", help="进入改绑模式")
    parser.add_argument("--config", default=None, help="快捷键配置文件路径")

    args = parser.parse_args()

    controller = QuaKeController(args.host, args.port, args.config)

    if args.rebind:
        interactive_rebind(controller)
        print("\n是否继续运行? (y/n)")
        if input("> ").strip().lower() != 'y':
            return

    controller.run()


if __name__ == "__main__":
    main()
