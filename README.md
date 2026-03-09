# QuaKeHelper - 夸克智能眼镜提词器与PPT同步翻页助手

本项目专为**夸克智能眼镜（Quark Smart Glasses）**的提词器使用场景开发。它能够实现**提词器自动翻页**和**电脑端PPT同步翻页**，从而在演讲者演讲时提供极大的便利。系统支持外接或通过蓝牙连接的**远程鼠标信号输入设备**（如飞鼠、翻页笔、普通鼠标等），通过监听特定的信号（鼠标移动信号和音量加减信号），同时实现设备的无缝配合。

## 🌟 核心功能

1. **鼠标运动信号侦测**：
   辅助设备上的鼠标移动信号可以通过网络实时传输。
2. **音量键监听并转化PPT翻页**：
   利用 Android 无障碍服务（Accessibility Service），监听外接输入设备的**音量加 / 音量减**按键信号，将其发送到电脑端转化为 `Left` / `Right`（或自定义按解）来实现PPT向前或向后翻页。
3. **PC / 移动端 WebSocket 同步通信**：
   眼镜端（Android App）和电脑端（PC Controller）通过 WebSocket 协议实现低延迟的局域网全双工通信，稳定可靠。
4. **开机自启**：
   PC端提供 `auto_start.bat` 一键运行/开机自启支持。

---

## 🏗️ 项目结构

- [`android-app/`](./android-app/)
  眼镜端（移动端）应用程序代码。
  - 使用了无障碍服务（Accessibility Service）来拦截全局音量按键事件和鼠标事件（基于最新的应用修改）。
  - 内置 WebSocket Client 负责将捕获到的信号发给局域网内的 PC Controller 运行端。

- [`pc-controller/`](./pc-controller/)
  电脑端（接收端）应用程序代码。
  - Python 编写的 WebSocket 服务器 (`controller.py`)。
  - 接收眼镜端发来的控制信号，利用 `pyautogui` （或其他按键模拟库）实现系统全局热键模拟，控制提词器软件和 PPT （如按下键盘左右按键、翻页键等）。

- `test_stability.py` & `test_ws.html`
  用于连接稳定性和连通性的测试脚本和小程序。
  
- `auto_start.bat`
  Windows 下快速启动 PC Controller 服务的批处理脚本。

---

## 🚀 部署与使用说明

### 1. 电脑端 (PC Controller)
**环境依赖：**
- Python 3.8+
- 安装依赖库：
  ```bash
  cd pc-controller
  pip install -r requirements.txt # (如果有) 或者安装必要的依赖如 websockets, keyboard 或 pyautogui
  ```

**运行服务：**
双击根目录下的 `auto_start.bat` 即可启动服务，或者手动运行：
```bash
python pc-controller/controller.py
```
运行后，服务器将在局域网内的一个 IP 和指定端口上开启 WebSocket 监听，并在终端内打印该 IP 地址。

### 2. 眼镜端 (Android App)
**编译安装：**
- 使用 Android Studio 打开 `android-app` 目录进行编译，生成 APK 并安装到夸克智能眼镜中。
- 在眼镜的**“设置 -> 无障碍”**中，找到并开启 **“QuaKe Helper Accessibility Service”** 服务（或者对应名称的无障碍服务），以允许该 App 监听按键信号。

**配置连接：**
- 打开眼镜应用后，在界面输入 PC 端的局域网 IP 地址和端口进行 WebSocket 连接。
- 连接成功后，即可使用外接鼠标或遥控器控制翻页。

## 🤝 贡献说明

欢迎以 Issue 或 Pull Request 的方式提出修正意见与新特性。
