# 第三方组件声明（Third-Party Notices）

Morph 应用自身代码依据根目录 `LICENSE`（MIT + NO CLAUDE License, `MITNC-1.0`）授权。以下第三方组件保持各自原始许可证：

## FFmpeg（独立子进程二进制）

- 上游项目：https://ffmpeg.org/
- 许可证：**GNU Lesser General Public License v2.1 or later（LGPL-2.1+）**。编译参数包含 `--disable-gpl --disable-nonfree --disable-version3 --disable-network`。
- 集成方式：Morph 将 FFmpeg 官方源码编译出的**未修改**独立可执行文件（打包名为 `libffmpeg_exec.so`）放入 APK `lib/arm64-v8a/`，运行时在独立操作系统进程中调用，不做静态或动态链接，也不修改 FFmpeg 源码。
- 固定版本与源码哈希：FFmpeg `8.0.4`（SHA256 `4ac09a40b68b0d5328c195b264ed92021d821bfc26dfba80c3be25c47aec2e3a`），脚本见 `scripts/build_ffmpeg.sh`，预编译包内附 `BUILD_INFO.txt` 与许可证文本。对应源码：https://ffmpeg.org/releases/ffmpeg-8.0.4.tar.xz 。
- 外部编译依赖：
  - LAME（`libmp3lame`）：LGPL-2.1+
  - libopus、libogg、libvorbis：BSD 3-Clause
  - libwebp：BSD 3-Clause
  - zlib：Zlib License

## Java 第三方库（本地处理与可选 BYOK 联网）

- **AndroidX Compose Material 3 / Material Icons**（`androidx.compose.material3:material3`、`androidx.compose.material:material-icons-extended`，Material 3 Expressive 界面主题）：Apache License 2.0
- **MaterialKolor**（`com.materialkolor:material-color-utilities:6.1.0`，Material 种子色色板计算）：MIT License + 上游 Material Color Utilities Apache License 2.0 — https://github.com/jordond/materialkolor
- **AndroidX / Jetpack Compose / Kotlin**（含 `androidx.documentfile`、`androidx.exifinterface`）：Apache License 2.0
- **AndroidSVG**（`com.caverock:androidsvg-aar:1.4`）：Apache License 2.0 — https://github.com/BigBadaboom/androidsvg
- **Apache PDFBox Android**（`com.tom-roush:pdfbox-android:2.0.27.0`，用于本地 PDF 合并与页面提取；未打包其 BouncyCastle 加密依赖）：Apache License 2.0 — https://github.com/TomRoush/PdfBox-Android
- **Apache Commons Compress**（`org.apache.commons:commons-compress:1.21`）：Apache License 2.0 — https://commons.apache.org/proper/commons-compress/
- **Zip4j**（`net.lingala.zip4j:zip4j:2.11.5`，用于密码加密 ZIP 打包与加密 ZIP 解压）：Apache License 2.0 — https://github.com/srikanth-lingala/zip4j
- **XZ for Java**（`org.tukaani:xz:1.10`）：Public Domain / 0BSD — https://tukaani.org/xz/java.html
- **Junrar**（`com.github.junrar:junrar:7.5.5`，仅用于 RAR 解压）：**UnRar License**（UnRAR 自由源代码许可：可免费用于处理 RAR 压缩包，但不得用于开发 RAR 兼容压缩算法）— https://github.com/junrar/junrar/blob/master/LICENSE
- **CommonMark Java**（`org.commonmark:commonmark:0.33.0`）：BSD 2-Clause — https://github.com/commonmark/commonmark-java
- **jsoup**（`org.jsoup:jsoup:1.24.1`）：MIT License — https://jsoup.org/
- **SnakeYAML**（`org.yaml:snakeyaml:2.7`，使用 `SafeConstructor` 解析）：Apache License 2.0 — https://bitbucket.org/snakeyaml/snakeyaml
- **kotlinx.serialization**：Apache License 2.0
- **Google Sans Flex**（内置可变字体文件 `app/src/main/res/font/google_sans_flex.ttf`，来自 Google Fonts 官方仓库 `ofl/googlesansflex`，未修改原版 TTF；许可证文本随包置于 `assets/fonts/GoogleSansFlex-OFL.txt`）：**SIL Open Font License 1.1** — https://github.com/google/fonts/tree/main/ofl/googlesansflex
- **ZXing Core**（`com.google.zxing:core:3.5.3`，用于本地二维码生成与图片识码，纯 Java 无联网）：Apache License 2.0 — https://github.com/zxing/zxing
- **OkHttp**（`com.squareup.okhttp3:okhttp:4.12.0`，用于可选 BYOK AI 助手连接用户自配的模型接口/模型目录拉取，以及换算页汇率查询（api.frankfurter.dev））及其传递依赖 **Okio**：Apache License 2.0 — https://square.github.io/okhttp/
- **Multiplatform Markdown Renderer**（`com.mikepenz:multiplatform-markdown-renderer-m3:0.46.0`，用于 AI 助手聊天气泡的 Markdown 原生 Compose 渲染；默认不加载远程图片）及其 Markdown 解析依赖 **JetBrains Markdown**（`org.jetbrains:markdown`）：Apache License 2.0 — https://github.com/mikepenz/multiplatform-markdown-renderer · https://github.com/JetBrains/markdown

## 在线数据接口归属

- **OpenStreetMap Nominatim**（换算页「地址经纬度」功能与可选逆地理查询使用）：地图数据 © OpenStreetMap contributors，依据 **Open Database License (ODbL 1.0)** 提供（https://www.openstreetmap.org/copyright）。应用内结果卡片已展示归属说明。
