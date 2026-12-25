<div align="center">

# Morph

**以 Morph Agent 为主打的 Android 智能格式转换工具。**  
一句话说出你的需求，剩下的交给 Agent 调用工具完成；不用 AI 时，它也是一套干净纯粹的本地格式转换与换算百宝箱。

**BYOK 自备密钥 · 支持纯离线使用 · Material 3 Expressive · 开源免费**

[![Release][release-badge]][release-url]
[![Downloads][downloads-badge]][downloads-url]
[![Android][android-badge]][release-url]
[![ABI][abi-badge]][release-url]
[![License][license-badge]][license-url]

<br>

[![Download APK][download-badge]][direct-apk-url]
[![All Releases][releases-btn-badge]][release-url]

[Morph Agent](#morph-agent主推功能) · [离线转换与换算](#离线转换与换算) · [界面与设计](#界面与设计) · [支持环境](#支持环境) · [下载与安装](#下载与安装) · [隐私与网络边界](#隐私与网络边界) · [构建](#构建与技术栈) · [常见问题](#常见问题) · [许可](#许可)

</div>

> [!TIP]
> **三步开始用 Morph Agent**：安装 APK → 在「设置 → AI 助手（BYOK）」填入你的接口地址与 API Key（或点「拉取模型」挑选候选模型）→ 点击底栏中间的 **Agent** 标签（或首页 Agent 卡片），直接用大白话下命令。密钥只经 Android Keystore 加密存在你自己的手机上。

## Morph Agent（主推功能）

传统转换工具要求用户自己挑格式、找预设、填参数、盯任务；**Morph Agent 把这些全部变成一句话的事**。它内置在你的手机里，通过工具调用（Tool Calling）直接驱动 Morph 的本地转换引擎、任务队列与计算能力——不是教你点哪里，而是真的替你做完并把文件交付到手上。

举个例子，你可以直接对它说：

| 你对 Morph Agent 说 | 它会自动完成 |
| --- | --- |
| 「把这几张图转成 WebP，质量 85，最后打包成一个加密 zip，密码 123456，文件名叫夏日旅行」 | 魔数识别图片真实格式 → 查预设与参数规格 → 本地预检方案 → 后台批量转 WebP → 等待完成 → 用密码加密打包 ZIP → 重命名交付文件 → 底部交付托盘呈现 |
| 「这个 PDF 先拆出第 2 到 5 页，再把每一页转成 JPG 放进相册」 | 多步链式编排：PDF 提取与转图分轮串行执行，自动把上一棒产物作为下一棒输入 |
| 「72 华氏度是多少摄氏度？今年 11 月 4 号 8:57 的时间戳是多少？」 | 先核实当前时间，再调用单位换算与时间戳工具精确计算，绝不凭模型记忆心算年份或数值 |
| 「查一下 100 美元现在大概合多少人民币」 | 调用汇率联网工具获取官方参考中间价并按 BigDecimal 精确算出金额；若你关了联网工具，它会提醒你去开启而不是编造汇率 |
| 「把刚才交付的封面图改成 `封面-定稿`，其他不用动」 | 通过重命名工具同时修改底层文件、任务记录与交付托盘条目，随后给你一份干净汇总 |

### 模型与接口：完全由你掌控（BYOK）

- **多服务商模板自由组合**：内置 DeepSeek、Kimi（月之暗面）、通义千问、智谱 GLM、OpenAI、OpenRouter、硅基流动 SiliconFlow 及自定义 OpenAI 兼容接口模板；支持任意 `https://` OpenAI 兼容网关（`/chat/completions` + `tools`）。
- **多档案并存、单选启用**：可以同时保存一套 DeepSeek、一套 Kimi（或自建网关），各自独立保存 Base URL、独立 Keystore 加密的 API Key、当前模型和候选模型列表；圆点单选切换当前启用的供应商，互不串 Key。
- **一键拉取模型、候选勾选**：填入 Base URL 和 Key 后一键请求 `/models` 并勾选要启用的候选模型。**拉不到 `/models` 也照样能用**——支持手动添加模型 ID；模型上下文长度、最大输出长度和思考档位会自动从接口返回或公开目录匿名补全（补全请求绝不携带 API Key）。
- **默认供应商与默认模型 + 多处快捷切换**：设置里可指定默认供应商与默认模型；对话左上角模型名区域可下拉切换候选模型或供应商，输入框上方「思考程度」芯片可随手换思考档位。
- **思考程度 / 上下文窗口 / 单次最大输出**：支持按模型设置思考强度、本地上下文裁剪预算与单次输出上限（OpenAI o/gpt-5 系列自动使用 `max_completion_tokens`），思考档位也可在输入区域直接切换。

### 17 个语义工具与可靠的执行闭环

Agent 工具注册表现有 **17 个工具**，分工清晰：

| 分类 | 工具 | 作用 |
| --- | --- | --- |
| 文件与方案 | `inspect_files`、`search_presets`、`get_preset_schema`、`validate_plan` | 识别文件魔数格式、搜索/查询目标预设参数范围与多文件规则、方案本地预检 |
| 转换执行与交付 | `submit_conversion_jobs`、`await_tasks`、`get_task_status`、`cancel_tasks`、`deliver_files`、`rename_delivered_file` | 提交后台队列、串行等待产物、查询/取消任务、底部托盘正式交付、重命名交付产物 |
| 换算、计算与时间 | `unit_convert`、`calculate`、`convert_base`、`convert_timestamp`、`get_current_time` | 12 类单位换算、数学表达式验算、2–36 进制与时间戳互转、获取真实当前日期时间（默认放行） |
| 联网工具 | `exchange_rate` | Frankfurter 参考汇率：最新/历史/时间序列/币种/数据源（带「需联网」标识与专属权限逻辑） |
| 人机协作 | `ask_user` | 关键方向拿不准时弹选项卡向你提问，拿到回答后继续 |

围绕工具调用做的一整套稳定性设计：

- **本地预检兜底与错误自修正**：模型提交的转换参数先在本地校验与夹紧范围，预检不过直接回喂结构化错误（不进入用户确认环节），支持「把预检错误发给 AI 自动修正」一键重试。
- **链式多步串行不抢跑**：产物引用支持 `f1`、`<taskId>`（自动展开全部产物）、`<taskId>:序号`，分轮串行提交与等待，未成功任务在预检阶段拦截。
- **强制验算与防幻觉时间**：数值换算/四则运算结果必须经工具验算（工具已返回的数字与简单清点枚举除外）；支持 `get_current_time` 获取真实时间，**间隔超过 30 分钟再次对话会自动向模型注入当前本地时间提示**（用户气泡不显示机器提示）。
- **可控审批与 HITL**：支持方案确认卡、自由拒绝理由回喂、`ask_user` 问答；待审批/待回答卡片独立显示在折叠过程卡之外，不会触发过程卡反复自动展开收起；支持运行中插话补充、防重复工具空转收尾与步数预算保护。
- **17 个工具全部支持三态权限管理**：每个工具都可单独设为 **默认放行 / 需要批准 / 默认拒绝**；设为「默认拒绝」的工具不会出现在模型工具列表中，硬调用也会被本地直接拦截。

### 提示词、对话界面与入口自定义

- **类 AGENTS.md 自定义提示词**：在设置里写一段你的个人规则（命名习惯、回答风格、质量偏好等），会在每轮对话的系统提示词最前面注入，对所有会话生效。
- **真流式 Markdown**：基于官方 `StreamingMarkdownState` 增量 AST 解析渲染，从第一个字到完成使用同一个渲染实例，不加载远程图片、结束后不换渲染器重排跳高。
- **时间线式过程展示**：思考与工具卡按发生顺序拆成多段，工具穿插在两段思考中间原位显示；模型中途说的话独立成块；每段思考可单独折叠/展开（默认展开可在设置调整）；过程段末尾显示总思考次数与工具调用次数汇总；思考过程默认折叠（可在设置改为默认展开）。
- **交付托盘**：默认折叠为一行格式汇总（如 `Agent 交付了 6 个 jpg 文件、1 个 mp3 文件`），点击平滑展开查看打开/分享卡片，只统计最新一轮交付。
- **多种入口随你搭配**：
  - **底栏 Tab**：底栏第 3 个正中位置有专属 **Agent** 标签（可在「AI 助手设置 → 在底栏显示入口」关闭，关闭后恢复 4 个标签）；
  - **首页卡片**：在「设置 → 首页布局」中与「功能区」拆开成独立块，可单独隐藏、恢复、调整排序；
  - **全屏模式**：从首页卡或设置按钮进入独立全屏会话页，支持多会话本地保存与历史切换。
- **可导出诊断日志**：右上角 `⋮` 支持复制 Markdown 或保存 `.md` / `.json` 日志，包含完整工具入参、返回与任务错误原因，**绝不包含 API Key**。

## 离线转换与换算

Morph Agent 的能力底座就是 Morph 这套强大的**纯本地离线转换引擎**。即使完全不配置 AI、拔掉网线，手动转换和所有常规工具依然完整可用。

### 文件格式转换能力

| 类别 | 能力概览 |
| --- | --- |
| 音频 | 输出 MP3 / M4A / FLAC / WAV 16/24-bit / OGG / OPUS / ALAC / AAC / AC3 / WMA / AIFF 等；可调码率、采样率、声道；支持视频提取音轨及 APE / WavPack / TTA / DSD 等解码输入 |
| 图片 | JPG / PNG / WebP / BMP / TIFF / ICO / ICNS（苹果图标）/ TGA / PCX / QOI / SGI 等；支持质量、最长边、EXIF 方向纠正、多尺寸图标打包 |
| 动图与视频小工具 | 视频转 GIF、视频抽帧打包 ZIP、GIF ↔ 动态 WebP / APNG、APNG → GIF、GIF 逐帧导出、图片序列合成 GIF / APNG |
| PDF 与漫画 | 图片合成 PDF（A4/原图贴合、边距）、PDF 按页码范围渲染高清图或打包 ZIP、多 PDF 合并与页面提取（PDFBox 保留矢量清晰度）、CBZ ↔ PDF |
| 表格与文档文本 | XLSX ↔ CSV（多 sheet 打 ZIP，UTF-8 BOM）、CSV/TSV → XLSX、DOCX → TXT/Markdown |
| 字幕与歌词 | SRT / VTT / ASS / LRC / SMI / TTML / MicroDVD 互转，自动识别 UTF-8/UTF-16/GB18030，可清理样式标签 |
| 压缩与解压 | 打包 ZIP（**支持密码加密 ZIP**）/ 7Z / TAR / TAR.GZ / TAR.XZ；解压 ZIP（**支持加密 ZIP**）/ 7Z / RAR / TAR / GZ / BZ2 / XZ / TAR.GZ 等；内置防 Zip-Slip 与大小预算保护；7z 等不支持密码格式会被明确拦截而不是悄悄忽略密码 |
| 其他工具 | SVG ↔ SVGZ / 高清 PNG / 矢量 PDF；电子书 EPUB 读写与 FB2/MOBI 文本提取；调色板 GPL/PAL/ACT ↔ HEX/JSON/色卡图；播放列表 M3U/PLS/XSPF；Markdown/HTML 与 CSV/JSON/YAML/TOML/XML/INI 数据互转；二维码生成与识码 |

**少选工具，多给文件的使用体验**：

- **智能识别真实格式**：读取文件头魔数与 ZIP 内部结构判断真实格式，扩展名被改名也能认出来，并与「按后缀推测」区分展示。
- **多文件各自为目标**：多选文件可批量统一目标，也可给单个文件「改目标」混合转换，或一键「全部统一」。
- **后台前台服务队列**：任务离线执行，并发数可调（1–4），支持取消、失败重试、状态与格式筛选；同名文件自动追加 `(1)` 绝不覆盖，多产物完整落盘记录。
- **导入与导出自由**：支持 Photo Picker / 系统文件选择器（SAF），也支持从其他 App「分享 → Morph」直接导入文件；输出默认按类别存入 `Music/Morph`、`Pictures/Morph`、`Download/Morph`，也可改为 SAF 自定义目录。

### 换算专区

| 类型 | 覆盖内容 | 网络需求 |
| --- | --- | --- |
| 常规物理量单位 | 长度、面积、体积、重量、温度、速度、压强、功率 | 100% 离线 |
| 数字与编码工具 | 2–36 进制互转（支持超大整数）、Unix 秒/毫秒与日期时间互转（本地时区/UTC） | 100% 离线 |
| 经纬度坐标系 | WGS84 / CGCS2000 / GCJ-02（火星）/ BD-09（百度）四系实时对照互转（精确迭代逆算） | 100% 离线 |
| B站编号 | AV 号 ↔ BV 号互转（新版 Base58 混淆算法），支持直接粘贴 B站链接提取编号 | 100% 离线 |
| 色码互转 | HEX / RGB / HSL / HSV / CMYK 实时同步，内置 144 色 Material 色板直接点选 | 100% 离线 |
| 汇率换算 | Frankfurter 最新/历史/时间序列折线图/来源直查/币种与央行数据源目录 | 在线（需联网展示开启） |
| 地址经纬度 | OpenStreetMap Nominatim 地址 ↔ 经纬度，全局每秒限 1 次请求 + 本地缓存 | 在线（需联网展示开启） |

## 界面与设计

- **Material 3 Expressive 单套设计**：统一的圆角分段控件、弹性动效与清晰层级；内置 Google Sans Flex 可变字体，支持系统字体或自定义 TTF 字体，支持等宽字体独立配置。
- **个性化外观**：Monet 壁纸动态取色或自选种子色与色板风格（TonalSpot / Vibrant / Expressive / Neutral）；**纯黑背景**开关在深色模式下让页面底色变为纯黑 `#000000` 而保持卡片原有色阶；外观明暗可跟随系统或手动切换。
- **自定义首页与手势动效**：首页区块可排序、隐藏与恢复，功能区与 Agent 入口独立管理；设置二级页平滑推入过渡；支持可开关的**预测性返回动画**（或切回普通滑动过渡）。
- **沉浸式 Agent 浏览**：可选择在浏览对话时平滑收起顶栏与输入区域（可单独勾选收起哪一项），顶栏与输入框悬浮覆盖不留空隙；历史/新建/设置图标化排布。

## 支持环境

| 项目 | 要求 |
| --- | --- |
| 最低 Android 版本 | Android 8.0（API 26） |
| 目标系统 | targetSdk 37（支持 Android 最新特性与适配） |
| CPU 架构（ABI） | `arm64-v8a`（现代 64 位 ARM 手机均适用） |
| 权限原则 | 不申请全量存储权限（API 26–28 旧存储兼容除外），文件读写走 Photo Picker / SAF 或系统 MediaStore |

## 下载与安装

- **正式版（推荐）**：前往 [**Releases 页面**](https://github.com/YuleBest/morph/releases/latest)，下载正式签名附件 **`morph-arm64-v8a-release.apk`**。也可点击页首「Download APK」按钮直接下载最新正式包。
- **测试版（Debug）**：在 [Actions](https://github.com/YuleBest/morph/actions/workflows/build-debug.yml) 最新成功的 `Build: Debug` 运行页下载以 `morph-debug-` 开头的 Artifact（固定 Debug 签名，仅供测试）。

> [!WARNING]
> 正式 Release 签名与 Debug 测试包签名不同，两种包之间直接覆盖安装会提示签名冲突，需先卸载旧包再安装新包（卸载会清除本地会话配置，请先导出需要的日志或记录 Key）。Release 版本含正式密钥签名，切勿从不明来源下载他人重打包的 APK。

## 隐私与网络边界

Morph 坚持「**默认纯离线，联网由你主动发起且可随时关闭**」：没有统计、没有广告、没有崩溃上报、没有自动检查更新，也绝不会把你的文件上传到任何在线转换网站。

| 行为 | 是否联网 | 发送的数据 |
| --- | --- | --- |
| 手动文件转换、解压、加密 ZIP、常规单位/坐标/色码/AV-BV 换算 | 否 | 不发起任何网络请求，原始文件不出本机 |
| Morph Agent 对话与模型推理（BYOK） | 是（你主动发消息时） | 只向你自配的模型 Base URL 发送对话文字、文件名/格式/大小等元数据、工具返回结果；**不上传原始文件二进制**；Key 用 Keystore AES-GCM 加密存本机 |
| 一键拉取模型（`/models`）与参数补全 | 是（你点击拉取时） | 带 Key 请求你填写的服务商 `/models`；公开参数目录（models.dev / OpenRouter）只做**匿名**查询，不带 Key |
| 在线汇率查询（换算页或 Agent `exchange_rate`） | 是 | 匿名请求 `api.frankfurter.dev`，仅传币种代码、日期等查询参数 |
| 在线地址经纬度查询 | 是 | 请求 `nominatim.openstreetmap.org`，仅传你输入的地址或坐标；全局限流每秒最多 1 次并带规范 User-Agent |

- **「禁用联网工具」开关**：开启后**不影响与模型的文字对话**，只拦截汇率等联网工具并让模型提醒你去开启联网。
- **「联网工具展示」开关**：关闭后不展示在线汇率/地址经纬度等在线功能，也不在权限列表和模型工具列表中展示联网工具。
- **Agent 入口显隐独立控制**：底栏的 Agent Tab 由「AI 助手设置 → 在底栏显示入口」控制；首页的 Agent 卡片由「首页布局」单独隐藏或移动，两者不受「联网工具展示」影响。

## 构建与技术栈

- **技术栈**：Kotlin `2.5.0`、JDK 21、Jetpack Compose `1.13`（Material 3 Expressive）、AGP `9.4.1`、`minSdk 26` / `targetSdk 37` / `compileSdk 37.2`。
- **网络与序列化**：OkHttp `4.12.0`（网络客户端统一放在 `agent` 包内）、`kotlinx.serialization`。
- **本地编解码与格式处理**：自编译未修改 FFmpeg `8.0.4`（纯 LGPL 参数编译的独立子进程可执行文件 `libffmpeg_exec.so`，以 `jniLibs` 方式释放并由 `ProcessBuilder` 独立进程调用，不静态/动态链接进 App 进程，固定版本与源码 SHA256 校验）；PDFBox-Android、Apache Commons Compress、Zip4j、XZ for Java、Junrar、ZXing、AndroidSVG 等。
- **Markdown 渲染**：Mike Penz `multiplatform-markdown-renderer`（含官方流式 `StreamingMarkdownState` 增量解析，默认不加载远程图片）。
- **FFmpeg 源码与构建脚本**：见 [`scripts/build_ffmpeg.sh`](scripts/build_ffmpeg.sh) 与 `.github/workflows/build-ffmpeg.yml`，预编译包附 `BUILD_INFO.txt` 与许可证文本。

### CI 构建与发布

本仓库约定编译与单元测试统一交由 GitHub Actions 执行（本机不做 Android/Gradle 构建）：

| 工作流 | 作用 |
| --- | --- |
| `Build: Debug` | 跑全量纯 JVM 单元测试并构建 `arm64-v8a` Debug APK，上传测试 XML 与测试包 Artifact |
| `Build: Release` | 手动触发时只产出正式签名 APK Artifact；推送 `v*` tag 时自动跑单测、签名构建、创建 GitHub Release 并上传 APK |
| `Build: FFmpeg Prebuilt` | 按固定源码版本与 SHA256 编译纯 LGPL FFmpeg 并发布预编译 Release 包 |

Agent 架构与仓库开发规范详见 [`AGENTS.md`](AGENTS.md)，后续格式规划见 [`docs/BACKLOG.md`](docs/BACKLOG.md)。

## 常见问题

**Q：不填 API Key、完全不联网，能用 Morph 吗？**  
A：完全可以。本地格式转换、解压、加密 ZIP 打包、单位/坐标/色码/AV-BV 换算等核心功能 100% 离线可用，不需要注册账号或填 Key。

**Q：我的 API Key 安全吗？会上传到开发者服务器吗？**  
A：Morph 没有任何自建中转服务器。API Key 通过 Android Keystore 硬件/TEE 支持的 AES-GCM 密钥加密后保存在本机私有目录，不会明文落盘或写进日志；模型请求只发往你自己填写的 Base URL。

**Q：服务商没开放 `/models` 接口，是不是就不能用了？**  
A：不是。拉取列表失败时设置页会提示但仍允许你手动填写模型 ID 并加入候选，也可以一键从公开目录补全它的上下文、输出与思考参数。能否使用只取决于该接口是否支持 `/chat/completions` 与工具调用。

**Q：为什么我让 AI 给压缩包设密码，7Z 或 TAR 没加上？**  
A：目前只有 **ZIP** 打包支持密码加密（ZipCrypto，Windows/macOS 与系统解压器都兼容）。给 `pack_7z` 等预设传密码会被预检明确拦截并提示改用「打包 ZIP」，避免悄悄产出不带密码的包。

**Q：怎么把别人遇到的 Agent 问题准确反馈给作者？**  
A：在对话页右上角 `⋮` 选择「复制 Markdown 日志」或「保存 Markdown 日志 (.md)」，直接发给开发者即可。日志包含工具调用入参、返回和后台任务报错原因，且不含你的 API Key。

## 致谢

- 音视频编解码与本地媒体处理：[FFmpeg](https://ffmpeg.org/) 及其生态（LAME、Opus、Vorbis、WebP 等）
- 文档与压缩处理：[PDFBox-Android](https://github.com/TomRoush/PdfBox-Android)、[Apache Commons Compress](https://commons.apache.org/proper/commons-compress/)、[Zip4j](https://github.com/srikanth-lingala/zip4j)、[XZ for Java](https://tukaani.org/xz/java.html)、[Junrar](https://github.com/junrar/junrar)
- Markdown 渲染：[Mike Penz Multiplatform Markdown Renderer](https://github.com/mikepenz/multiplatform-markdown-renderer) 与 [JetBrains Markdown](https://github.com/JetBrains/markdown)
- 网络、序列化与识码：[OkHttp](https://square.github.io/okhttp/)、[kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization)、[ZXing](https://github.com/zxing/zxing)、[AndroidSVG](https://github.com/BigBadaboom/androidsvg)
- 在线数据接口：[Frankfurter](https://frankfurter.dev/)（央行/官方参考汇率）、[OpenStreetMap Nominatim](https://nominatim.org/)（地图数据 © OpenStreetMap contributors，ODbL 1.0）
- 内置可变字体：[Google Sans Flex](https://github.com/google/fonts/tree/main/ofl/googlesansflex)

## 许可

- Morph 应用自身源码与资源采用 **MIT + NO CLAUDE License（`MITNC-1.0` / `LicenseRef-MITNC-1.0`）**，详见 [`LICENSE`](LICENSE)。
- 内置 FFmpeg 独立二进制保持上游 **LGPL-2.1+** 许可不变；其余第三方组件与字体许可详见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)，也可在应用内「设置 → 关于 Morph」查看摘要。

[release-badge]: https://img.shields.io/github/v/release/YuleBest/morph?label=Release
[downloads-badge]: https://img.shields.io/github/downloads/YuleBest/morph/total?label=Downloads
[release-url]: https://github.com/YuleBest/morph/releases/latest
[downloads-url]: https://github.com/YuleBest/morph/releases
[android-badge]: https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white
[abi-badge]: https://img.shields.io/badge/ABI-arm64--v8a-6750A4
[license-badge]: https://img.shields.io/badge/License-MITNC--1.0-blue
[license-url]: LICENSE
[download-badge]: https://img.shields.io/badge/%E7%AB%8B%E5%8D%B3%E4%B8%8B%E8%BD%BD%20APK-morph--arm64--v8a--release.apk-6750A4?style=for-the-badge&logo=android&logoColor=white
[direct-apk-url]: https://github.com/YuleBest/morph/releases/latest/download/morph-arm64-v8a-release.apk
[releases-btn-badge]: https://img.shields.io/badge/%E5%85%A8%E9%83%A8%E7%89%88%E6%9C%AC-GitHub%20Releases-2DA44E?style=for-the-badge
