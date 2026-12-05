# HyperReplay 架构与核心实现

## 1. 目标与约束

- 平台：Android 13+（minSdk 33），面向 HyperOS 1.0+；真机 HyperOS 4 / Android 17。
- 无 Gradle、无 Kotlin、无 AndroidX：纯 Java + 平台 API，使用 `aapt2`/`javac`/`d8` 手工构建。
- 即时回放必须在后台持续编码，但不能生成临时视频文件；触发保存后 1 秒内开始写文件。
- 同画质下优先硬件编码与零拷贝，避免 CPU 像素转换。

## 2. 总体分层

```text
MainActivity (4 个页面 + GlassNav)
        │
        ├── MediaProjection 授权
        ▼
CaptureService (前台服务, mediaProjection|microphone)
        │
        ▼
CaptureEngine
   ├── VideoPipeline: MediaProjection → VirtualDisplay → MediaCodec Surface
   ├── AudioPipeline: AudioPlaybackCapture + MIC → PCM mixer → AAC
   └── ReplayBuffer: 编码样本环形缓存（内存 + 可选磁盘）
        │
        ▼ 触发保存
VideoWriter: MP4(MediaMuxer) / MKV(自写 EBML) → MediaStore / SAF
```

关键文件：

| 文件 | 职责 |
|---|---|
| `app/src/com/hyperreplay/MainActivity.java` | 四页 `ViewFlipper`、录屏授权、服务启动、权限入口、保存/停止 |
| `core/VideoPipeline.java` | `VirtualDisplay` + `MediaCodec` 输入 Surface + 编码输出线程 |
| `core/AudioPipeline.java` | 系统内录/麦克风/混音、AAC-LC |
| `core/ReplayBuffer.java` | 编码样本环形缓存、关键帧对齐、快照固定 |
| `core/CaptureEngine.java` | 生命周期、保存、热控、发布文件 |
| `core/VideoWriter.java` | MP4 封装；MKV 委派 |
| `core/MkvWriter.java` | Matroska/EBML 写入 |
| `service/CaptureService.java` | 前台服务、通知、悬浮球、1s 状态 ticker |
| `ui/GlassNav.java` | RenderNode 液态玻璃导航 |

## 3. 视频链路：为什么用 Surface

```text
MediaProjection
  → createVirtualDisplay(width, height, dpi, flags, codecInputSurface)
  → MediaCodec (video/hevc or video/avc, surface input)
  → dequeueOutputBuffer
  → 拷贝 ByteBuffer 到 ReplayBuffer
```

选择理由：

- `VirtualDisplay` 直接把合成后的屏幕帧写入编码器输入 Surface，应用进程不接触 YUV/RGBA 像素。
- 对比 `ImageReader` 方案：`ImageReader` 拿到的是 GraphicBuffer，仍要 `ImageWriter`/GPU 或 CPU 转交；我们实测 `ImageReader + ImageWriter` 在 MTK 上 `queueInputImage()` 会在数帧后阻塞，视频轨停更，因此已关闭该路径（`USE_IMAGE_GATE=false`）。
- 对比“连续切片 MP4 再拼接”：I/O 频繁、边界关键帧处理复杂、保存延迟不可控；编码样本环形缓存更简单。

编码参数：

```java
format.setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrate);
format.setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps);
format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, cfg.iframeSec);
format.setInteger(MediaFormat.KEY_BITRATE_MODE, cbr ? CBR : VBR);
format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
format.setInteger(MediaFormat.KEY_OPERATING_RATE, cfg.fps);
format.setInteger(MediaFormat.KEY_PRIORITY, 0);
format.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, cfg.fps);
```

`KEY_MAX_FPS_TO_ENCODER` 在 MTK `c2.mtk.hevc.encoder` 上生效：动态段最大 30fps；静态画面仍是 VFR（画面不变时帧数自然少），不是“恒定 30 帧”。

## 4. 音频链路

- 系统内录：`AudioPlaybackCaptureConfiguration`，usage 覆盖 `MEDIA/GAME/UNKNOWN`。
- 麦克风：`AudioRecord`（`VOICE_COMMUNICATION` 或 `MIC`，按设备可用性回退）。
- 混音：两路 PCM 写入 `PcmRing`，按 1024 帧块读取，分别乘 `sysGain` / `micGain` 后相加、限幅。
- 编码：单个 AAC-LC `MediaCodec`，48kHz/44.1kHz，128/192/256kbps。
- 时间戳：第一块 PCM 到达时记 `baseUs`；AAC 输出 PTS 与视频共用同一时间基准。
- 若系统内录被应用禁止，则系统路为静音，麦克风路仍可用。

## 5. 环形缓存

`ReplayBuffer` 只存**编码后的访问单元**，不存原始帧。

### 内存层

- 按 2 的幂分配 `byte[]` 桶（≤4MB），`ArrayDeque` 复用，避免频繁 GC。
- 每个条目记录 `track / ptsUs / flags / length / data`。
- 按“时长 + 总字节”双上限淘汰；`memoryBudgetMb` 来自档位（低 64MB / 中 96MB / 高 144MB / 原画 192MB）。

### 磁盘层

- 当缓存时长超过阈值（默认约 90s）或内存预算不足时启用。
- 文件：`cache/replay/seg-*.hrs`，8MB 分段。
- 记录头：`track(1) + flags(4) + pts(8) + len(4)`。
- 写入后释放 RAM 副本，读取时按条目定位 segment + offset。
- 过期 segment 整体删除；当前写入段在快照时 flush。

### 快照

```java
Snapshot s = buffer.snapshot(durationUs);
```

- 从最新样本向前找最近的**视频关键帧**作为起点，保证可解码。
- 在锁内固定条目与 segment 引用，避免保存期间被淘汰。
- 保存线程只读快照，不阻塞编码写入。

## 6. 保存与封装

`CaptureEngine.saveNow()`：

1. 取快照（主线程/服务线程，毫秒级）。
2. 单线程 executor 写临时文件。
3. 成功后发布：
   - 默认 `MediaStore.Movies/HyperReplay`，带 `IS_PENDING`；
   - 若用户选了 SAF 目录，用 `DocumentsContract` 创建。
4. 失败删除临时文件并广播错误。

MP4：

- `MediaMuxer` 添加视频/音频轨，写入相对 PTS；
- 视频轨旋转信息通过 `MediaMuxer.setOrientationHint`；
- 保存结束 `stop/release`。

MKV：

- `MkvWriter` 写 EBML Header、未知长度 Segment、Info、Tracks、Cluster/SimpleBlock；
- H.264/H.265 的 `CodecPrivate` 从 SPS/PPS/VPS 生成 avcC/hvcC；
- AV1 使用 `av01`/`av1C`；
- AAC 使用 `AudioSpecificConfig`；
- 该路径已实现，待更多机型回归。

## 7. 液态玻璃导航（RenderNode）

之前用 `Bitmap` + 软件 Canvas 截页面，硬件层内容会丢失，导致背景空白/静态。现在改为：

```java
RenderNode node = new RenderNode("HyperReplayGlass");
RecordingCanvas c = node.beginRecording(w, h + pad * 2);
c.translate(0, -(content.getHeight() - h - pad));
content.draw(c);
node.endRecording();
node.setRenderEffect(RenderEffect.createBlurEffect(22dp, 22dp, CLAMP));
```

`BackdropView.onDraw()` 将 node 裁成 28dp 全圆角，再画渐变蒙版：

```text
blurred content
  + glass tint 44% → 76%
  + 1.25dp 白色玻璃描边
  + 22dp elevation 阴影
```

导航栏是独立的悬浮块：左右各 24dp 外边距、底部 22dp + 手势安全区，高 64dp；不是贴底的通栏。页面底部 padding 为 24dp，内容可以滚到导航栏后面，玻璃才有可模糊的内容。**不读取系统壁纸**：HyperOS 拒绝 `WallpaperManager.getDrawable()`，且用户确认只需要应用内玻璃效果。

参考实现：`reverse/backdrop-src`（Kyant0/AndroidLiquidGlass 的 `LayerBackdrop` / `GraphicsLayer + RenderEffect` 模型）。

## 8. 线程与优先级

| 线程 | 工作 | 优先级 |
|---|---|---|
| `HR-VideoDrain` | 编码输出、写环形缓存 | `THREAD_PRIORITY_DISPLAY` 附近，低于前台 UI |
| `HR-FrameGate` | 仅旧 ImageReader 方案，已禁用 | — |
| 音频 reader ×2 | PCM 读取 | `THREAD_PRIORITY_AUDIO` |
| 保存线程 | 快照落盘/封装 | `THREAD_PRIORITY_BACKGROUND` |
| 主线程 | UI | 默认 |

服务每 2.5s 检查 `PowerManager` 热状态；达到阈值时通过 `MediaCodec.setParameters` 降码率，并降低 `VirtualDisplay` 刷新率。该逻辑不改变用户配置，只在运行期临时降级。

## 9. 被否决的方案

| 方案 | 否决原因 |
|---|---|
| `ImageReader` + CPU YUV/RGBA | 2–4× CPU，额外拷贝与色彩转换 |
| `ImageReader` + `ImageWriter` 帧闸门 | MTK 上数帧后 `queueInputImage()` 阻塞，视频轨停更 |
| 连续切片 MP4 再拼接 | I/O 重、保存慢、切片边界关键帧复杂 |
| 软件 Bitmap 截页面做玻璃 | 丢硬件层，背景空白/静态 |
| 读取系统壁纸 | HyperOS 拒绝 `READ_EXTERNAL_STORAGE`，且非必需 |

## 10. 代码入口

- 启动缓存：`CaptureService.ACTION_START` + `MainActivity.startCapture()`
- 保存：`CaptureService.ACTION_SAVE` → `CaptureEngine.saveNow()`
- 停止：`CaptureService.ACTION_STOP`
- 状态：`CaptureService` 每 1s 广播 `cachedSeconds/cacheBytes/state`
- 设置：`core/Prefs.java`，所有页面只读写 Prefs
