# HyperReplay · 即时重放

<p align="center">
  <img src="docs/images/icon.png" width="112" alt="HyperReplay icon" />
</p>

<p align="center">
  <b>把已经发生的精彩，留下来。</b><br/>
  面向小米澎湃 OS / HyperOS 的 Android 原生即时回放录屏应用。
</p>

<p align="center">
  <img alt="Android" src="https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white" />
  <img alt="HyperOS" src="https://img.shields.io/badge/HyperOS-1.0%2B-FF6900" />
  <img alt="Java" src="https://img.shields.io/badge/Java-8-007396?logo=java&logoColor=white" />
  <img alt="Version" src="https://img.shields.io/badge/version-1.0-34C759" />
</p>

HyperReplay 在后台持续把屏幕画面和音频编码进一个固定时长的循环缓冲区，但不生成临时视频文件。按下保存后，它会把“最近 N 秒”已经编码好的数据直接封装成 MP4 / MKV，实现真正的**事后回溯录制**。

> 应用显示名：**即时重放**  
> 包名：`com.hyperreplay`  
> 当前版本：`1.0`

<p align="center">
  <a href="https://github.com/Agoying/HyperReplay/releases/latest">
    <img alt="Download v1.0" src="https://img.shields.io/badge/Download-v1.0-34C759?style=for-the-badge" />
  </a>
</p>

---

## 截图

| 即时回放 | 触摸轨迹 | 录制文件 |
| :---: | :---: | :---: |
| <img src="docs/images/main.png" width="260" /> | <img src="docs/images/touch.png" width="260" /> | <img src="docs/images/files.png" width="260" /> |

---

## 核心能力

### 即时回放

- 默认缓存 **30 秒**，支持 **10 秒 ~ 10 分钟**
- 预设：`15s / 30s / 1min / 3min / 5min`，也可手动输入精确秒数
- 触发方式：
  - 应用内「保存回放」
  - 常驻通知「保存回放」
  - 桌面悬浮球轻点
  - 双击音量减（无障碍服务）
- 只缓存编码后的数据，不保存原始帧；过期数据自动覆盖
- 保存时先快照缓冲区，再由后台线程写入文件，避免阻塞采集

### 录制参数

| 项目 | 支持 |
| --- | --- |
| 分辨率 | 跟随系统 / 720P / 1080P / 2K / 4K / 自定义宽高 |
| 帧率 | 30 / 60 / 120 fps（按屏幕与编码器能力钳制） |
| 码率 | 预设 + 2–120 Mbps 手动调节，CBR / VBR |
| 编码 | H.264 / H.265（HEVC）/ AV1（设备支持时） |
| 音频 | 系统内录 / 麦克风 / 系统+麦克风混合，双路独立增益 |
| 音频参数 | 44.1 / 48 kHz，128 / 192 / 256 kbps |
| 封装 | MP4（默认）/ MKV |

四档画质：

| 档位 | 分辨率 | 帧率 | 默认码率 | 编码 |
| --- | --- | --- | --- | --- |
| 低 | 720P | 30 | 6 Mbps | H.264 |
| 中 | 1080P | 30 | 12 Mbps | H.265 |
| 高 | 1440P | 60 | 24 Mbps | H.265 |
| 原画 | 系统分辨率 | 60 | 50 Mbps | H.265 |

### 录音与触摸

- 系统内录基于 `AudioPlaybackCapture`；禁止被捕获的应用会静音，这是系统限制
- 麦克风与系统声可在 PCM 层混音，两路音量独立可调
- 应用内触摸点：按下跟手、拖拽保留轨迹、抬手按设定时长淡出
- 触摸点颜色、大小、轨迹停留时间可调
- **全局触摸点限制**：Android 14+ 的 `AccessibilityService.setMotionEventSources()` 会吞掉系统触摸事件，不能既全局读取又不影响操作。因此当前只保证应用内触摸点；桌面/其他应用需要系统“显示点按操作反馈”、root 或 Shizuku

### 文件与界面

- 按时间戳自动命名，默认保存到 `Movies/HyperReplay/`
- 应用内预览、分享、重命名、删除
- 支持 SAF 自定义保存目录
- MIUI X 风格四页：即时回放 / 基础设置 / 专业参数 / 录制文件
- 底部**悬浮式液态玻璃导航**：
  - `RenderNode` 录制页面内容
  - `RenderEffect` 实时高斯模糊
  - 半透明主题色蒙版 + 白色玻璃描边
  - 全 28dp 圆角，悬浮于页面之上
- 深色 / 浅色模式跟随系统

---

## 工作原理

```text
MediaProjection
      │
      ▼
VirtualDisplay ──────► MediaCodec input Surface（GPU 零拷贝）
                              │
                              ▼
                    H.264 / H.265 / AV1 编码
                              │
                              ▼
                 ReplayBuffer（内存环形缓存 + 磁盘分层）
                              │
                    saveNow() │ 快照 + 后台封装
                              ▼
                     MP4 (MediaMuxer) / MKV
                              ▲
AudioPlaybackCapture ─┐       │
AudioRecord (MIC) ────┴─► PCM Mixer ─► AAC-LC
```

关键设计：

1. **Surface 零拷贝**：`VirtualDisplay` 直接输出到 `MediaCodec.createInputSurface()`，CPU 不参与像素搬运。
2. **编码后缓存**：环形缓冲区保存 access unit，而不是原始帧，30 秒 1080p 只占几十 MB。
3. **内存 + 磁盘两级**：短缓存优先 RAM；超过预算自动写入磁盘分段，读取时按索引回放。
4. **保存不阻塞采集**：触发时在锁内 pin 住快照，封装在单独线程完成。
5. **动态帧控**：`KEY_MAX_FPS_TO_ENCODER` 限制编码器输入帧率；静态画面自然降帧，动态段保持目标帧率。
6. **温控与优先级**：监听 thermal status，必要时降低码率；编码线程使用后台优先级。

更细的模块说明见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 目录结构

```text
HyperReplay/
├─ app/
│  ├─ AndroidManifest.xml
│  ├─ res/                         # 图标、颜色、主题、无障碍配置
│  └─ src/com/hyperreplay/
│     ├─ MainActivity.java         # 四页容器、权限、MediaProjection 入口
│     ├─ core/                     # 采集、编码、音频、环形缓存、封装
│     ├─ service/                  # 前台服务、通知、悬浮球
│     ├─ access/                   # 无障碍服务（音量键 / 触摸提示）
│     └─ ui/                       # MIUI X 页面、控件、液态玻璃导航
├─ docs/                           # 架构、性能、HyperOS 适配
├─ tools/                          # 无 Gradle 构建、安装、真机脚本
├─ PROGRESS.md                     # 开发进度与踩坑记录
└─ README.md
```

---

## 构建

项目**不使用 Gradle / AndroidX**，直接用 Android SDK build-tools 构建。

### 环境

- JDK 21（`javac` / `keytool` / `apksigner`）
- Android SDK Platform 34（`android.jar`）
- Android SDK Build-Tools 34.0.0（`aapt2` / `d8` / `zipalign` / `apksigner`）
- Python 3.11

`tools/build_apk.py` 内置了本机路径候选；换机器时修改顶部的 `JDK_CANDIDATES` / `SDK_CANDIDATES`，或设置 `JAVA_HOME` / `ANDROID_HOME`。

### 构建命令

```bat
tools\rebuild.bat
```

输出：

```text
dist\即时重放-1.0.apk
```

流程：

```text
aapt2 compile → aapt2 link → javac → classes.jar → d8
→ 合并 classes.dex → zipalign → apksigner
```

签名密钥默认读取 `hyperreplay.keystore`，密码 `hyperreplay`。  
**该文件已被 `.gitignore` 排除，不要提交到仓库。**

---

## 安装

> 直接下载：[HyperReplay-1.0.apk](https://github.com/Agoying/HyperReplay/releases/download/v1.0/HyperReplay-1.0.apk)

### 普通 Android

```bat
adb install -r -d "dist\即时重放-1.0.apk"
```

### HyperOS / MIUI

HyperOS 会拦截 `adb install`，弹出「USB安装提示」，必须在倒计时内点「继续安装」。

仓库里的辅助脚本：

```bat
:: tools\android_cmd.txt 只写下面一行
install "E:\path\to\HyperReplay\dist\即时重放-1.0.apk"
```

然后：

```bat
tools\install_accept.bat
```

脚本会在 2 秒后点击「继续安装」，并把 `pm path` 写入 `install_result.txt`。

安装后建议强制停止一次，确保新 dex 生效：

```bat
adb shell am force-stop com.hyperreplay
adb shell monkey -p com.hyperreplay -c android.intent.category.LAUNCHER 1
```

---

## 首次使用

1. 打开「即时重放」，授予麦克风、通知权限。
2. 点「开始回放」。
3. 系统录屏弹窗中选择 **共享整个屏幕** → 下一步。
4. 需要悬浮球：开启「桌面悬浮球」，授予「显示在其他应用上层」。
5. 需要双击音量减保存：开启「音量键双击」，在无障碍中启用「即时重放 · 触摸与音量键」。
6. 需要应用内触摸点：在「基础设置 → 触摸显示」中开启。
7. 保存后文件在 `Movies/HyperReplay/`，可在「录制文件」页管理。

### 无障碍断开提示

强停、从最近任务划掉、安全中心清理或重装 APK 都会导致无障碍服务断开。  
应用会在底部导航上方显示橙色提示条：

> 无障碍服务已断开 · 点此重新开启

点击会直接进入本应用的无障碍详情页。普通 Back / Home 不会关闭服务。

---

## 权限说明

| 权限 | 用途 |
| --- | --- |
| `RECORD_AUDIO` | 麦克风录音 / 混音 |
| `POST_NOTIFICATIONS` | 常驻缓存状态与保存按钮 |
| `FOREGROUND_SERVICE` + `MEDIA_PROJECTION` + `MICROPHONE` | 后台录屏前台服务 |
| `SYSTEM_ALERT_WINDOW` | 桌面悬浮球 |
| `READ_MEDIA_VIDEO` | 读取已保存录像 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 避免后台被省电策略杀掉 |
| 无障碍服务 | 双击音量减保存、触摸提示（不读取屏幕文字/应用内容） |

应用**不申请网络权限**，录像与配置均保存在本机。

---

## 性能

在 Redmi K80 Ultra（HyperOS 4 / Android 17 / MT6991T）上，1080P 30fps HEVC 动态滚动样本：

| 指标 | 实测 |
| --- | --- |
| 样本时长 | 58.24 s |
| 视频轨 | 58.07 s / 892 帧 |
| 音频轨 | 58.24 s / 2730 AAC 帧 |
| 动态段峰值 | 1 秒内最多 30 帧 |
| 平均帧率 | 15.3 fps（静态画面 VFR 拉低平均值） |
| 文件码率 | ≈ 7.95 Mbps |
| 音画时长 | 对齐，无断流 |

结论：`KEY_MAX_FPS_TO_ENCODER=30` 生效，动态段可到 30fps；静态画面降帧是有意行为。  
完整的低/中/高/原画四档矩阵仍在补充，详见 [docs/PERFORMANCE.md](docs/PERFORMANCE.md)。

---

## 小米超级岛（Super Island）

代码已按小米焦点通知协议接入：

- 常驻通知携带 `miui.focus.param`
- 支持大/小岛、图标、标题、内容、`miui.focus.action_save`
- 普通通知的「保存回放」按钮可用

但在 sideload 安装的 `com.hyperreplay` 上，SystemUI 日志为：

```text
FocusPlugin: onInflateSuccess ...
FocusPlugin: onAuthFailed ... com.hyperreplay
FocusPlugin: removeFocusNotificationByKey ...
```

即：**payload 解析成功，但焦点通知授权被系统拒绝**。  
这不是 JSON 模板问题；小米对超级岛焦点通知有应用白名单/授权机制，需要向小米申请，普通用户开关无法绕过。

在获得白名单前，超级岛不会显示；通知栏的保存入口不受影响。

---

## 已知限制

- 全局触摸点无法在非 root Android 14+ 上“只读不抢”；当前只保证应用内触摸点。
- 系统内录受目标应用 `allowAudioPlaybackCapture` 限制，部分应用会录成静音。
- 4K / 120fps / AV1 取决于具体机型编码器；代码会按 `MediaCodecInfo` 能力钳制并给出警告。
- AV1 + MP4 在部分机型不受支持，会自动回退 MKV。
- MKV 封装已实现，但尚未做完整真机回归。
- 超级岛需要小米焦点通知白名单。
- 当前固定竖屏，横屏布局尚未适配。
- 四档性能矩阵尚未完整跑完。

---

## 版本

### v1.0 — 2026-12-05

- 应用更名「即时重放」
- 新图标：黑色底 + 绿色回环/播放图形
- 即时回放、悬浮球贴边隐藏/召回、RenderNode 液态玻璃导航
- 应用内触摸点与轨迹淡出
- 无障碍断开检测与一键重授权
- 超级岛协议 payload（等待小米白名单）
- APK：`dist/即时重放-1.0.apk`，111,557 bytes

SHA-256：

```text
de7362b1515a6c81b5dd402e91249bd0bb273d3c33435a4f53c5efe733efb4e6
```

---

## 文档

- [架构与核心实现](docs/ARCHITECTURE.md)
- [性能方案与实测](docs/PERFORMANCE.md)
- [HyperOS 适配与异常处理](docs/HYPEROS.md)
- [开发进度与踩坑记录](PROGRESS.md)

---

## 隐私与合规

- 录屏前请获得被录制内容相关方的同意。
- 不要用本应用录制他人隐私、支付信息、密码或受版权保护的内容。
- 应用不联网、不上传录像；所有文件保存在本机。

---

## Author

**Agoying**  
GitHub: [@Agoying](https://github.com/Agoying)

个人项目，未附带开源许可证。如需复用代码，请先联系作者。
