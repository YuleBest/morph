# Morph

Morph 是一款面向 Android 的**纯本地离线**文件格式转换工具，使用 Kotlin、Jetpack Compose 与 [Miuix](https://github.com/compose-miuix-ui/miuix) 构建，UI 采用 HyperOS 4 Glass 视觉语言（`0.9.5-rc06`）。

## 特性与规划

- **纯离线**：不声明 `INTERNET` 权限，文件不离开设备。
- **音频转换**：MP3、WAV、FLAC、M4A（AAC）、OGG（Vorbis）、OPUS 输出，兼容常见音频输入格式；支持码率、采样率、声道设置。
- **图片转换**：JPG、PNG、WebP、BMP、TIFF 等互转（支持 HEIC 输入解码），尺寸缩放、质量压缩、EXIF 方向纠正，以及多尺寸 ICO、GIF → 动态 WebP、GIF → 逐帧序列、图片序列 → GIF。
- **HyperOS 4 Glass UI**：Miuix `0.9.5-rc06` 玻璃材质、超椭圆圆角与 Monet 主题；Android 13（API 33）及以上启用毛玻璃着色器效果，Android 8.0–12 自动使用降级材质。

## 构建方式

本项目**不在本地执行 Android/Gradle 构建**，所有单元测试、APK 编译与校验均由 GitHub Actions 完成：

- 推送分支 / PR / 手动运行 `Build: Debug`：运行单元测试并产出 `arm64-v8a` Debug APK Artifact。
- 手动运行 `Build: Release`（不推 tag）：产出正式签名的测试 APK Artifact，不创建 Release。
- 推送 `v*` tag：运行 `Build: Release` 并自动发布到 GitHub Releases。

### FFmpeg 说明

音频与部分特殊图片编解码由仓库内 CI 脚本（`scripts/build_ffmpeg.sh`）从 FFmpeg 官方源码编译出的**独立可执行文件**提供，作为 `libffmpeg_exec.so` 打包进 `lib/arm64-v8a/`，运行时通过子进程调用。

## 许可证与第三方组件

- Morph 自身代码与资源采用 **MIT + NO CLAUDE License (`MITNC-1.0`)**，见 [`LICENSE`](LICENSE)（`SPDX-License-Identifier: LicenseRef-MITNC-1.0`）。简单来说：除 Anthropic, PBC 及其关联方、爬虫与模型流水线外，其他人均获得 MIT 风格的自由使用、修改与分发权限。
- 随应用分发的 FFmpeg 二进制保持上游 **LGPL-2.1+** 许可；详细第三方声明与对应源码版本见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
