# TVLink · 智能电视全能调试助手

面向老/新安卓电视与盒子的调试助手：手机通过局域网 ADB 连上电视后，可当全能遥控器、把微信保存的 APK 静默推装到电视、并在局域网共享文件（HTTP / SMB）。

- **包名**：`com.tvlink` · **minSdk 23 / targetSdk 34** · JVM 17
- **技术栈**：Kotlin 2.0.20 · Compose BOM 2024.09.02（Material3）· AGP 8.5.2 + Gradle 8.7
- **模块**：`:app`（主应用：设备连接 / 全能遥控 / 应用推送 / 局域网共享 四屏）+ `:input-bridge`（`com.tvlink.bridge` 输入法桥，内嵌为主应用 `assets/tvlink-ime.apk`，运行时 `pm install -r -d` 部署到电视，实现中文输入）
- **双皮肤**：Neumorphism / Liquid Glass（API 31+ `RenderEffect` 模糊，≤30 降级不透明渐变），明暗 × 双皮肤持久化
- **Root 可选**：`su -c id` 探测缓存于 RootManager；无 Root 走全功能降级分支
- **出处**：DSH 会话 `session-8eec4b82-d8e8-4f0d-9a50-36e48111773b`（2026-12-06）的产物公开快照；功能细节、10 条未实测假设与真机验收记录见 [docs/TVLINK_BUILD_REPORT.md](docs/TVLINK_BUILD_REPORT.md)

## 预览截图

| 设备连接 · Liquid Glass 浅色 | 设备连接 · Neumorphic 浅色 |
| :---: | :---: |
| ![tvlink-connect](screenshots/tvlink-connect.png) | ![tl-s1](screenshots/tl-s1.png) |

| 应用推送 | 设备连接 · Neumorphic 深色 | 全能遥控 · Liquid Glass 深色 |
| :---: | :---: | :---: |
| ![t1](screenshots/t1.png) | ![p1](screenshots/p1.png) | ![q1](screenshots/q1.png) |

## 构建

```bash
./gradlew --no-daemon assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk（约 19.9 MB，内含 2 MB 输入法桥资产）
```

原构建环境（其他机器按需改路径）：`ANDROID_HOME=/srv/dsh/workspace/.toolchains/android-sdk`、`GRADLE_USER_HOME=/srv/dsh/workspace/.gradle-home`、JVM 17。

安装：`adb install -r -d app-debug.apk`（debug 签名，允许降级覆盖安装并保留数据）。