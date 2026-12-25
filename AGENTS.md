# Morph 项目级 Agent 说明

本文件优先级高于全局 `AGENTS.md`，每次在本仓库工作时先读一遍。

## 1. 构建与验证（最重要）

- **禁止在用户本机执行任何 Android / Gradle 构建、编译或单元测试**，包括但不限于 `./gradlew`（含 `tasks`、`assemble*`、`test*`、`compile*`）、安装本地 Android SDK 平台包、本地运行 `kotlinc`。
- 本机只做纯静态检查：`git diff --check`、括号配对脚本、YAML / TOML / JSON 解析、`bash -n`、Python `ast.parse` 等不触发编译的检查。
- **单元测试与编译验证一律交给 GitHub Actions**：
  - 推送分支会自动触发 `Build: Debug`（跑单元测试 + `arm64-v8a` Debug APK 构建与校验）。
  - 手动触发 `build-release.yml`（`gh workflow run build-release.yml --ref main`）只构建 Release 签名包并上传 Artifacts，**不会**创建 GitHub Release。
- 测试失败或编译报错时，用 `gh run list` / `gh run view --log` 查看日志修复，**不要为了排查而开启本机构建**。

## 2. 产物交付

- **不要把 CI Artifact 或 Release APK 下载到用户本机**，用户自行去 GitHub 下载安装。
- 构建完成后给出对应链接：
  - Actions 测试包：`https://github.com/YuleBest/morph/actions/runs/<run_id>` 及 Artifact 名称。
  - 正式发布：`https://github.com/YuleBest/morph/releases/tag/<tag>`。
- APK 包内结构（如 `lib/arm64-v8a/libffmpeg_exec.so`、无其他 ABI）一律在 CI 步骤中校验。

## 3. 仓库、包名与关键版本

- 远端仓库：`https://github.com/YuleBest/morph`（公开仓库），默认分支 `main`。
- 应用包名（`applicationId`）与 Kotlin 根包名均为 **`com.yule.morph`**。
- 技术栈：Kotlin `2.5.0`、AGP `9.4.1`、Gradle wrapper（见 `gradle/wrapper/gradle-wrapper.properties`）、JVM 21、Compose `1.13.0`（单套 **Material 3 Expressive** 界面，Miuix 已彻底移除）、`compileSdk 37.2`（`release(37) { minorApiLevel = 2 }`）、`targetSdk 37`、`minSdk 26`。
- **支持纯离线使用（默认本地离线，可选在线功能需用户主动发起）**：本地文件格式转换、压缩解压与常规单位换算 100% 离线运行、不上传用户文件，不加统计/广告/崩溃上报/自动检查更新。Manifest 声明 `INTERNET` 权限仅用于：① 用户主动发起的 BYOK AI 助手连接其自配 OpenAI 兼容接口（含模型可选的联网工具如 `exchange_rate` 汇率查询，受「禁用联网工具」开关约束，该开关只拦截联网工具、不拦截模型对话请求）；② 用户在换算页主动使用「汇率」功能且开启「联网工具展示」开关时，匿名请求免 Key 的 `https://api.frankfurter.dev`（只发送币种代码/日期等查询参数）；③ 换算页「地址经纬度」功能且开启「联网工具展示」开关时请求 `https://nominatim.openstreetmap.org`（带规范 User-Agent，客户端全局串行限流每秒最多 1 次 + 本地缓存，只发送输入的地址或经纬度）。绝不发送文件或个人隐私数据。所有 OkHttp 网络客户端实现放在 `agent` 包（`agent/net` 等）内。API Key 必须用 Android Keystore 加密存储，禁止明文落盘或写日志。文件选择用 Photo Picker / SAF，不申请多余存储权限（API 26–28 旧存储兼容除外）。

## 4. ABI、FFmpeg 与 CI 规则

- 首发只打 **`arm64-v8a`** 独立包：`app/build.gradle.kts` 读取 `-Pabi`（默认 `arm64-v8a`）。
- FFmpeg 采用**仓库自有 CI 编译的未修改静态可执行文件**，以 `libffmpeg_exec.so` 放进 `jniLibs/arm64-v8a/`，运行时从 `nativeLibraryDir` 用 `ProcessBuilder` 启动。
  - 编译脚本在 `scripts/build_ffmpeg.sh`、工作流 `.github/workflows/build-ffmpeg.yml`；固定上游版本与源码 `SHA256`，纯 LGPL 参数（`--disable-gpl --disable-nonfree --disable-network`）。
  - 编译产物发布在本仓库固定 `ffmpeg-*` Release 资产中（不进 git 源码树）；主构建下载并核对 SHA256。
  - `packaging.jniLibs.useLegacyPackaging = true` 必须保留，否则系统不会把可执行文件释放到磁盘。
- FFmpeg 本体保持上游 LGPL-2.1+ 授权；Morph 源码许可证为 `MITNC-1.0`（见 `LICENSE`）。修改分发或编译配置时同步更新 `THIRD_PARTY_NOTICES.md` 与应用内许可说明。

## 5. 签名与发版规范

- Release 签名由 GitHub Secrets 注入：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`；固定 Debug 签名用 `DEBUG_KEYSTORE_BASE64`。
- 本机密钥备份在 `~/.android/morph-release.jks`、`~/.android/morph-debug.jks`、`~/.android/morph-release.credentials.txt`（权限 600）。**绝不**把密钥、密码或 base64 内容写进仓库或日志。
- 递增 `versionName` / `versionCode`、打 `vX.Y.Z` annotated tag、推送 tag 和发布正式 Release 前**必须获得用户明确指令**（如“发 0.1.0”）。
- Release 构建保留 `isMinifyEnabled = true` / `isShrinkResources = true`，发版前确认混淆规则不破坏序列化与任务运行。
