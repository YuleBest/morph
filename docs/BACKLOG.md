# Morph 格式扩展待办清单（Backlog）

本文件记录参考 `KnifeLemon/Filee` 整理后的剩余转换能力分级，供后续按优先级挑选实现。所有条目的前提是：**Morph 保持纯本地离线、不声明 `INTERNET` 权限、APK 仅 `arm64-v8a`（除非另行决策）**。

## 1. 第二批轻松可做（纯离线、技术路线清晰、工作量可控）

- 电子书基础文本互转：`EPUB ↔ TXT / HTML / Markdown / EPUB`、`FB2 ↔ EPUB/TXT`（ZIP + OPF + XHTML/XML 解析，纯 Kotlin 可控）。
- 漫画与相册：`CBZ → PDF`（ZIP 图片按序写入 PdfDocument）、`PDF → CBZ`。
- 老无 DRM `MOBI → TXT / EPUB`（仅输入侧文本提取：PalmDB 结构 + PalmDOC LZ77 解压；不含 Huff/CDIC 时可先提示不支持；不做 DRM 破解）。
- PDF 整理增强（需 `PDFBox-Android`，APK 增加约 10–15 MB）：**PDF 合并、按页码/每 N 页拆分、旋转/页码重排、加密码/解除已知密码、元数据清理**，配合真机测试验证。
- 压缩包常用项（`Commons Compress` + `xz-java`，APK 增加约 3–6 MB）：**ZIP 打包/解压（含密码解压）、7z 解压与打包、TAR / TAR.GZ / TAR.BZ2 / TAR.XZ 打包解压、RAR 仅解压**（`junrar`，注意 GPL 许可库单独合规标注）。必须做好防 Zip-Slip 路径穿越与大文件内存流式处理。
- 字幕扩展子集：`SAMI(.smi)`、`TTML`、`MicroDVD`（需提供帧率）、`SUB` 基础互转（复用 `SubtitleCodec` 的 `SubtitleCue` 中间模型即可快速增加）。
- 调色板工具：`PAL (RIFF/JASC) / GIMP GPL / Adobe ACT ↔ HEX 文本 / JSON / 色卡 PNG/SVG`（纯字节与文本，零包体）。
- 播放列表互转：`M3U / M3U8 / PLS / XSPF ↔ 其他列表格式`（纯文本/XML 解析，零包体）。
- 标记文本工具：`Markdown ↔ HTML`（`commonmark-java` 纯 Java 库）、`HTML → 纯文本`、`CSV ↔ JSON`、结构化 `JSON ↔ YAML`（`SnakeYAML` 纯 Java 库，复杂锚点/类型需有损映射说明）。
- 地理与办公简单数据：`GeoJSON / KML / GPX ↔ GeoJSON/CSV`（经纬度坐标文本解析）；`vCard (.vcf) ↔ CSV`（处理折行 folding 与 UTF-8）；`iCalendar (.ics) ↔ CSV` 基础事件字段。
- 3D 基础网格：`STL ↔ OBJ`（三角面片顶点读写，纯字节/文本，不含材质动画）。
- 音频小工具：`音频拼接合并`（FFmpeg `concat` 滤镜重编码，先统一采样率声道）、`音频裁剪区间`（`-ss`/`-to`）、`倍速变速不变调`（`atempo` 链）、`音量增益/响度标准化`（`loudnorm`）。
- 音频原音轨直拷（`-c:a copy`，不重编码秒转，如 AAC 音轨直封 M4A，需先探测编码类型匹配目标容器）。
- 更多现成 FFmpeg 原生编码格式（需先做宏确认或轻量扩展重编）：`CAF / AU` 音频容器、`PPM` 位图、`APNG` 首帧静态导出增强、JPEG 2000 codestream 试验支持。
- 邮件与网页文本：`EML / MHTML → HTML/TXT/附件 ZIP`（纯 MIME 解析，base64/quoted-printable 解码，图片内联 base64）。

## 2. 难做但有条件可做（需要专门权衡包体、原生库或许可）

- **视频全格式互转（H.264/H.265）**：
  - Media3 Transformer 系统硬编路线：包体仅加几 MB、速度快省电，但输出容器与编码器受芯片限制（基本 MP4/WebM），WebM 需机型支持。
  - FFmpeg 加 `libx264 / libx265 / libvpx` 路线：全容器输出自由，但需重编 FFmpeg 外部库，二进制增加约 30–50MB/ABI，且 `x264/x265` 为 **GPL** 许可，FFmpeg 二进制整体须按 GPL 附带对应源码与构建脚本分发（独立子进程调用下 Morph 自身源码许可可独立，但第三方声明必须写全）。
  - AV1 软编码在手机上速度极慢，不建议做软编输出。
- **HEIC / AVIF 硬编输出**：`androidx.heifwriter`（1.2.0 稳定版）调用系统硬编，代码量小，但依赖手机芯片存在 `video/hevc` / `video/av01` 编码器，必须做 `MediaCodecList` 能力检测并动态显示可用入口，AVIF 在不少手机上不可编。
- **相机 RAW 解码**（CR2/CR3/NEF/ARW/DNG → JPG/PNG）：FFmpeg 不支持相机 RAW，需交叉编译 LibRaw/dcraw C++ CLI 打包成 `libraw_exec.so` 走子进程（与 FFmpeg 相同模式），包体 +10–20MB，CR3 新压缩格式支持度受 LibRaw 版本限制。
- **OCR 文字识别**（图片/扫描 PDF → TXT/可搜索 PDF、蓝光 SUP 字幕识别）：需交叉编译 Tesseract C++ 及语言包，或打包离线 ML Kit / RapidOCR ONNX 模型（包体增加几十 MB，且 ML Kit 为非 OSI 许可需单独确认）；移动端内存与识别速度需实测。
- **Whisper 语音/视频转字幕（SRT/TXT）**：需交叉编译 whisper.cpp + 打包/下载模型。实用的多语言模型（small 约 460MB）体积与内存（常需 1–2GB RAM）开销大；tiny/base 中文识别质量有限。
- **图像处理扩展**：PSD 合并预览层导出（PSD 自带 composite image 区段，PackBits RLE 解压可自写，不保留图层）；TIFF 多页合成/读取增强；图片追踪矢量化（PNG → SVG 需交叉编译/移植 potrace C 算法）。
- **PDF 深度压缩 / 图片重采样**：扫描版 PDF 缩小体积，可用 PDFBox 图像对象替换或交叉编译 Ghostscript（后者难度大、桌面字体与资源硬编码路径坑多）。
- **字体互转**（TTF/OTF ↔ WOFF/WOFF2）：TTF↔WOFF 纯 zlib 可实现但字表校验和细节繁琐；WOFF2 必须接 Brotli 编码原生库（交叉编译 C `brotli`），CFF→TrueType 轮廓转换复杂（需 Type2 charstring 解释器）。
- **基础 DXF 二维预览导出**（DXF → PNG/SVG/PDF）：ASCII DXF 常见 Line/LwPolyline/Circle/Arc 图元可自写 Canvas 渲染，图块/填充/文字样式只能简化；DWG 二进制专有格式无纯 Java 开源成熟读写库，基本不建议自研。
- **glTF/GLB 场景转换或预览**：含节点层级、矩阵变换、材质与网格访问器，工作量较大；FBX/3DS/MDL 需交叉编译 Assimp C++ 库（包体与维护成本较高）。
- **Outlook `.msg` / `.pst` 邮件提取**：OLE2 复合文件与 PST NDB 分页结构复杂（Filee 专门写了数千行 C# 解析器），不建议优先做。
- **HWP / HWPX 与 XPS 解析/渲染**：Filee 依赖自研 `unhwp`（C++）与 `rhwp`（Rust 渲染器，存在非拉丁 shaping 与字体宽度局限）；移植到 Android 需处理交叉编译、字体资源与排版差异，投入很大。
- **HTML / MHTML 高保真静默转 PDF**：Android WebView 打印需弹系统打印 UI 才能另存 PDF，无法纯后台静默；自写 Canvas 排版仅支持极简单文本 HTML。

## 3. 不能做 / 不建议做（纯本地离线 Android 定位下）

- **RAR 压缩输出（创建 `.rar`）**：RAR 压缩算法是 RARLAB 专有授权未开源，开源压缩工具（包括 Filee）都只能解压 RAR、输出 ZIP/7Z/TAR。
- **受 DRM 保护的文件解密**：DRM AZW/KFX 电子书、带 DRM EPUB、iTunes 加密音频等，绕过版权保护明确不做。
- **EPS / PS / PostScript AI、PDF/A 标准认证转换**（Filee 依赖脚注 ¹ Ghostscript）：PostScript 解释器在 Android 端无轻量实现，交叉编译 Ghostscript 代价极高且手机端极冷门。
- **Pages / Numbers / Keynote / CDR / VSD / CGM / WPD / 老 DOC/XLS/PPT 高保真转 PDF 或互转**（Filee 脚注 ²，需下载 ~420MB、解压 1.3GB 的 LibreOffice）：纯离线 Android 无轻量替代。
- **LaTeX / Typst / reStructuredText / Org / AsciiDoc / DocBook / Textile / man / OPML 标记语言高质量互转**（Filee 脚注 ³，需下载 Pandoc ~42MB 桌面 Haskell 二进制）：无 Android 原生版本。Morph 只做轻量 Markdown/HTML/TXT 子集。
- **MOBI / AZW3 电子书生成输出、LIT / LRF / CHM / PDB 稀有电子书转换**（Filee 脚注 ⁴，需下载 Calibre ~300MB）：无 Android 离线轻量替代。
- **Windows 专属能力**：JPEG XR (`.jxr/.wdp` WIC 解码)、提取 `EXE/DLL` 程序图标、Windows `.FON` 位图字体逐尺寸拆分、鼠标拖拽悬浮圆盘、资源管理器右键菜单集成、后台自动监听文件夹转换（Android 后台限制不可靠）。
