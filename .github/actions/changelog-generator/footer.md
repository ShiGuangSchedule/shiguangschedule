---

## 安装包选择指引

请根据你的操作系统与 CPU 架构选择对应的安装包。

> **正式稳定版**：桌面端现已发布正式稳定版本。安装前请先卸载此前安装的所有实验版本，避免文件残留或配置冲突。

按系统选择对应分组，再在分组内按 CPU 架构选择文件。架构别名对照：`x64` = `amd64` = `x86_64`；`arm64` = `aarch64`。

### 桌面端

**Windows**

| 架构（别名） | 安装包 | 说明 |
|------|------|------|
| x64（amd64 / x86_64） | `shiguangschedule-v*-win-x64-nsis.exe` | 安装向导，推荐 |
| x64（amd64 / x86_64） | `shiguangschedule-v*-win-x64-portable.exe` | 免安装便携版 |
| arm64（aarch64） | `shiguangschedule-v*-win-arm64-nsis.exe` | 安装向导，推荐 |
| arm64（aarch64） | `shiguangschedule-v*-win-arm64-portable.exe` | 免安装便携版 |

**macOS**

| 架构（别名） | 安装包 | 说明 |
|------|------|------|
| arm64（aarch64） | `shiguangschedule-v*-macos-arm64.dmg` | Apple Silicon（M 系列），拖入"应用程序"即可 |

**Linux**

| 架构（别名） | 安装包 | 说明 |
|------|------|------|
| x64（amd64 / x86_64） | `shiguangschedule-v*-linux-amd64.deb` | Debian/Ubuntu 系 |
| x64（amd64 / x86_64） | `shiguangschedule-v*-linux-x86_64.rpm` | Fedora/RHEL 系 |
| x64（amd64 / x86_64） | `shiguangschedule-v*-linux-x86_64.AppImage` | 通用版，免安装 |
| arm64（aarch64） | `shiguangschedule-v*-linux-arm64.deb` | Debian/Ubuntu 系 |
| arm64（aarch64） | `shiguangschedule-v*-linux-aarch64.rpm` | Fedora/RHEL 系 |
| arm64（aarch64） | `shiguangschedule-v*-linux-arm64.AppImage` | 通用版，免安装 |

> 不确定架构？Windows 在「设置 → 系统 → 关于」查看；macOS 均为 arm64（M 系列芯片）。

### Android

| 架构 | 文件 | 适用设备 |
|------|------|---------|
| arm64-v8a | `shiguangschedule-v*-arm64-v8a-release.apk` | 绝大多数现代手机（推荐） |
| armeabi-v7a | `shiguangschedule-v*-armeabi-v7a-release.apk` | 老旧 32 位设备 |
| x86_64 | `shiguangschedule-v*-x86_64-release.apk` | 模拟器 / x86 平板 |

> 不确定选哪个？优先尝试 `arm64-v8a` 版本。
