# 性能方案与实测

## 1. 测试环境

| 项 | 值 |
|---|---|
| 机型 | Redmi K80 Ultra `25060RK16C` |
| SoC | MediaTek MT6991T（天玑平台） |
| 系统 | HyperOS 4 / Android 17 |
| 屏幕 | 1280×2772，主显示 120Hz |
| 编码器 | `c2.mtk.hevc.encoder` / `c2.mtk.avc.encoder` |
| 应用 | `com.hyperreplay`，1080p / 30fps / 12Mbps / HEVC / MP4 |

## 2. 方案对比

| 方案 | CPU | 内存 | 保存延迟 | 结论 |
|---|---|---|---|---|
| MediaProjection → ImageReader → CPU RGBA/YUV → MediaCodec | 高（像素转换 + 2 次拷贝） | 高 | 中 | 否决 |
| MediaProjection → ImageReader → ImageWriter → MediaCodec Surface | 中 | 中 | 低 | 实测 MTK 数帧后阻塞，否决 |
| MediaProjection → VirtualDisplay → MediaCodec Surface（当前） | 低 | 中 | 低 | 采用 |
| 连续切片 MP4 + 拼接 | 中 | 低 | 高 | 否决 |
| 编码样本环形缓存 + 按需封装（当前） | 低 | 可控 | 低 | 采用 |

## 3. 实测样本

### 3.1 1080p30 / 12Mbps / HEVC 动态滚动

文件：`sample4.mp4`，解析：`mp4info4.txt`。

| 指标 | 实测 |
|---|---|
| 文件大小 | 57,875,294 bytes（55.2 MiB） |
| 总时长 | 58.2391 s |
| 视频轨 | 58.0738 s |
| 视频帧数 | 892 |
| 平均帧率 | 15.3 fps |
| 1 秒窗口最大帧数 | **30** |
| 30–39ms 帧间隔数量 | 694 / 892 |
| 关键帧 | 30 |
| 音频轨 | 58.2391 s，2730 个 AAC 帧 |
| 平均码率 | 7.95 Mbps（12Mbps 目标，VFR 静态段拉低） |
| 音画时长差 | 约 165ms |

结论：

- 动态段帧率能到 30fps；平均 15.3fps 是因为测试中大量时间画面静止，编码器按 VFR 少出帧。
- A/V 时长已对齐，没有旧 ImageReader 方案的“视频 8s / 音频 35s”断流。
- 12Mbps CBR 在 MTK 上未严格恒定，静态段平均码率偏低；动态段画质可接受，但还需要逐秒码率统计。

### 3.2 静态页面

文件：`sample.mp4`，15.48s / 297 帧 / 4.14MB / 2.14Mbps。静态 UI 下编码器自然降帧降码率，属于 VFR 预期行为，不作为性能上限。

### 3.3 旧 ImageReader 帧闸门（已废弃）

`HyperReplay_20261202_144144.mp4`：34.78s，视频轨仅 7.98s / 14 帧，音频 34.78s；`c2.mtk.hevc.encoder` 在约 8s 后 `encode:0`，`HR-FrameGate` 线程存活。判断 `ImageWriter.queueInputImage()` 阻塞，已切回 direct surface + `KEY_MAX_FPS_TO_ENCODER`。

## 4. 四档目标与设计参数

| 档位 | 分辨率 | 帧率 | 默认码率 | 编码 | 内存预算 | 目标 CPU | 目标 PSS | 目标待机功耗增量 |
|---|---|---|---|---|---|---|---|---|
| 低 | 720p | 30 | 6Mbps | H.264 | 64MB | ≤5% | ≤150MB | ≤5% |
| 中 | 1080p | 30 | 12Mbps | H.265 | 96MB | ≤10% | ≤250MB | ≤8% |
| 高 | 1440p | 60 | 24Mbps | H.265 | 144MB | ≤18% | ≤400MB | ≤12% |
| 原画 | 系统分辨率 | 60 | 50Mbps | H.265（AV1 可选） | 192MB | ≤25% | ≤600MB | ≤18% |

说明：四档完整 CPU/PSS/功耗矩阵尚未全部跑完。上表是产品目标与代码默认值，不是四档实测值。1080p30 已有动态样本；其余档位会受屏幕分辨率、编码器能力、环境温度影响。

## 5. 已落地的优化

1. **Surface 零拷贝**：`VirtualDisplay` 直接输出到 `MediaCodec.createInputSurface()`，应用不碰像素。
2. **编码样本缓存**：只缓存 H.264/H.265/AV1 访问单元，不缓存原始帧。
3. **内存块复用**：2 的幂 `byte[]` 桶 + `ArrayDeque`，降低 GC。
4. **编码器限帧**：`KEY_MAX_FPS_TO_ENCODER=cfg.fps`；MTK 动态段最大 30fps。
5. **VFR 而不是强行补帧**：静态画面少出帧，降低功耗；不为了“恒定 30”做无意义重复帧。
6. **线程优先级**：视频 drain 低于前台 UI，音频用 audio 优先级，保存用 background。
7. **热控**：`PowerManager.getCurrentThermalStatus()` 达到阈值时临时降码率/刷新率。
8. **二级缓存**：短时长纯内存，长时长自动启用磁盘分段，限制 PSS。
9. **通知 1s ticker**：只更新文本，不频繁创建 Notification。
10. **RenderNode 玻璃**：避免每帧软件 Bitmap 截屏；`OnPreDraw` 60ms 节流。

## 6. 尚未完成/风险

- 4K / 120fps：代码按编码器能力钳制，但未在 4K 120 场景压测。
- AV1：仅当 `MediaCodecInfo` 报告 AV1 编码器时可选；MP4 不支持时自动切 MKV。
- 系统内录：部分应用禁止 capture，会得到静音轨。
- 触摸轨迹：应用内已绘制；桌面/其他应用受 Android 14+ 限制，未做全局覆盖，不影响录制主链路。
- 12Mbps CBR 未严格恒定：MTK 编码器实际为 VFR/近似 VBR；如需严格 CBR，需要厂商扩展或改用其它编码器。
- 四档功耗：需要电池历史/电流计或 Perfetto 长时间采样，当前只完成功能与帧率/文件级验证。

## 7. 复现命令

```bat
:: 构建
tools\rebuild.bat

:: 安装（android_cmd.txt 只保留 install 一行）
tools\install_accept.bat

:: 启动
adb shell am force-stop com.hyperreplay
adb shell monkey -p com.hyperreplay -c android.intent.category.LAUNCHER 1

:: 拉取最新文件并解析
adb pull /sdcard/Movies/HyperReplay/<file>.mp4 sample.mp4
python tools\mp4info.py sample.mp4
```
