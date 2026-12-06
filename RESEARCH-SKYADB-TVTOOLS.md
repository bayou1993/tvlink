# TVLink 参照研究：skyadb（kadb）+ TV-Tools 四链路逆向

> 范围：ADB 连接过程 / 截屏 / 镜像 / TV 状态查询。
> 源码：`/tmp/skyadb-src`（skyadb app + fastboot；adb 引擎 = **kadb** 库 `/tmp/kadb-src`）、`/tmp/tvtools-src`（TV-Tools，wire 库 = **libadb-android** `/tmp/libadb-src`，自研会话层 + 自研 H264 镜像 + 电视端 inputserver）。
> 方法：comprehensive-reverse-engineering 五阶段（侦察 → 静态还原 → 跨层协议 → 动态探针 → 结构化报告）。行号均对两棵源码树核对过。

## 0. 目标画像

| 项目 | 形态 | adb wire 引擎 | 会话/恢复层 | 镜像 | 截屏 |
|---|---|---|---|---|---|
| skyadb | Android APK | **kadb 2.1.5**（commonMain：CNXN/AUTH/STLS/sync v1+v2） | AdbRepository + KadbManager（惰性重连，无自动重连） | scrcpy 5.0.1 server（asset 内置 jar，每次重推） | screencap→pull→rm |
| TV-Tools | Android APK | **libadb-android 3.1.1**（JitPack；24B 头 + CNXN/AUTH/OPEN/WRTE/STLS） | AdbClient + ConnectionRecovery/RetryPolicy/Liveness（5s 平铺退避、心跳、WoL） | **TV 自带 `screenrecord --output-format=h264`**（零电视端依赖） | screencap→pull→rm + ScreenshotStore 画廊 |
| TVLink | Android APK | 自研 AdbSession/AdbTransport/AdbProtocol | MirrorController + ScrcpySession | scrcpy 5.0.1 server（同 skyadb 路线） | overlay 截图 |

三者同构：**不依赖手机系统 adb server**，手机自己开 TCP 连电视 5555、自己跑 wire 协议。

## 1. ADB 连接过程

### 1.1 skyadb 路径（kadb）

```
DeviceDiscoveryViewModel.startDiscovery()            app/ui/discovery/DeviceDiscoveryViewModel.kt:82
 ├─ AndroidAdbMdnsDiscovery（NsdManager）            kadb-mdns/androidMain/KadbMdnsAndroid.kt:55
 │   服务名 _adb._tcp / _adb-tls-connect._tcp / _adb-tls-pairing._tcp（MdnsServiceType.kt:3-7）
 └─ LanAdbScanner.scan（48 并发 × 600ms，端口 5555+自定义）  discovery/LanAdbScanner.kt:15-53
     └─ AdbProtocolProbe.probe：裸 socket 发 CNXN 探活   discovery/AdbProtocolProbe.kt:30-47
AdbRepository.connect → KadbManager.connect（10s/30s 超时）  app/adb/KadbManager.kt:69-87
 └─ Kadb.create → probeConnection（echo kadb_ready 验活）    :157-178
 └─ 惰性首用：AdbConnection.connect(host, port, hostKeySet)   kadb/core/AdbConnection.kt:96
     ├─ writer.writeConnect：CNXN arg0=0x01000001, arg1=1MiB, banner="host::features=csv"
     │      AdbWriter.kt:40-49；AdbProtocol.kt:60（CONNECT_MAXDATA）、:86-96（connectPayload）
     ├─ 状态机 while(true)                           AdbConnection.kt:130-181
     │   CMD_STLS → writeStls(A_STLS_VERSION) → trust-all TLS → 重建 reader/writer → 重读
     │   CMD_AUTH(TOKEN) → 有密钥先 SIGNATURE（轮换 keyPairs, authKeyIndex++）
     │                  → 密钥用尽发 RSA_PUBLIC；**无重试上限**，循环到 CNXN/CLSE
     │   CMD_CNXN → break；握手期 CLSE/OKAY/WRTE 残包 ≤64 丢弃续读（:169-177）
     └─ 协商：features 交集、version=min(peer, A_VERSION)、maxdata=min(peerArg1, 1MiB)（:185-211）
```

**关键事实**
- **AUTH_RSAPUBLICKEY payload = base64(524B Android wire 结构) + " name\0"**（`AndroidPubkey.encodeWithName`，cert/AndroidPubkey.kt:92-99）＝ adbkey.pub 行格式。两个参照项目（kadb 与 libadb `AndroidPubkey.java:104-113`）**都是 base64 文本**，不是裸二进制 → adbd/`AdbDebuggingManager` 才能存进 `/data/misc/adb/adb_keys`。TVLink 旧版塞 524B 二进制 → manager 解成坏条目（logcat `Invalid base64 key @`）→ 每次弹窗。
- SIGNATURE = `RSA/ECB/NoPadding` + PKCS#1 v1.5 SHA-1 padding 块（AdbKeyPair.kt:27-32），等价 SHA1withRSA。
- 密钥持久化：`filesDir/adb_identity/adbkey.pem`（AdbIdentityManager.kt:10-16；RSA2048、自签 SHA256withRSA CN=Adb/O=Android/C=US、3650d、tmp+atomicMove 原子写，CertUtils.kt:205-225）。**一次授权后 adb_keys 记住公钥 → 后续 SIGNATURE 直通、无弹窗**。
- 配对（Android 11+）：TLS1.3 + SPAKE2 + HKDF-SHA256 + AES-128-GCM + 64B export key material（pair/PairingConnectionCtx.kt:36-89）。
- TLS：trust-all X509TrustManager（pair/SslUtils.kt:176-179），与 AOSP 一致。
- 重连：KadbManager **无自动重连**；Kadb.connection() 惰性检查 isOpen 坏则重连（generation 计数，openStream 不重放 OPEN，Kadb.kt:223-280）。
- CNXN banner：kadb = `host::features=<csv>`（无 NUL）；libadb = `"host::\0"`。MiTV 两者都吃。

### 1.2 TV-Tools 路径（libadb + 自研会话层）

```
TvToolsApp.onCreate → AppServices.init（服务定位器）      AppServices.kt:44-61
DeviceViewModel.init → AdbClient.connect/connectKnown + startInputServer 预热   DeviceViewModel.kt:37-64
AdbClient.establish                                       adb/AdbClient.kt:165-245
 ├─ probe(host,port) TCP 可达检查                          :248-257
 ├─ TvAdbConnectionManager.createConnection                adb/TvAdbConnectionManager.kt:29-34
 │    libadb Builder：setPrivateKey/setCertificate + **setDeviceName("TV_Tools_<model>")**
 │    ← 这就是电视 adb_keys 里 `TV_Tools_*` 条目的来源
 ├─ candidate.connect(5s|12s, throwOnUnauthorised)         :191-199
 └─ Session(transport, liveness, screenSize)               :200-245
```

- **maxPayload 按 API 分档**：V1(API<24)=4KiB / V2(API24-27)=256KiB / V3(API≥28)=1MiB（libadb AdbProtocol.java），`getMaxData()` 直接用作上传分块（AdbClient.kt:902/1014）→ 与 kadb 1MiB、TVLink 新 CONNECT_MAXDATA 同向。
- AUTH 顺序：客户端先回 SIGNATURE 再回 RSAPUBLICKEY（base64+name，同上）；配对走 PairingConnectionCtx（TLS+SHA-256 PAUTH）。
- 密钥库：`filesDir/adbkeys/adb_key.pk8`（AtomicFile）+ **AES-256-GCM 信封加密**（包装密钥在 AndroidKeyStore，alias `tvtools_adb_identity_aes_v1`，AdbKeyStore.kt:254-262）——比 skyadb 的明文 pem 多一层加密，值得抄。
- **恢复层（TVLink 最缺的一块）**：
  - 退避 = 平铺 5s（ConnectionRetryPolicy.kt:4），无指数；
  - 连续 2 次 pairing 拒绝 → AUTHORIZATION_REQUIRED 挂起（:7, :20-24）；
  - 心跳 = `exec("printf tvtools-heartbeat", 4s)` 嵌 5s watchdog，**2 次未回 → 断会话**（AdbSessionLiveness.kt:20-26 + AdbClient.ping :433-455）；传输租约 `withTransferSession` 防慢上传被杀（:346-357）；
  - 网络变化 → dropUnhealthyConnection 保路由快照；WoL 魔法包兜底唤醒（ConnectionRecovery.kt:149-158, Wol.kt:17-30）；
  - 发现 = mDNS 三服务 + 254 host 子网扫描（4 并发 × 250ms）+ 上次设备持久化（DeviceDiscovery.kt:105-260）。
- sync 客户端 AdbSync.kt：v1 小端帧 `[id:4][len:4][payload]`，SYNC_DATA_MAX=64KiB（:221），WRTE 切块走 libadb `AdbStream.openOutputStream()`（按 maxData 切，AdbStream.java:200-240）。

## 2. 截屏

**两个参照项目同一条路径**（TVLink 现状一致）：

```
skyadb:  ScreenshotViewModel.capture → KadbManager.captureScreenshot      app/ui/screenshot/ScreenshotViewModel.kt:36-64 / KadbManager.kt:707-732
TV-Tools: ToolsViewModel.takeScreenshot → AdbClient.screencap              app/ui/tools/ToolsViewModel.kt:154-180 / AdbClient.kt:1223-1234
   共同三步：shell("screencap -p <remote>")  → sync pull 到本地 → shell("rm")
```

- 不用 exec-out/stdout 流（规避 UTF-8 往返损坏与截断；PigeonBox 笔记里 300ms WG 链路截断教训同源）。
- skyadb：`/sdcard/Download/adb-manager-screenshot-<ts>.png` → cacheDir/screenshots → SAF saveToUri。
- TV-Tools：`/data/local/tmp/tvtools_screen.png` → `filesDir/screenshots/<safeDeviceName>/shot_<millis>.png`，**按设备分目录 + prune(默认 25) + Gallery 页 + Home 缩略图 tvthumbs/<hostHash>.png**（ScreenshotStore.kt:32-89）；另有 TvPalette 48×27 HSV 取主题色、WorkManager 每日自动截图入 MediaStore、镜像慢速回退的 ~650ms screencap 循环。
- 结论：TVLink overlay 截图保持 pull 方案即可；**值得抄的是按设备分目录 + prune + 画廊**（TV-Tools ScreenshotStore 模式）。

## 3. 镜像（两种哲学）

### 3.1 skyadb = scrcpy server 路线（TVLink 现选路线）

```
MirrorScreen(TextureView) → MirrorViewModel.start(qualityPreset)          app/ui/mirror/MirrorScreen.kt:103-142 / MirrorViewModel.kt:70-138
 └─ ScrcpyRepository.start → ScrcpySession.start                          app/scrcpy/ScrcpySession.kt:118-196
     ├─ ScrcpyServerManager.pushServer：asset jar 733,930B **每次启动重推** /data/local/tmp/skyadb-scrcpy-server-v5.0.1.jar (mode 420)   :10-19
     ├─ 启动命令：CLASSPATH=<jar> app_process / com.genymobile.scrcpy.Server 5.0.1 scid=<hex8> log_level=info
     │     video=true audio=<sdk≥30> audio_codec=aac control=true tunnel_forward=true max_size/max_fps/video_bit_rate
     │     server 日志走 shell:<cmd> 2>&1 → 120 行环形缓冲 → 300 字符诊断建议    ScrcpyServerManager.kt:21-44 / ScrcpyRepository.kt:198-221
     ├─ 三路流：localabstract:scrcpy_<hex8> ×3（video 首读 1B dummy / audio / control）  80 次 ×100ms 重试  ScrcpySession.kt:202-229
     ├─ 握手：跳 64B 设备名 → videoStream.readInt() = codecId                    :231-233 / :167
     ├─ 解码：session 包头第 4-12 字节 = [width i32][height i32]；尺寸变 → release + awaitingKeyFrame + resetVideo(type 17)；
     │     surfaceEpoch 防旧 codec 异步报错污染新会话；MediaCodec 异步 Callback pump（HandlerThread "skyadb-codec"
     │     THREAD_PRIORITY_DISPLAY、KEY_LOW_LATENCY(API≥R)、≤1 pending 背压）      ScrcpyVideoDecoder.kt:34-157 / MediaCodecPump.kt:14-172
     └─ 控制帧：keyEvent 14B BE / touch 32B BE / clipboard ≤240KB / backOrScreenOn 2B / resetVideo 1B   ScrcpyProtocol.kt:9-94
         触控 MOVE **按 pointerId 批处理**（linkedMapOf 取最新帧合并发送）          MirrorViewModel.kt:187-223
         坐标映射 = fit-contain 视口反算 remote=(x−left)/width×videoWidth + clamp   MirrorCoordinateMapper.kt:12-68
```
- 画质三预设：Smooth 1024/30/2M、Balanced 1280/30/4M（默认）、High 1920/60/8M（MirrorQualityPreset.kt:6-27）。
- 音频门控 = 设备 SDK≥30；codecId 0/1 哨兵 + raw PCM 直写 AudioTrack（ScrcpyAudioDecoder.kt:18-148）。
- 文本输入 = SetClipboard(paste=true)。

### 3.2 TV-Tools = screenrecord 路线（零电视端安装）

```
MirrorViewModel.start → fetchScreenSize（wm size，兜底 1920×1080）        app/ui/mirror/MirrorViewModel.kt:76-124
 ├─ 快：MirrorStream.run：exec("screenrecord --output-format=h264 --size WxH --bit-rate B --time-limit 180 -")
 │     exec 失败回退 shell:；H264NalReader 扫 00 00 01 起始码、SPS/PPS/IDR → csd-0/1 → MediaCodec → Surface
 │     --time-limit 180 → 3 分钟循环重启；预设 640×360@800k / 854×480@1.2M / 1280×720@2M   H264Mirror.kt:30-125, 231-278
 └─ 慢（回退）：screencap 循环 ~650ms → BitmapFactory → onFrame                MirrorViewModel.kt:199-247
触摸 = inputTap/inputSwipe（相对坐标 × tvWidth/tvHeight）；按键 = inputserver 或 input shell
```

- **inputserver**（TV-Tools 独有）：assets 里 2,314B jar，`CLASSPATH=/data/local/tmp/tvtools-input.jar app_process / com.tvtools.app.input.InputServer`，shell 用户、不装 APK、不开端口、流关即死；stdin 行协议（keycode → DOWN+UP，反射 `InputManager.injectInputEvent(ev, 0)`），启动打印 `TVT_READY`、`QUIT` 退出；动机 = 老盒子 `input keyevent` 每键 spawn ART 进程 150-400ms，常驻注入器几 ms；起不来静默回退 input shell（AdbClient.kt:614-708, 1098-1117）。
- fast input 通道：保活一条 `shell:` 流 + `printf __TVT_DONE__` 标记计数 + 重复键抑制（同键 0-320ms 且 pending≥2 丢弃）（AdbClient.kt:485-570, 710-733）。

### 3.3 结论

- TVLink 的 scrcpy server 路线 = skyadb 路线，**控制协议完整（32B touch 帧、批处理 MOVE、resetVideo、音频）**，优于 screenrecord 路线（后者触摸只能走 input shell、无 control 通道）。保持。
- 可抄：① server 日志环形缓冲 + 诊断建议（排障体验）；② surfaceEpoch/awaitingKeyFrame 守卫（镜像重启/旋转防脏帧）；③ MOVE 批处理；④ 若未来要「零电视端依赖」低配模式，screenrecord+H264NalReader 是现成备胎。
- TV-Tools 的 inputserver 思路对 TVLink 价值低（TVLink 触摸/按键都走 scrcpy control 通道，已是常驻注入），但**老盒子按键延迟**场景可作可选增强。

## 4. TV 状态查询

| | skyadb | TV-Tools |
|---|---|---|
| 命令 | `getprop` 全量 + `wm size` + `dumpsys battery` 三条 shell | **单条 exec STATS_COMMAND**：getprop×4 + /proc/meminfo + df -k + /proc/stat×2(隔 0.2s 算 CPU%) + /proc/net/dev + /proc/uptime，标记 `__PROPS__/__MEM__/__DF__/__CPU1__/__CPU2__/__NET__/__UP__` 分段解析 |
| 字段 | DeviceInfo 11 字段（brand/model/sdk/abi/buildId/securityPatch/分辨率/电量…），**无温度无内存** | DeviceStats：model/brand/release/abi + RAM(MemTotal/MemAvailable) + 存储(df) + CPU%(两次采样差) + 网络 rx/tx + uptime；**无电量无温度**（文案残留） |
| 刷新 | 手动按钮 + 连接成功自动 + fastboot 后；**无轮询** | Info 页可见时 **3s 轮询**（collectLatest + ProcessLifecycleOwner≥STARTED）；传输活跃时暂停采样保旧快照 |
| 附加 | — | 质量分 = 0.45×TCP 延迟(3 次 min) + 0.35×ADB 握手 + 0.20×手机 WiFi RSSI（ConnectionQualityCard.kt:128-171）；会话心跳 printf 4s/5s watchdog |

- TV-Tools 的「单 exec 多标记分段」是**省往返**的好模式（电视 Wi-Fi 往返贵）；CPU% 需两次 /proc/stat 采样差。
- TVLink 设备卡可取用：① 单 exec 聚合命令；② 可见性门控 3s 轮询；③ 质量分三因子。

## 5. 对照 TVLink：修正与取用

### 已落地（本轮代码）

| 项 | TVLink 旧值 | 参照值 | 状态 |
|---|---|---|---|
| AUTH_RSAPUBLICKEY payload | 524B 二进制 wire | base64(wire)+" name\0"（kadb AndroidPubkey.kt:92-99 = libadb AndroidPubkey.java:104-113） | ✅ AdbKeys.adbPublicKeyAuthPayload |
| CNXN arg0 版本 | 0 | 0x01000001 skip-checksum（kadb AdbProtocol.kt:50） | ✅ 疑似 push 截断真凶：daemon 按版本 0 校验 checksum，丢 sum=0 的 WRTE |
| CNXN arg1 maxdata | 4096 | 1MiB（kadb CONNECT_MAXDATA:60；libadb V3=1MiB API≥28） | ✅ CONNECT_MAXDATA |
| CNXN banner | `host::tvlink` + 版本前缀字节 | `host::features=csv`（kadb）/ `host::\0`（libadb） | ✅ features csv |
| 入站帧 guard | MAX_PAYLOAD*8=32KiB（截 64KiB DATA） | kadb/libadb SYNC_DATA_MAX=64KiB、inbound=协商 maxdata | ✅ CONNECT_MAXDATA(1MiB) |
| sync DATA 帧 | 4096+8 | 参照均 64KiB；TVLink 保守 4096 亦合法 | 待实测 md5 |
| WRTE 方向 arg0=localId | ✅ 已修 | libadb generateWrite(mLocalId, mRemoteId) | ✅ |
| 密钥持久化 | filesDir/adb/adbkey(.pub) | skyadb pem / TV-Tools pk8+GCM 信封 | ✅ 同构（信封加密可抄） |
| trust-all TLS | ✅ | ✅（SslUtils.kt:176-179） | ✅ |

### 待取用清单（按价值排序）

1. **TV-Tools 恢复层**：平铺 5s 退避 + 2 次拒绝挂起 + 心跳 missed≥2 断会话 + 网络代际守卫 + WoL —— TVLink 现在靠手动重连，这块最缺。
2. **TV-Tools 单 exec 聚合状态命令** + 可见性门控轮询 + 质量分三因子。
3. **skyadb scrcpy 诊断链**：server 日志 120 行环形缓冲 → 300 字符建议（`mirror retry#`/`mirror start err=` 日志的成品版）。
4. **surfaceEpoch/awaitingKeyFrame + resetVideo** 守卫（镜像 surface 变化/重启防脏帧）。
5. **MOVE 按 pointerId 批处理**（触控顺滑度）。
6. **按设备分目录截图库 + prune + 画廊**（TV-Tools ScreenshotStore）。
7. inputserver 常驻按键注入（低配/老盒子备胎；TVLink control 通道已覆盖）。

## 6. 动态验证探针（手机醒后）

1. `install -r` → 连接 → 电视弹窗点一次允许 → **杀进程重开** → 期望无直接弹窗（SIGNATURE 直通）⇒ adb_keys 存住。
2. 电视 `dumpsys adb` 看 `adb_keys` 出现 ` TVLink` 条目（对照现有 `TV_Tools_25019PNF3C`、`TV_Tools_2304FPN6DC`、`root@…`、`test@bayou`）。
3. push 后 `md5sum /data/local/tmp/tvlink-scrcpy-server-*.jar` 应 = assets md5 `55a1ef0a811f1cb0d417084b70e0a630`（验 CNXN 版本修正是否治好截断）。
4. logcat 看 `hs msg cmd=` 序列（CNXN→AUTH TOKEN×n→CNXN）与 `push stat got=` 全量。

### 6.1 NAS 侧协议级验证（2026-12-07 凌晨～早晨，手机休眠期）

用 python 最小客户端直连电视 5555 复跑协议，结论：

- **校验和偏移实锤**：旧脚本把 `sum(payload)` 写进 h[12:16]（那是 len 字段）→ adbd 按巨大 payload 等数据 → 静默。改写到 **h[16:20]** 后，三种 CNXN arg0（0x01000001 / 0x01000000 / 0）都能收到 AUTH TOKEN 首包（`/tmp/sweep2.py`、`/tmp/sweep3.py` 验证，头字节与参照逐字节相同）。
- **MiTV 的 auth 怪癖**（对照 kadb/libadb 假设）：
  - TOKEN 连发时，openssl `dgst -sha1/-sha256 -sign` 的 SIGNATURE **一律被退**（daemon 继续发 TOKEN，≥6 轮），即使签名密钥（`test@bayou`）在 `user_keys` 里；
  - RSA_PUBLIC 带**匹配名**（test@bayou）→ 静默；带**新名**（cnxntest/pytest）→ `adbd: prompting user to authorize key` + `adbd_auth: sending prompt with id N`；
  - 但 **`prompt currently pending, skipping`**：凌晨手机会话留下的 pending prompt 卡死 adbd 内部状态，新 prompt 全被吞；宿主 Activity `com.android.systemui/.usb.UsbDebuggingActivity` 处于 `mAppStopped=true / mVisible=false`（窗口在、没画），坐标 tap 落空；
  - 解锁手段全试遍：Activity 不 exported（`am start` SecurityException）、无 su、`adb root` 被拒（production build）、`ctl.restart adbd` 被拒、force-stop systemui 不清 pending ⇒ **只能 reboot**。
  - `ro.adb.secure=0` 但仍走 prompt ⇒ MiTV 对未知 **name** 一律弹窗，与 secure 无关。
- **对 TVLink 的含义**：这正是 §5 待取用清单第 1 条（TV-Tools 恢复层）要治的病——「弹窗 pending 但没画出来」靠重连/重发 prompt 自愈；恢复层应加一条：AUTH 后 N 秒无 CNXN 且日志见 `prompt pending` ⇒ 主动断开重连触发新 transport。
- **reboot 后 5555 迟迟不起**（≥13min，全端口扫描电视活着：6087/6088/8099/8790/8899/9093/9095/47000/49152 开，但无 adbd 监听、无 TLS adb 口）⇒ MiTV 无线调试 tcp **不随 boot 自启**（或 boot 极慢），监视器挂后台等口。push md5 矩阵（4 组：version×WRTE checksum）因此仍待机。

## 7. TV-Tools 独有设计（备查）

- **Rooms**：房间预设（客厅/卧室/…）+ GroupRemote 向房间每台 TV 广播按键（间隔 160ms 串行）；DataStore 存 `host=room`。
- **HotspotGuide / QrHandoff**：无路由器分步引导；`tvtools://tv?host=..&port=..` 手机间 QR 移交设备档案。
- **TvTweaks**：私有 DNS→AdGuard（settings put global private_dns_specifier）、动画 scale 0.5、`pm trim-caches 32G` 每日 Worker。
- **AdbFileTransfer**：CONFLATED 通道 + 空闲看门狗 60s + 3s 取消宽限；staging `.tvtools-<UUID>.part` → `printf READY` 握手 → 流式写（块=maxData）→ `stat -c %s` 校验 → `mv -f` → `printf SAVED` ack（120s）。
- **adbShellQuote 八进制转义**：规避 libadb 3.1.1 按 UTF-16 长度给 OPEN 缓冲 sizing 的坑。
- **安装预检**：`df -k /data/local/tmp /data/app /data` 取最小 Available；installTimeout = 60s + 1s/MB 封顶 300s；split APK 走 `pm install-multiple -r -g`。