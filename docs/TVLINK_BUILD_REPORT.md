# TVLink（智能电视全能调试助手）· 构建报告

- 构建时间：2026-12-06 19:31（Asia/Shanghai）
- 产物：`/srv/dsh/workspace/output/TvLink-1.0.0-debug.apk`（源 `tvlink/app/build/outputs/apk/debug/app-debug.apk`）
- 大小：19,740,700 字节（约 18.8 MiB，内含 2.0 MB 的输入法桥 APK 资产）
- SHA-256：`66e3c543520c569e165ddd2106143d34f0d79baccf01a2ddf131312edf1a5e6b`
- 包名 / 版本：`com.tvlink` / `1.0.0`（versionCode 1），debug 签名（jarsigner verify 通过）
- minSdk 23 / targetSdk 34 / compileSdk 34；JVM 17；Kotlin 2.0.20；Compose BOM 2024.09.02（ui 1.7.2 / material3 1.3.0）；AGP 8.5.2 + Gradle 8.7（`--no-daemon`）
- 工具链：`/srv/dsh/workspace/.toolchains/{java,android-sdk}`，`GRADLE_USER_HOME=/srv/dsh/workspace/.gradle-home`
- 模块：`:app`（主应用）+ `:input-bridge`（`com.tvlink.bridge` 输入法桥，产物以 `assets/tvlink-ime.apk` 内嵌，运行时 `pm install -r -d` 部署到电视）
- 权限：INTERNET / ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE / READ_MEDIA_* / READ_EXTERNAL_STORAGE(maxSdk 32)；USB host feature + `queries` com.tencent.mm、com.tvlink.bridge
- 构建环境无真机/电视/手机 adb，**全部运行时假设未实测**，见下。

## 功能面（四屏 + 双皮肤）

1. **设备连接**（ConnectScreen）：局域网 5555 并发扫描（512 主机）、SSDP/mDNS 品牌提示、USB OTG ADB（权限弹窗 receiver，SDK≥33 RECEIVER_EXPORTED）、mDNS/手动 IP；品牌 ADB 调试指南 9 品牌（assets/brand_knowledge.json，可搜索）。
2. **全能遥控**（RemoteScreen）：keyevent 方向盘（POWER/MUTE/HOME/MENU/BACK/VOL/HDMI/DPAD）+ 触控板；中文输入走 Base64 → `am broadcast` → 桥 IME `commitText`。
3. **应用推送**（AppsScreen）：电视应用列表（`pm list packages -f` + `dumpsys package` 解析系统/用户判定）、静默推送安装（SYNC push → `/data/local/tmp/` → `pm install -r -d` → 清理）、卸载/强停/清数据；微信 APK 模块：ON_RESUME 静默重扫、5 分钟内新包高亮卡「发现刚保存的安装包，点击立即安装到电视」、`SEND`/`VIEW` intent 导入、`.apk.1`→`.apk` 还原、MediaStore + Downloads/WeiXin + root 深扫（`/storage/emulated/0/Android/data/com.tencent.mm/MicroMsg` 近 3 天）+ SAF 兜底。
4. **局域网共享**（ShareScreen）：Mode A NanoHTTPD 8080 + QR（免 Root 默认）；Mode B 手写 JVM SMB 双协议（4445）+ root `iptables -t nat -A PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports 4445`（无 Root 置灰）；兼容老款电视「媒体中心-添加共享设备」文案。
- 皮肤引擎：Neumorphism / Liquid Glass（API 31+ `RenderEffect` BlurEffect，≤30 降级不透明渐变），明暗 × 双皮肤持久化于 SharedPreferences `tvlink`。
- Root：`su -c id` 探测缓存于 RootManager；无 Root 全功能降级可用。

## 未实测假设（无真机验证清单）

1. **ADB wire protocol**：24 字节 LE 头、magic1 `0x4c444f53` 宽松校验、magic2 = cmd^0xFFFFFFFF、CRC32、OPEN/WRTE/CLSE 的 peerId/ourId 流配对、AUTH(1/2/3) token 交换；RSA 签名 SHA1withRSA 失败回退 SHA256withRSA 的对端 hedge。均按 AOSP 协议文档实现，未在真电视上跑通一次完整 CNXN→AUTH→OPEN→SYNC。
2. **push 安装链路**：SEND\0path\0mode(u32 BE)→DATA→DONE→QUIT 裸 WRTE 流 + `pm install -r -d` + `/data/local/tmp/` 清理；假设老盒子 `/data/local/tmp` 可写且 pm 支持 -r -d（API 23 起支持）。
3. **手写 SMB 服务器**：SMB1 32 字节头 + AndX 偏移（NEG/SESS/TCON/NT_CREATE/NT_TRANSACT/READ_ANDX 的 skipFrom 启发式）、SMB2 32 字节头 + NT_CREATE/QUERY_DIR 的 NextEntryOffset 修补、FILETIME = (epochMs + 11_644_473_600_000)×10_000。未对 Windows/Samba/长虹海信老电视媒体中心实测过目录列举与下载。
4. **Mode B 转发**：假设 su 可用且内核有 iptables nat 表；`ensureDnat445/removeDnat445` 幂等性未验。
5. **dumpsys 解析**：`Package [x]` 行（trimStart 后锚定）+ `versionName=`/`codePath=` 缩进行；假设 Android 5–14 格式稳定。
6. **IME 桥**：`pm install -r -d` 桥 APK + `ime enable/ime set com.tvlink.bridge/.TvlinkIme` + 保存 `default_input_method`；假设 shell 允许改默认输入法、桥进程存活时 `commitText` 生效（否则退化为 broadcast-only）。
7. **扫描**：SSDP `ssdp:all` 239.255.255.250:1900 与 5555 并发探测；假设电视 LAN 组播不被 AP 隔离丢弃（老盒子常见）。
8. **USB OTG**：interface class 0xFF / subclass 0x42 + bulk IN/OUT 端点配对；假设盒子 adb 接口符合该 class（个别机型非标准）。
9. **Liquid Glass**：API 31+ BlurEffect 半径 55px + 0.65 alpha 的视觉等效性；≤30 降级路径未截图对比。
10. **NanoHTTPD 8080**：电视浏览器直链下载 APK 的 MIME/Range 行为未实测（NanoHTTPD 默认实现）。

## 真机验收（2026-12-06 19:37–19:42，Xiaomi 2304FPN6DC / Android 16 / SDK 36）

设备经飞牛 NAS 无线 adb（`192.168.9.11:42009`，NAS adb server 陈旧需先 kill-server）；
截图链路 `screencap → pull → scp`（exec-out 在慢链路会截断）。已验证：

1. `install -r` + `am start` 成功，`topResumedActivity=com.tvlink/.MainActivity`，logcat 无 FATAL。
2. 设备连接页：Liquid Glass 浅色（orb 背景）、Neumorphic 浅色/深色、Liquid Glass 深色四种皮肤×明暗组合渲染正常；本机 IP 探测显示 192.168.9.11；「免 Root 模式」徽章（该手机未 root → 走无 Root 降级分支）。
3. 全能遥控页：方向盘（D-pad + OK 环）与触控板两个分段都渲染；快捷 chips（192.168.10.137 / 当贝市场 / CCTV1）与「连接电视后可输中文」徽章可见。
4. 应用推送页：微信导入卡（导入指引按钮）、手机自动扫描/电视已装应用双分段、空态文案逐字匹配原型。
5. 主题开关实测：palette 切皮肤、太阳↔月亮图标切换深色、持久化生效；底部四 Tab 用 `adb input tap` 切换全部响应；输入框聚焦拉起 IME。
6. 局域网共享页已编译渲染（ShareScreenKt 运行时 compile 日志）。

未在本机复现（环境所限，仍属假设）：扫描结果行（该 LAN 无开 5555 的电视）、连接 toast、
电视应用列表、SMB/HTTP 共享地址与二维码展示、USB OTG 与 root 分支（手机无 root）。
截图存证：`output/tvlink-connect.png`（glass 浅色）、`tl-s1.png`（neumorphic 浅色）、`t1.png`（应用推送）、
`p1.png`（neumorphic 深色）、`q1.png`（glass 深色遥控）。

## 复现构建

```bash
cd /srv/dsh/workspace/tvlink
ANDROID_HOME=/srv/dsh/workspace/.toolchains/android-sdk ./gradlew --no-daemon assembleDebug
```

安装到手机/电视：`adb install -r -d TvLink-1.0.0-debug.apk`（debug 包允许降级覆盖）。