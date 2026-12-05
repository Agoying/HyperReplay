# HyperOS 适配与异常处理

## 1. 适用版本

- 目标：HyperOS 1.0+（Android 13+）。
- 真机：HyperOS 4 / Android 17，Redmi K80 Ultra，MediaTek MT6991T。
- `minSdk 33`，`targetSdk 34`（本机 SDK 限制）；真机 API 37 仍可运行。

## 2. 权限清单

| 权限 | 用途 | 备注 |
|---|---|---|
| `FOREGROUND_SERVICE` | 前台录制服务 | 必须 |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | 录屏前台服务类型 | Android 14+ 必须 |
| `FOREGROUND_SERVICE_MICROPHONE` | 麦克风前台类型 | 混合/麦克风时需要 |
| `RECORD_AUDIO` | 麦克风 | 运行时申请 |
| `POST_NOTIFICATIONS` | 常驻通知 | Android 13+ 运行时申请 |
| `SYSTEM_ALERT_WINDOW` | 悬浮球 | 跳转设置授权 |
| `WAKE_LOCK` | 录制期间保持唤醒 | 不持有长 WakeLock |
| `READ_MEDIA_VIDEO` | 读取录制文件 | Android 13+ |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 后台保活入口 | 只跳转，不静默申请 |

无障碍服务不是普通权限，需要用户在“设置 → 无障碍”手动启用。

## 3. 首次使用顺序

1. 启动应用，授予麦克风与通知。
2. 点“开始回放”，系统弹出 MediaProjection。
3. **必须选“共享整个屏幕”**，否则只录一个应用；HyperOS 默认是“共享一个应用”。
4. 需要悬浮球：开启开关 → 跳转“显示在其他应用上层” → 允许。
5. 需要音量键：开启开关 → 跳转无障碍 → 启用“瞬时回放 · 触摸与音量键”。
6. 建议在电池设置里允许后台运行，并在最近任务里锁定应用。

## 4. USB 安装拦截（开发/侧载重点）

HyperOS 4 会拦截 `adb install`：

```text
Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]
```

日志会出现：

```text
com.miui.securitycenter/com.miui.permcenter.install.AdbInstallActivity
Pm install msg : Failure [INSTALL_CANCELED_BY_USER]
```

处理：

- 开发者选项 → 打开“USB安装”。
- `adb install` 后必须在倒计时内点弹窗的“继续安装”。
- 本项目脚本 `tools/install_accept.bat` 会在 2 秒后点击 `(380,2550)` 的“继续安装”。
- 安装后强制停止旧进程，再 `monkey` 启动，避免旧 dex 残留。

## 5. MediaProjection 差异

- Android 14+ 每次录制都要重新授权，无法永久保存 token。
- HyperOS 的弹窗默认“共享一个应用”，必须手动改成“共享整个屏幕”。
- `MediaProjection` 回调被系统撤销（锁屏、切换用户、系统弹窗）时，服务必须停止并更新通知。
- 部分系统界面/安全界面会显示黑屏，这是系统 FLAG_SECURE 行为，无法绕过。

## 6. 后台保活

当前策略：

- 前台服务 + 常驻通知（`mediaProjection|microphone`）。
- `startForeground()` 在 `getMediaProjection()` 之前调用，满足 Android 14 顺序要求。
- 不持有无限 WakeLock；依赖前台服务与编码器唤醒。
- 提供“电池优化”入口，让用户手动设为“不限制”。
- 通知提供“保存”“停止”动作，减少打开 Activity 的频率。

HyperOS 额外建议：

- 最近任务里下拉锁定应用。
- 电池 → 应用智能省电 → 无限制。
- 自启动白名单（若系统提供）。
- 不要在录制时手动“强行停止”，否则 MediaProjection 会话失效。

## 7. 热控与功耗

- 每 2.5s 读 `PowerManager.getCurrentThermalStatus()`。
- 达到 `THERMAL_STATUS_MODERATE` 以上时，临时把码率降到配置的 70%，并请求关键帧；严重时暂停缓存并通知。
- 不修改用户 Prefs，退出录制后恢复。
- 低画质档使用 720p/30/H.264，尽量把功耗压在 5% 以内。
- 原画档 4K/60/50Mbps 仅在设备编码器与散热允许时使用；否则 `CaptureConfig` 会钳制并显示 warning。

## 8. 常见异常

| 现象 | 原因 | 处理 |
|---|---|---|
| 点开始后弹“共享一个应用” | HyperOS 默认局部录屏 | 改“共享整个屏幕” |
| 保存文件没有画面 | 编码器未出帧/关键帧缺失 | 检查 `logcat -s MediaCodec`，重新开始缓存 |
| 视频 8 秒后停住、音频继续 | 旧 ImageReader/ImageWriter 阻塞 | 已禁用该路径；使用 direct surface + max-fps |
| 触摸突然失效 | 无障碍 `setMotionEventSources` 吞事件 | 已移除；不要重新加 |
| 悬浮球不显示 | 未授予“显示在其他应用上层” | 跳设置授权后重启服务 |
| 音量键不保存 | 无障碍未启用 | 设置 → 无障碍 → 启用服务 |
| 系统内录静音 | 应用禁止 playback capture | 无法绕过；改用麦克风或混合 |
| 安装被取消 | HyperOS USB 安装确认 | 用 `install_accept.bat` 或手动点“继续安装” |

## 9. 已修复的 HyperOS 专项 Bug

### 9.1 无障碍吞触摸

`AccessibilityService.setMotionEventSources(SOURCE_TOUCHSCREEN)` 会让这些事件“不再发送给系统其余部分”，导致整块屏幕无法点击。已移除，并关闭 `flagRequestTouchExplorationMode`。代价是 `onMotionEvent` 收不到触摸，触摸轨迹层不绘制。

### 9.2 液态玻璃背景空白

软件 `Bitmap` + `Canvas` 截页面会丢失硬件层，玻璃背景为空白/静态。已改为 `RenderNode` 录制 + `RenderEffect` 模糊 + 裁切。HyperOS 拒绝读取系统壁纸，因此玻璃背景使用应用内页面/主题渐变，不再申请存储权限。

### 9.3 帧率失控

旧方案 `VirtualDisplay` 在 120Hz 屏幕上会输出约 90fps。已加 `KEY_MAX_FPS_TO_ENCODER=30`；动态段最大 30fps，静态段 VFR。ImageReader 帧闸门因 MTK 阻塞已废弃。

## 10. 兼容性建议

- 不同小米/红米机型的分辨率、刷新率、编码器能力差异大，启动时用 `DeviceCapabilities` 探测，不要硬编码 4K/120。
- 天玑平台优先 H.265，H.264 作为兼容回退；骁龙平台同样优先厂商 HEVC。
- 4K 录制前检查 `VideoCapabilities.getSupportedWidths/Heights` 与 `achievableFrameRates`。
- AV1 仅在编码器列表包含 `video/av01` 时开放；MP4 失败自动切 MKV。
- 屏幕旋转后 `VirtualDisplay` 需要重建；当前 `MainActivity` 声明了 `configChanges`，录制服务需在旋转时重建采集。
