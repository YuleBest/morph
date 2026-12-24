# Morph

Morph 是一款面向 Android 的**纯本地离线**文件格式转换工具，使用 Kotlin、Jetpack Compose 与 [Miuix](https://github.com/compose-miuix-ui/miuix) `0.9.5-rc06` 构建，界面采用 HyperOS 4 Glass 玻璃设计。

## 支持范围

| 类别 | 输入 | 输出 | 可调参数 / 说明 |
| --- | --- | --- | --- |
| 音频 | MP3、WAV、FLAC、AAC/M4A、OGG/OPUS，以及 WMA、APE、AC3、AIFF、AMR 等 FFmpeg 支持的常见音频 | MP3、WAV、FLAC、M4A（AAC）、OGG（Vorbis）、OPUS | 码率、采样率、声道 |
| 静态图片 | JPG、PNG、WebP、BMP、GIF（首帧）等；HEIC 输入在 Android 10+ 通过系统解码器支持 | JPG、PNG、WebP、BMP、TIFF | 质量压缩、最长边尺寸限制（不放大原图）、EXIF 方向自动纠正 |
| 图标 | 常见可解码图片 | ICO | 自动居中裁方，生成 16 / 24 / 32 / 48 / 64 / 128 / 256 像素多尺寸合一图标 |
| 动图 | GIF / 多张图片 | 动态 WebP、逐帧序列 ZIP、GIF | GIF → 动态 WebP（质量、尺寸）；GIF → 逐帧 PNG/JPG 打包 ZIP；图片序列（可调顺序与帧率、循环）→ GIF |

## 使用说明

- **导入文件**：在首页通过系统相册选择器或文件管理器选择文件；也可以在文件管理器/其他 App 中选中音频或图片后点击**分享 → Morph** 直接导入（支持单选和多选）。
- **后台队列**：任务在前台服务中离线执行，支持设置最大并发数（1–4，默认 2）。退出界面后可在通知栏查看进度，或点「全部取消」。任务页支持取消、失败重试、打开与分享结果。
- **默认保存位置**：
  - 音频 → 系统音乐库 `Music/Morph`
  - JPG / PNG / WebP / GIF → 相册 `Pictures/Morph`
  - TIFF / ICO / ZIP → `Download/Morph`
  - 在「设置 → 输出目录」中可以统一改为 SAF 自选目录。同名文件自动追加 `(1)`，不会覆盖已有文件。
- **权限说明**：**不申请 `INTERNET` 权限**，任何文件都不会上传。仅在需要时申请通知权限（Android 13+）和旧版存储权限（仅 Android 8/9 写公共目录时，Android 10+ 无需存储权限）。

## 界面与系统兼容

- 最低支持 **Android 8.0（API 26）**，仅打包 `arm64-v8a`（64 位 ARM 设备）。
- 在 **Android 13（API 33）及以上**启用完整 Miuix HyperOS 4 毛玻璃着色器与超椭圆圆角效果；Android 8.0–12 自动降级为普通半透明/实色材质，功能完整可用。
- 支持深色模式、Monet 动态取色与色板风格切换。

## 构建方式（GitHub Actions 专用）

本项目**禁止在本机执行 Android / Gradle 构建**，所有编译、单元测试与 APK 校验均由 GitHub Actions 完成：

- `Build: Debug`：推送分支 / PR / 手动触发，运行单元测试并构建 `arm64-v8a` Debug APK（使用固定 Debug 签名，多次构建可直接覆盖安装）。
- `Build: Release`：手动触发（`workflow_dispatch`）只产出**正式 Release 签名**的测试 APK 并上传 Artifacts，不创建 Release；推送 `v*` tag 时额外自动发布到 GitHub Releases。
  - 注意：Debug 与 Release 包签名不同，互相覆盖安装前需先卸载旧包。
- 包内校验：CI 自动校验 APK 内含 `lib/arm64-v8a/libffmpeg_exec.so` 且不混入其他 CPU 架构目录。

### FFmpeg 自编译与预编译包

音频与部分特殊图片编解码由 `scripts/build_ffmpeg.sh` 从 FFmpeg **8.0.4** 官方源码交叉编译出的未修改独立可执行文件提供（开启 LAME、Opus、Vorbis、WebP、zlib，纯 LGPL 参数 `--disable-gpl --disable-nonfree --disable-version3 --disable-network`，16KB 页对齐，PIE 静态链接内部库）。

编译脚本位于 `.github/workflows/build-ffmpeg.yml`（`Build: FFmpeg Prebuilt`）。产物发布在本仓库固定 `ffmpeg-*` Release 中；主构建工作流下载时同时核对压缩包与可执行文件的固定 SHA256，再作为 `libffmpeg_exec.so` 打包进 APK 的 `jniLibs`，运行时从 `nativeLibraryDir` 通过子进程调用。

## 许可证与第三方组件

- Morph 自身代码与资源采用 **MIT + NO CLAUDE License (`MITNC-1.0`)**，见 [`LICENSE`](LICENSE)（`SPDX-License-Identifier: LicenseRef-MITNC-1.0`）：除 Anthropic, PBC 及其关联方、爬虫与模型流水线外，其他人均获得 MIT 风格的自由使用、修改与分发权限。
- 随应用分发的 FFmpeg 二进制保持上游 **LGPL-2.1+** 许可；外部依赖（LAME、Opus、Vorbis、WebP、zlib）与 Miuix（Apache-2.0）的许可说明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。FFmpeg 对应源码包链接与构建脚本均已在本仓库公开。
