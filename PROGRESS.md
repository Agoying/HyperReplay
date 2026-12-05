# 即时重放（原 HyperReplay）开发进度存档

> **2026-12-05 11:15 GitHub 仓库准备**
> - 本地 git 仓库已初始化：`main` 分支，root commit `1184e42`，65 个文件、9,562 行。
> - 已排除：`dist/`、`*.apk`、`*.keystore`、`reverse/`、`*.mp4`、`*.log`、`*.txt`、临时截图与调试脚本。
> - 远端计划：`https://github.com/Agoying/HyperReplay`；仓库尚未创建（GitHub API 404，`gh` 未安装，当前无 GitHub 登录凭据）。
> - README 与 docs 图片已生成：`README.md`、`docs/images/{main,touch,files,icon}.png`。
>
> **2026-12-05 11:00 v1.0 封包（覆盖下方旧状态）**
> - 应用名：**即时重放**；包名保持 `com.hyperreplay`，不丢失已有录制文件。
> - 图标：黑色底 `#000000` + 绿色 `#34C759` 原有回环/播放图形；adaptive icon / round icon 同步。
> - v1.0 APK：`dist/即时重放-1.0.apk`，111,557 bytes，SHA-256 `de7362b1515a6c81b5dd402e91249bd0bb273d3c33435a4f53c5efe733efb4e6`。
> - 已 clean install 验证：系统应用信息显示“即时重放”，图标为黑底绿图形。
> - 已具备：即时回放缓存/保存、悬浮球缩小+贴边隐藏+点边召回、RenderNode 液态玻璃悬浮导航、应用内触摸点/轨迹淡出、无障碍断开橙色提示条、Super Island 焦点通知 payload。
> - 已知限制：超级岛被系统 `FocusPlugin.onAuthFailed` 拒绝，需小米焦点通知白名单；全局触摸点受 Android 14+ 限制，仅应用内可用；四档性能矩阵尚未完整压测。
> - clean install 已清空 App 数据，首次启动需重新授权麦克风、通知、悬浮窗、无障碍。
>
> **2026-12-02 21:10 更新（历史）**
> - 液态玻璃导航已改为 **RenderNode + RenderEffect**，不再用 Bitmap 快照；页面底部 padding 恢复为 24dp，内容可以滚到导航栏后面，实测出现真实模糊残影。
> - 用户确认：**液态玻璃只需要覆盖 App 内页面内容，不要求读取系统壁纸**。因此已移除 `WallpaperManager` 读取逻辑和壁纸权限问题，改用主题色氛围渐变 + 页面内容作为玻璃背景。
> - 帧率结论：`KEY_MAX_FPS_TO_ENCODER=30` 生效。`sample4.mp4` 动态测试共 58.24s / 892 帧，平均 15.3fps 是静态画面 VFR 拉低；逐 1 秒统计 **最大 30 帧**，694 个帧间隔在 30–39ms，说明动态段确实到 30fps。A/V 时长对齐（视频 58.07s，音频 58.24s），无断流。
> - 码率：12Mbps 目标下文件 57.9MB / 58.2s ≈ 7.95Mbps，静态段偏低；动态段画质可接受，但还未做四档完整压测。
> - 安装/构建坑：`tools/install_accept.bat` 读取 `tools/android_cmd.txt`，该文件安装时只能写 install 一行；安装后必须 `am force-stop` 再 `monkey` 启动，否则仍旧 dex。
> - 当前待办：四档性能矩阵、浅色模式对比度、悬浮球/音量键回归、文档收尾。
>
> **2026-12-05 补充**
> - 悬浮玻璃导航：左右 24dp、底部 22dp+安全区、64dp 高、全 28dp 圆角、1.25dp 白色描边；`BackdropView` 已补偿 `getLeft()`。
> - 应用内触摸点已实现：`ui/TouchPointerView.java`，由 `MainActivity.dispatchTouchEvent` 喂事件；按下跟手、带轨迹、抬手 450ms 淡出。实测截图 `touch_down2.png` / `touch_move2.png` / `touch_up2.png`。
> - 全局触摸点仍受 Android 14+ 限制：`setMotionEventSources` 会吞触摸；桌面/其他应用只能接系统“显示点按操作反馈”、root 或 Shizuku。`BasicPage` 提示已改为“应用内触摸点…全局需系统反馈”。

更新时间：2026-12-02 14:52（Asia/Shanghai）
工作目录：`E:\GitHub\My-codes\VS Code\HyperReplay`
包名：`com.hyperreplay`；纯 Java；minSdk 33，target/compile 34；无 Gradle / AndroidX。
当前 APK：`dist/HyperReplay-1.0.apk`，107,461 bytes，已签名（SHA-256 `a39be0d0d9dbb141df3d84769402b7f865298710c14ee9573681b2a9dfc0fee2`，带 ImageReader 帧闸门的旧包；最新无闸门包重新构建后未记录 hash）。

## 1. 当前状态（重要）

- 真机：Redmi K80 Ultra，序列号 `8D5HQGT8GURKT4Y9`，1280×2772，**HyperOS 4 / Android 17**，MediaTek MT6991T。
- APK 已成功安装，主界面、四页导航、采集、保存、通知均已跑通。
- **触摸被无障碍服务吞掉的 bug 已修复**：移除了 `setMotionEventSources(SOURCE_TOUCHSCREEN)` 和 `flagRequestTouchExplorationMode`；重新安装后点击系统设置项可正常跳转。代价是 `onMotionEvent` 不再收到触摸，触摸点/轨迹叠加层当前不显示；未 root 的 Android 14+ 没有可靠的全局被动触摸方案，需要产品取舍。
- ImageReader/ImageWriter 帧闸门**已确认失败**：保存文件 `HyperReplay_20261202_144144.mp4` 为 34.78s，但视频轨只有 7.98s / 14 帧，音频正常 34.78s；`MediaCodec` 统计显示 `c2.mtk.hevc.encoder` 在约 8s 后 `encode:0`，`HR-FrameGate` 线程仍存活，判断 `ImageWriter.queueInputImage()` 阻塞。该方案已关闭（`USE_IMAGE_GATE=false`）。
- 当前改为编码器级限帧：`VideoPipeline` 设置 `MediaFormat.KEY_MAX_FPS_TO_ENCODER = cfg.fps`，不再使用 ImageReader。最新安装包已包含此改动；**动态场景是否真正限制到 30fps 尚未验证**（刚启动测试就被暂停）。静态 UI 下 `encode` 约 18–21 帧/5s（约 4fps），不能代表动态滚动。
- UI 可显示，但深色模式偏暗、对比度不足；底部玻璃导航仍是“页面内容快照 + 模糊”，不是真正的壁纸 + 下层内容混合。
- 用户已要求暂停测试；已执行 `am force-stop com.hyperreplay`，`pidof` 为空，采集已停止。

## 2. 已完成模块

- `app/src/com/hyperreplay/MainActivity.java`：四页 ViewFlipper、横向滑动、沉浸式 insets、通知广播、录屏授权、MediaProjection 启动前台服务、保存/停止、悬浮窗/无障碍/通知/SAF/电池优化入口。
- `app/src/com/hyperreplay/App.java`：Application，持有 `Prefs`。
- `app/src/com/hyperreplay/core/`：
  - `CaptureConfig.java`：Prefs + 设备能力 → 最终参数；默认 MEDIUM 1080p/30/12Mbps/CBR/HEVC/MP4，30s，96MB 内存预算。
  - `QualityPreset.java`：低/中/高/原画四档。
  - `DeviceCapabilities.java`：屏幕、SoC、HyperOS、H.264/H.265/AV1 硬件编码器能力。
  - `VideoPipeline.java`：MediaProjection → VirtualDisplay → MediaCodec Surface；已加入 ImageReader/ImageWriter 帧闸门与 direct-surface 回退；`drainLoop` 把编码样本写入 `ReplayBuffer`。
  - `AudioPipeline.java`：系统内录 + 麦克风，PCM 混音与 AAC-LC；两路独立增益。
  - `ReplayBuffer.java`：编码样本循环缓存，内存块池 + 可选磁盘二级缓存，快照从关键帧开始。
  - `VideoWriter.java`：MediaMuxer 写 MP4。
  - `MkvWriter.java`：自写 EBML/Matroska，支持 H.264/H.265/AV1 + AAC。
  - `CaptureEngine.java`：采集编排、保存、温控降码率、MediaStore/SAF 发布。
  - `PerformanceMonitor.java`：/proc CPU、PSS、温度、热状态。
  - `Recording.java` / `Recordings.java`：文件列表、分享、重命名、删除，MediaStore + SAF。
- `app/src/com/hyperreplay/service/`：
  - `CaptureService.java`：前台服务、通知、保存、悬浮球、热控；`startForeground` 在 `getMediaProjection` 之前。
  - `Notifications.java`：常驻通知与保存/停止 action。
  - `FloatingBall.java`：可拖动悬浮球，点击保存，长按打开应用。
- `app/src/com/hyperreplay/access/TouchAccessibilityService.java`：全局触摸点叠加层；API 34 `onMotionEvent`；双击音量减保存；返回 false 保留系统音量。
- `app/src/com/hyperreplay/ui/`：
  - `Ui.java`、`IconView.java`、`MiSwitch.java`、`Segmented.java`、`ChipRow.java`、`SliderRow.java`。
  - `GlassNav.java`：底部液态玻璃导航；内容快照 + `RenderEffect` 高斯模糊 + 蒙版 + 投影；4 个 tab。
  - `ReplayPage.java`：即时回放主页面（时长、触发、统计、权限）。
  - `BasicPage.java`：触摸、音频、存储、性能/保活。
  - `ProPage.java`：四档画质、分辨率、帧率、码率、CBR/VBR、关键帧、编码器、MP4/MKV、性能预算。
  - `FilesPage.java`：录制文件列表与操作。
  - `VideoPreviewActivity.java`：应用内预览。
- `app/AndroidManifest.xml`：`.App`、`VideoPreviewActivity`、前台服务、无障碍服务、所需权限。
- `app/res/`：深浅色 colors/styles、`Theme.HyperReplay.Preview`、自适应图标、通知/保存/关闭矢量图、无障碍配置。

## 3. 已验证的真机结果

### 3.1 安装方式（HyperOS 4 关键）
`adb install` 会拉起 MIUI `USB安装提示`，必须在倒计时内点“继续安装”，否则报：
`INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`。

现成脚本：`tools/install_accept.bat`
- 后台执行 `tools/android.py` 的 `install` 命令；
- 2 秒后 `adb shell input tap 380 2550` 点“继续安装”；
- 3 秒后截图并执行 `pm path com.hyperreplay`，结果写入 `install_result.txt`。
当前结果：`package:/data/app/~~z3NaQX15DRrMJv5YCnGMvQ==/com.hyperreplay-iZjJPCWhfcXCswArSdXwyA==/base.apk`。

### 3.2 录屏授权
- 首次启动授权麦克风：`仅在使用中允许`（640,2220）。
- 通知权限：`始终允许`（920,2530）。
- 开始回放：主界面 `开始回放`（900,1125）。
- MediaProjection 弹窗默认“共享一个应用”；必须：
  1. 点应用范围下拉（900,2030）；
  2. 选“共享整个屏幕”（700,2360）；
  3. 点“下一步”（900,2610）。
- 保存：主界面 `保存回放`（370,1100）；保存成功 toast 显示文件名。

### 3.3 MP4 实测数据
- 静态 UI 首个文件：`HyperReplay_20261202_132435.mp4`，4,140,582 bytes，15.4819s，1080×2338 HEVC，297 帧 ≈19.2fps，音频 AAC 48kHz 719 帧；约 2.14Mbps。
- 动态滚动文件：`HyperReplay_20261202_132853.mp4`，89,062,546 bytes，19.3818s，1742 帧 ≈90fps，59 个关键帧；约 36.8Mbps。
- 最新动态文件：`HyperReplay_20261202_133729.mp4`，90,634,446 bytes（约 13:37 生成）。
- 帧闸门失败文件：`HyperReplay_20261202_144144.mp4`，597,766 bytes；`mvhd` 34.7823s，视频仅 7.9832s / 14 帧 / 1 关键帧，音频 34.7823s / 1145 AAC 帧。
- 结论：`VirtualDisplay` 的 `setRefreshRate(30)` 被忽略；dumpsys 显示虚拟屏固定 60Hz，而实际动态内容编码到约 90fps。`Surface.setFrameRate(30, FIXED_SOURCE)` 也未限制编码器输入。ImageReader/ImageWriter 闸门在约 8s 后阻塞，视频轨停止而音频继续。
- 解析工具：`tools/mp4info.py`、`tools/mp4info.bat`；输出 `mp4info.txt` / `mp4info2.txt` / `mp4info3.txt`。

## 4. 帧率方案与当前结论

已尝试两种方案：

### 4.1 ImageReader + ImageWriter（失败，已关闭）
在 `app/src/com/hyperreplay/core/VideoPipeline.java` 中：
- `ImageReader.newInstance(cfg.width, cfg.height, ImageFormat.PRIVATE, 3)`；
- `ImageWriter.newInstance(codec.createInputSurface(), 3)`；
- `VirtualDisplay` 输出到 `frameReader.getSurface()`；
- `gateLoop()` 以 `targetFps` 周期 `acquireLatestImage()` → `queueInputImage()`。

实测：
- `adb logcat -d -s HR.Video` 确实打印 `GPU frame gate enabled @30fps`；
- 保存文件视频轨在约 8s 后停止，`c2.mtk.hevc.encoder` 的 `encode` 变为 0，音频继续；
- 保存文件 34.78s，但视频只有 7.98s / 14 帧；
- 判断 `ImageWriter.queueInputImage()` 在几帧后阻塞，方案不可靠。

### 4.2 编码器级限帧（已实现，待动态验证）
- `VideoPipeline` 设置 `format.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, cfg.fps)`；
- `USE_IMAGE_GATE=false`，恢复直接 `VirtualDisplay → codec input surface`；
- 已重新构建并安装（`install_result.txt` 最新路径 `com.hyperreplay-NdVbW2t8tOGgNO6K7Msmyg==`）；
- 静态 UI 测试 `encode` 约 18–21 帧/5s（约 4fps），因为画面几乎不变，不能据此判断动态限帧；
- **尚未完成动态场景验证**，下次继续时先做 30s 滚动测试，确认是否能压到 30fps 且视频/音频时长一致。

### 4.3 若 4.2 仍不生效
应改用 EGL + SurfaceTexture 渲染节流：VirtualDisplay → SurfaceTexture → 30fps 重绘到编码 Surface。这样可重复最后一帧，保证恒定 30fps，同时保持 GPU 零拷贝；不要再用 ImageWriter 直接喂 MediaCodec。

## 5. 已知问题 / 下次优先修

1. **帧率/码率**：ImageReader 闸门已失败；编码器 `KEY_MAX_FPS_TO_ENCODER` 动态效果未验证；若仍 90fps，改用 EGL + SurfaceTexture 节流。当前不能交付。
2. **UI 对比度**：深色模式主卡片、按钮、说明文字偏暗；`Ui.accent()` 使用 `system_accent1_500`，在 HyperOS 深色主题下是灰蓝色。建议深色用 `system_accent1_300/400`，或对 accent 做亮度提升。
3. **液态玻璃导航**：已重构为“壁纸 + 页面内容”的实时快照，但真机视觉仍未最终确认。`MainActivity` 新增 `stage`（壁纸 `ImageView` + 暗/亮蒙版 + `flipper`），`GlassNav.bindContent(stage)`；`GlassNav` 递归监听所有 `ScrollView` 的滚动、用 `OnPreDraw` 节流刷新、修正了截图平移/缩放顺序、避免 recycle 正在显示的 bitmap，并把蒙版改为 0.78→0.96 的顶部圆角渐变，backdrop alpha 0.55、blur 28。需确认浅色/深色、页面切换、滚动时是否真的跟随；若仍像静态图，下一步用 `PixelCopy` 或 `RenderNode` 捕获。
4. **横竖屏/安全区**：底部导航与手势条、状态栏的间距需在真机再核对；当前截图标签贴近底部。
5. **120fps**：虚拟屏固定 60Hz，120fps 实际不可能；需在 UI 标“设备/系统限制”或降级到 60。
6. **触摸叠加层**：已修复“开启无障碍后触摸失效”（移除 `setMotionEventSources` 和触摸探索标志）；代价是 `onMotionEvent` 不再收到触摸，触点/轨迹不显示。悬浮球、双击音量减仍需逐项实测。
7. **音频**：AAC 轨道存在，但未验证系统内录是否真的有声音、麦克风与系统音混音增益是否生效；部分应用禁止内录时要有静音降级提示。
8. **MKV**：`MkvWriter` 未用实际文件验证可播放；需切 MKV 保存并用系统播放器/`ffprobe` 检查。
9. **文件管理**：`FilesPage` 预览/分享/重命名/删除未逐项点测；确认 `VideoPreviewActivity` 已在 manifest 注册。
10. **保存延迟**：toast 很快，但“1 秒内开始写文件”需用 logcat/文件 mtime 量化；当前是 snapshot 后后台线程写。
11. **缓存分层**：30s 纯内存；60s/3min/5min/10min 的磁盘 tier 未压测，需确认 96MB 内存上限与磁盘段回收。
12. **性能数据**：尚未采集四档 CPU/PSS/功耗；`PerformanceMonitor` 已存在但 UI 未展示，需用 `dumpsys cpuinfo`/`meminfo`/`batterystats` 做矩阵。

## 6. 下次继续的第一步

1. 当前已停止：`am force-stop com.hyperreplay`，`pidof` 为空；无需再停。
2. 启动用 `monkey -p com.hyperreplay -c android.intent.category.LAUNCHER 1`（`am start` 在设置页位于顶层时可能只提示 “intent delivered to currently running top-most instance” 而不切前台）。
3. 开始回放并完成 MediaProjection 全屏授权；先看 `adb logcat -d -s MediaCodec` 的最新 `video-debug-enc Stats`，确认 `encode` 是否约 150/5s（30fps）。
4. 用 `tools/motion_test.bat` 做 30s 动态场景，保存最新文件；`adb pull` 后 `python tools/mp4info.py <file>`，目标：视频/音频时长一致、视频约 30fps、码率接近 12Mbps。
5. 若 `KEY_MAX_FPS_TO_ENCODER` 无效，按 4.3 实现 EGL/SurfaceTexture 节流，再重复第 3–4 步。
6. 通过后再做：触摸/悬浮球/音量键、四档性能矩阵、MKV、文件管理、浅色模式、玻璃导航壁纸层。

## 7. 关键路径 / 命令

- 构建：`tools/build.bat` → `build.log`；失败看 javac 错误。
- 安装：`tools/install_accept.bat` → `install_result.txt`。
- 设备命令：`tools/android.py` + `tools/run_android.bat` + `tools/android_cmd.txt` → `android.log`。
- 动态测试：`tools/motion_test.bat` → `motion_result.txt`、`screen_motion.png`。
- MP4 解析：`python tools/mp4info.py <file>`。
- APK 校验：`tools/apkcheck.bat` → `apkcheck.txt`。
- 签名：`hyperreplay.keystore`，密码 `hyperreplay`。
- 当前 APK：`dist/HyperReplay-1.0.apk`。

## 8. 交付文档待办

- 架构与模块划分说明（采集、缓存、封装、服务、UI）。
- 循环缓存/视频合成/文件保存核心代码说明。
- 权限、悬浮窗、录屏参数关键代码说明。
- 性能方案对比 + 四档压测数据 + 参数表。
- MIUI X UI 与液态玻璃导航实现说明。
- HyperOS 4 适配、安装弹窗、后台保活、异常场景处理。

## 9. 2026-12-02 16:23 最新状态（已暂停）

- 用户报告：底部导航“柔光玻璃”直接复制背景，不随背景变化。
- 已改：
  - `MainActivity` 新增 `stage`：`WallpaperManager` 壁纸 `ImageView` + 暗/亮蒙版 + `ViewFlipper`；`GlassNav` 绑定 `stage`，因此快照包含壁纸和当前页面。
  - `GlassNav`：递归监听 `ScrollView` 滚动 + `OnPreDraw` 节流刷新（约 60ms）；修正 `translate` / `scale` 顺序，只截取导航条背后的底部条带；bitmap 不再每帧 recycle；backdrop alpha 0.55、blur 28dp；蒙版改成 0.78→0.96 顶部圆角渐变。
  - `bindContent(stage)` 在 tab 切换时重复调用会提前返回，避免重复监听。
- 已构建 `BUILD_OK`（107,461 bytes）并用 `install_accept.bat` 安装；`install_result.txt` 路径 `com.hyperreplay-dVeSmVG_er2DlZij7Rry7A==`。
- 已启动查看深色首页并滚动；随后切到浅色模式（`cmd uimode night no`），准备检查浅色玻璃效果，但用户要求暂停；已恢复深色（`cmd uimode night yes`）并 `am force-stop com.hyperreplay`，`pidof` 为空。
- 尚未确认：浅色模式玻璃效果、滚动时快照是否实时变化、tab 切换后的背景、壁纸是否成功加载（当前首页仍接近黑色，可能壁纸被蒙版压暗或未加载）。
- 下次先看 `screen_light.png`（若已生成）和深色 `screen.png`；再滚动/切 tab 对比导航条；若快照仍不更新，改用 `PixelCopy`/`RenderNode` 或把 `stage` 设为 `LAYER_TYPE_SOFTWARE` 验证 `content.draw`。
- 帧率仍未解决：`KEY_MAX_FPS_TO_ENCODER` 动态测试未完成；ImageReader/ImageWriter 已确认失败，不要再启用。
