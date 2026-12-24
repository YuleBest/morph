# 第三方组件声明（Third-Party Notices）

Morph 应用自身代码依据根目录 `LICENSE`（MIT + NO CLAUDE License, `MITNC-1.0`）授权。以下第三方组件保持各自原始许可证：

## FFmpeg（独立子进程二进制）

- 上游项目：https://ffmpeg.org/
- 许可证：**GNU Lesser General Public License v2.1 or later（LGPL-2.1+）**。编译参数包含 `--disable-gpl --disable-nonfree --disable-network`，不启用 GPL 许可组件。
- 集成方式：Morph 将 FFmpeg 官方源码编译出的**未修改**独立可执行文件（打包名为 `libffmpeg_exec.so`）放入 APK `lib/arm64-v8a/`，运行时在独立操作系统进程中调用，不做静态或动态库链接，也不修改 FFmpeg 源码。
- 固定版本、外部依赖与源码哈希：见 `scripts/build_ffmpeg.sh` 与对应的 `ffmpeg-*` GitHub Release 说明。所有外部库源码包在编译时从官方地址下载并校验 SHA256。
- 外部音频/图像依赖许可：
  - LAME（`libmp3lame`）：LGPL-2.1+
  - libopus：BSD 3-Clause
  - libvorbis：BSD 3-Clause
  - libwebp：BSD 3-Clause
  - zlib：Zlib License

## Miuix

- 项目：https://github.com/compose-miuix-ui/miuix
- 许可证：Apache License 2.0

## AndroidSVG

- 库：`com.caverock:androidsvg-aar:1.4`（用于本地 SVG 矢量图解析与渲染）
- 项目：https://github.com/BigBadaboom/androidsvg
- 许可证：Apache License 2.0

## AndroidX / Jetpack Compose / Kotlin

- 项目：https://developer.android.com/ 、https://kotlinlang.org/
- 许可证：Apache License 2.0
