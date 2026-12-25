# Morph

Morph 是一款**支持纯离线使用**（可选 BYOK AI 联网助手）的 Android 文件格式转换工具，使用 Kotlin、Jetpack Compose 与 Material 3 Expressive 构建，内置 Google Sans Flex 可变字体与 Monet 动态取色。

## 使用方式：少选工具，多给文件

1. **搜索框直达**：首页顶部搜索框支持按格式后缀或中文功能名搜索（例如 `mp3`、`pdf`、`ico`、`苹果图标`、`字幕`），点一下结果直接选文件转换。
2. **一键自动识别与推荐**：点击「选文件自动推荐」或「相册选图」（也支持从其他 App 系统**分享 → Morph** 导入任意文件）：
   - Morph 读取文件头魔数与 ZIP 内部结构自动判断**真实格式**（例如把 `.jpg` 改名为 `.png` 也能认出 JPEG），并与「按后缀推测」区分显示。
   - 自动推荐 3–6 个最常用目标格式胶囊，下方也可展开「全部可用目标格式」下拉任选。
   - 如果识别有误，每个文件卡片右侧点 **「修改」** 即可手动指定源格式（或恢复自动识别），修改后推荐目标会自动刷新。
3. **后台队列**：任务在前台服务离线执行，支持并发数调节（1–4，默认 2）、取消、失败重试、打开与分享产物。同名文件自动追加 `(1)`，绝不覆盖。

## 当前支持的转换方向

- **音频**（输出）：MP3、M4A (AAC)、FLAC、WAV 16-bit、WAV 24-bit 高解析、OGG (Vorbis)、OPUS、ALAC 苹果无损、AAC 裸流 (.aac)、AC3、WMA、AIFF。可调码率（有损）、采样率、声道。输入由 FFmpeg 解码，支持视频提取音轨以及 APE / WavPack / TTA / DSD / AC3 等常见解码格式。
- **图片**（输出）：JPG、PNG、WebP、BMP、TIFF、ICO（16–256 多尺寸）、ICNS（16–1024 多尺寸苹果图标）、TGA、PCX、QOI、SGI。支持质量与最长边尺寸调整、EXIF 方向纠正；HEIC 输入需 Android 10+，AVIF 输入需 Android 12+。冷门格式（TGA/PCX/QOI/SGI 等）保存到 `Download/Morph`。
- **动图与视频小工具**：视频转 GIF、视频按间隔抽帧打包 ZIP、GIF ↔ 动态 WebP / APNG、APNG → GIF、GIF 逐帧导出 ZIP、图片序列合成 GIF 或 APNG。
- **PDF**：多张图片合成多页 PDF（A4 或贴合原图、边距可调）；PDF 按页码范围（如 `1-3,5`）渲染为高清 PNG/JPG（打包 ZIP 或逐张入相册）。带密码加密的 PDF 不支持直接转换。
- **表格与 Word 文本提取**（零重型依赖，自写安全 XML/ZIP 解析）：
  - `XLSX → CSV`（多 sheet 自动打包 ZIP，UTF-8 带 BOM 方便 Excel 直接打开；日期等样式数字按原始数值导出）
  - `CSV / TSV → XLSX`（单元格按文本写入，避免长编号精度丢失）
  - `DOCX → TXT / Markdown`（提取段落、标题层级与表格文字，不含嵌入图片与复杂排版）
- **字幕与歌词**：`SRT / VTT / ASS / LRC / SMI / TTML / MicroDVD (.sub)` 互转，支持 UTF-8 / UTF-16 / GB18030 编码识别并统一输出 UTF-8，可清理样式特效标签。
- **SVG 矢量工具**：`SVG ↔ SVGZ`、`SVG → 高清 PNG`、`SVG → 矢量 PDF`。
- **第二批新增**：
  - **电子书**：`EPUB` 读写、`FB2` 读取、`TXT / HTML / Markdown ↔ EPUB`（生成合规 EPUB 2，首条目 STORED mimetype）、无 DRM 的 PalmDOC `MOBI` 提取文本（Huff/CDIC 高级压缩与 DRM 文件不支持）。
  - **漫画**：`CBZ / 图片 ZIP → PDF`（文件名自然排序）、`PDF → CBZ`。
  - **PDF 整理**（PDFBox-Android，本地保留矢量清晰度）：**合并多个 PDF**、**按页码范围提取页面**。带密码加密的 PDF 不支持。
  - **压缩包**：任意文件打包为 `ZIP / 7Z / TAR / TAR.GZ`；解压 `ZIP / 7Z / RAR / TAR / TAR.GZ / GZ`（多文件自动存入 `Download/Morph/<压缩包名>/` 子目录，带防 Zip-Slip 与解压总量预算保护；加密 ZIP / 加密 RAR 不支持）。
  - **调色板**：`GIMP GPL / PAL（RIFF/JASC）/ Adobe ACT` 互转，输出 `HEX 列表 / JSON / 色卡 PNG 图片`（ACT 输出最多 256 色）。
  - **播放列表**：`M3U (含 M3U8) / PLS / XSPF` 互转（统一 UTF-8）。
  - **文本与数据**：`Markdown → HTML / 纯文本`、`HTML → Markdown / 纯文本`、`CSV / TSV ↔ JSON`、`JSON ↔ YAML`（YAML 使用 `SafeConstructor` 安全解析）。

## BYOK AI 助手（可选联网功能）

- 入口在首页「功能区」顶部「AI 助手」卡片；密钥、服务商模板、Base URL 与模型名在「设置 → AI 助手（BYOK）」中配置。
- API Key 通过 Android Keystore AES-GCM 加密保存在本机；支持 DeepSeek、Kimi、通义千问、智谱、OpenAI、OpenRouter、硅基流动及自定义 OpenAI 兼容接口（`/chat/completions` + 工具调用）。
- 工具链桥接现有能力：魔数识别源格式（`InputInspector`）、目标预设兼容与参数规格（`TargetCatalog` / `PresetOptionsSpec`）、共享任务工厂（`ConversionTaskFactory`）、后台转换队列（`TaskQueueRepository`）与纯 Kotlin 单位/进制/时间换算（`UnitConverter`）。默认只发送元数据与对话文字，不上传原始文件二进制。
- 支持方案确认卡（可一键让 AI 按预检错误自动修正）、拒绝理由回喂、`ask_user` 选项问答、运行中插话排队、重复批次防失控收尾、审批状态持久化恢复；内置 14 个工具（含 `calculate` 强制算术验算、`deliver_files` 底部交付托盘、`get_task_status` 状态查询与 `cancel_tasks` 取消）；聊天气泡采用 Mike Penz Markdown Renderer 原生渲染（默认不加载远程图片），可在设置中开启自动执行或一键「禁用联网工具」（不影响模型对话）。

## 多文件单独目标与任务筛选

- 多选文件进入配置页后，默认所有文件跟随顶部「批量统一目标」。点每个文件卡片上的 **「改目标」** 可以只为当前文件选择推荐目标或其他兼容目标，支持混合格式各转各的；点「全部统一」一键恢复一致。
- 任务页提供 **状态筛选 + 格式筛选**（格式胶囊按当前任务中实际出现的目标格式动态生成，如 MP3 / PDF / CSV / ZIP）。

## 默认保存位置与权限

- 音频 → 系统音乐库 `Music/Morph`；常见图片 → 相册 `Pictures/Morph`；TIFF / ICO / ICNS / PDF / ZIP / 文本表格 / SVG 文件等 → `Download/Morph`。设置中可统一改为 SAF 自定义输出目录。
- **默认纯离线、可选联网功能**：本地文件转换、解压与常规单位换算不依赖网络。声明 `INTERNET` 权限仅用于用户主动发起的两类在线功能：① 可选「Morph Agent（BYOK）」连接用户自配模型接口（以及模型调用的汇率等联网工具，可在设置中开启「禁用联网工具」（只拦工具不拦对话）或关闭「联网工具展示」）；② 换算页在线查询「汇率」（Frankfurter `api.frankfurter.dev`）与「地址经纬度」（OpenStreetMap `nominatim.openstreetmap.org`，全局每秒限 1 次限流 + 缓存），只传币种/日期或输入的地址坐标，均可通过关闭「联网工具展示」一键隐藏。不上传原始文件到任何转换服务，无统计/广告/上报/自动更新。仅声明通知权限（Android 13+ 可选）、前台服务权限，以及旧版存储权限（仅 Android 8/9 写公共目录时需要，Android 10+ 使用 MediaStore/SAF 免存储权限）。

## 界面与构建

- 界面为单套 Material 3 Expressive：底栏含「转换 / 换算 / 任务 / 设置」四个 Tab；「换算」默认进入分类首屏，支持长度、面积、体积、重量、温度、速度、压强、功率、进制与时间戳/时间换算；设置页按「外观设置、首页布局、转换与输出、后台与通知、关于」拆分为独立二级页。最低 Android 8.0（API 26），仅 `arm64-v8a`。
- **不在本机执行 Android/Gradle 构建**：所有编译与单元测试由 GitHub Actions 执行（`Build: Debug`、`Build: Release`、`Build: FFmpeg Prebuilt`）。
- 内置 FFmpeg 8.0.4 由仓库脚本从官方源码编译为纯 LGPL 独立可执行文件（`libffmpeg_exec.so`，16KB 页对齐、PIE），通过固定 Release 预编译包分发并在 CI 核对 SHA256 后打包。
- 剩余格式规划与分级见 [`docs/BACKLOG.md`](docs/BACKLOG.md)。

## 许可证与第三方组件

- Morph 自身代码与资源：**MIT + NO CLAUDE License (`MITNC-1.0`)**（`LicenseRef-MITNC-1.0`），见 [`LICENSE`](LICENSE)。
- FFmpeg 二进制：上游 **LGPL-2.1+** 许可不变；LAME（LGPL-2.1+）、Opus/Vorbis/WebP（BSD-3-Clause）、zlib（Zlib License）；AndroidSVG、ZXing 为 **Apache-2.0**，Google Sans Flex 为 **OFL-1.1**。详见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
