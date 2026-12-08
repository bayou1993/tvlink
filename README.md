# TV Tools · TVLink 前端重打包 v2.2.8

手机当遥控器与调试台，控制安卓电视 / 盒子：局域网 ADB 连接、全能遥控、应用推送、文件互传、截图镜像、清理瘦身——不需要 root、不需要电脑。

- **包名**：`com.tvtools.app`（debug 签名）· **上游**：[Avithegod2010/TV-Tools](https://github.com/Avithegod2010/TV-Tools)（MIT）
- **语言**：简体中文全量翻译（54 文件 / 1020 键，仅保留中英两套 locale）
- **双皮肤**：液态玻璃（默认）/ 新拟态——顶栏调色板图标一键切换；明暗三档（浅 / 深 / 跟随系统）顶栏太阳图标切换
- **技术栈**：Kotlin + Jetpack Compose（Material3）· JVM 17

## 功能

| 模块 | 说明 |
| :--- | :--- |
| 设备连接 | 局域网 ADB（无线调试 / 配对码）、品牌知识库、自动重连 |
| 全能遥控 | D-pad / 触控 / 语音 / 快捷键，布局按电视分别保存 |
| 应用推送 | 手机 APK 静默推装到电视 |
| 传文件 | HTTP / SMB 局域网共享（手机 → 电视）、从电视浏览 `/sdcard` 取文件、二维码递送 |
| 镜像截图 | scrcpy 屏幕镜像、截屏分享、录屏 |
| 清理瘦身 | Debloat 清单（CleanYourTV）、存储分析、电视健康 |
| 备份 | 应用 APK + 数据打包导出，换机一键恢复 |

v2.2.7 / v2.2.8 精简：GitHub 更新页 / 公告页 / 支持页 / 公开日志弹层全部移除，应用内只保留设置里一条 **GitHub Releases** 浏览器入口（跳本页）；皮肤切换只留顶栏调色板。

## 预览

| 首页概览 | 工具 hub |
| :---: | :---: |
| ![home](docs/screenshots/01-home.png) | ![tools](docs/screenshots/02-tools.png) |

| 遥控 | 文件 |
| :---: | :---: |
| ![remote](docs/screenshots/03-remote.png) | ![files](docs/screenshots/05-files.png) |

## 构建

```bash
export JAVA_HOME=/srv/dsh/workspace/.toolchains/java
export ANDROID_HOME=/srv/dsh/workspace/.toolchains/android-sdk
./gradlew --no-daemon assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

安装：`adb install -r -g app-debug.apk`（debug 签名允许覆盖安装）。

## 下载与发布

- 安装包与发布说明：<https://github.com/bayou1993/tvlink/releases/>（应用内「设置 → GitHub Releases」跳的就是这页）
- 历史：TvLink v1.x（包名 `com.tvlink`，scrcpy 镜像路线先行版）保留在 tag `v1.1.0`–`v1.3.2`，构建报告见 [docs/tvlink-v1-build-report.md](docs/tvlink-v1-build-report.md)