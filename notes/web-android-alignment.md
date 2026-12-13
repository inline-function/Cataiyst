# Cataiyst Web → Android 对齐记录

> 2026-12-13。三个批次，每批次一次 Gradle 构建。验证环境与限制见末节。

## 批次一：UI 布局与全量动画

**动画基座** (`web/.../Motion.kt`)：wasm 版 Material3 不暴露 `MaterialTheme.motionScheme`（internal），
改用 Expressive 的 token 常量直接构造弹簧（参数取自 `ExpressiveMotionTokens` 反编译：
defaultSpatial 0.8/380、fastSpatial 0.6/800、slowSpatial 0.8/200、effects 1600/3800/800）。
`pressBounce` 修饰与 Android 同实现。

**转场动画矩阵**：页面切换（Navigation 的 `when` → `AnimatedContent`，1/5 宽、方向感知）、
标签/内容切换（入淡 160+横滑 210 1/10，出淡 120+横滑 170 1/12）、阅读↔编辑（md 胶囊切换，
220/180，方向镜像）、左右面板开关 `AnimatedVisibility`、右抽屉分页切换 `AnimatedContent`、
文件树/首页错峰入场（`index × 26ms` + 淡入 180 + 上滑 220 1/3）、toast notice（scaleIn 0.88 +
slideInVertically −1/3，2.8s 消失）、FindBar 开关钮（scale 1.04 + 三色动画）、符号栏显隐
（expandVertically 180/fadeIn 140；收缩 160/100）、按压回弹（0.965/标签 0.94/文件行 0.985）、
选中色动画（tween 160 近似 motionFast）。

**布局与交互**：顶栏撤销/重做接 `controller.undo()/redo()` + 禁用态 35% + 锁定时禁用；
菜单/面板钮打开时 tint primary；运行钮改 `onSurface`；笔/眼锁按文件 `inputLocks`，顶栏只切锁
不换页（md 换页完全归模式胶囊，修了 `EditorPane` 的 `onReadingChange = {}` 死回调和阅读页
胶囊 `onRead = {}`）；右抽屉分页条 `LazyRow` + 选中自动滚入；常驻面板左侧 28dp 圆角；
标签条 `LazyRow` + `animateItem` + ripple + 长按重排菜单（AlertDialog 左移/右移/关闭）。

## 批次二：编辑器能力接入

`EditorPane` 直接调用 `EditorSurface`（`CodeEditor.kt` 删除），接入：
- 补全：`DocumentWordsCompletion` 从 app 下沉到 `editor/commonMain`（`Dispatchers.IO` → `Default`，
  wasm 无 IO），app 改全限定引用
- 折叠 `blockSource = defaultBlockSource()`、选区菜单 `rememberSelectionActions(controller)`、
  md 交互 `rememberMarkdownActivations(controller)`（common 已有，直接传参）
- 查找高亮：FindBar 搬进 EditorPane 浮层，`onMatches` 回调把匹配列表传出，
  `FindHighlightSource`（@16%/38%）与基础 span 组合；查找命中移动光标即定位
- elasticCaret = true
- 快捷键：`onShortcut` chord 表（KeyMap 内核不含命令和弦，属 Android `ShortcutRegistry`）：
  Ctrl+Z/Ctrl+Shift+Z/Ctrl+Y/Ctrl+F（开查找）/Ctrl+S（强制保存 + toast）
- 长按菜单 `onMenuRequest = { selectionActions }`

## 批次三：工作区文件操作 + 现有 API 的深度功能

- `LocalApi`/`LocalApiClient` 加 `createEntry/deleteEntry/renameEntry`（服务端接口已在，
  见 `notes/local-server-api.md`）；示例项目降级为本地内存态操作
- `FileTreePanel` 长按弹文件操作菜单（新建文件/目录、重命名、删除，照 `WorkspacePage` 的
  FileAction 文案），NameDialog 共用输入框
- 标签持久化：`TabsStorage`（expect/actual，localStorage）存打开路径 + 活动标签，
  启动恢复（文件不存在的跳过，与 Android `OpenTabsSession` 同语义；只存路径不存文本）
- 冲突提示：自动保存改读-比-写；`savedTexts` 记录基准，磁盘变动时弹左下冲突条
  （`tertiaryContainer`，看磁盘版/采用磁盘/保留我的，入场按清单）
- 终端面板增强：命令输入行（Enter 提交 exec）+ 执行中状态脉冲（900ms 线性往返）

## 已知的对齐缺口（后续轮次，需先扩 Android `LocalServer`）

- Git 提交/分支操作（无 API）；LSP 诊断面板（无 API）；插件列表/管理（无列表 API）；
  项目搜索跳转（无 search API）
- `baseUrl` 硬编码 `127.0.0.1:8737`：电脑浏览器里指向电脑自己，看到的是示例项目降级

## 验证方法与环境限制

- **手机 Chrome（主验证通道）**：`http://127.0.0.1:8080/`，mcp 手机操控点击 + 截图 +
  视觉模型（`discovery-api.intern-ai.org.cn` Sage-A1.5）分析。已验证：首页、项目页、
  md 阅读/编辑切换、文件树打开、模式胶囊、长按文件树弹操作菜单（新建目录/新建文件/
  重命名/删除）、标签持久化（刷新后恢复活动标签与所在文件）、查找条（查找/替换/Aa/.*/
  导航按钮）、md 源码着色（标题/列表/围栏可见）
- **手机无障碍的两个已知局限**（桌面浏览器不受影响）：含 BasicTextField 的 AlertDialog
  （NameDialog）按钮不响应无障碍点击；编辑器内的 IME 输入与光标点击在无障碍模式下
  无法精确落点。两者均为 Compose canvas 在移动浏览器的无障碍集成边界，不是对齐缺口
- **电脑 Edge（真实浏览器）**：经 SSH `192.168.1.7`（functor，密钥 `~/.ssh/cataiyst_web`）；
  用户确认渲染正常。headless/CDP 自动化不可用，原因见下
- **本地 Chromium（proot，playwright + chromium-1255）不可用**：app wasm 与 DOM 挂载均正常
  （shadow DOM 内 canvas 1400×900 挂载成功），但 WebGL context 处于 lost 状态
  （`gl.getParameter(VERSION)` = null）——SwiftShader 在 proot 内无法为 Skiko 提供可用上下文，
  截图全白。协程本身走 `window.setTimeout`（非 JSPI），与渲染失败无关
- **Android 构建不可行**：本机无 Android SDK 时已安装（`/opt/android-sdk`，SDK 36 + NDK 27），
  但 AGP 的 aapt2 是 x86_64 二进制，arm64 proot 无法执行，`:app:assembleDebug` 在
  `processDebugResources` 失败。app 端改动仅一行 import 替换，风险极低
- 部署：`tools/serve-web.py`（python http.server，绑定 0.0.0.0:8080，`.wasm` 返
  `application/wasm`）；构建时临时用 `~/.gradle/init.d/init-mirror.gradle`（阿里云镜像），
  gradle wrapper 用腾讯镜像，均已保留

---

## 本机构建 APK（proot arm64）+ 电脑 adb 安装（2026-12-13）

AGP 8.13.2 自带的 aapt2 只有 x86_64，本机是 aarch64。解决方案：

1. 从 Termux 源（`https://packages.termux.dev/apt/termux-main/`，dl.termux.dev 直连超时）下载 `aapt2_16.0.0.4-4_aarch64.deb` 及其依赖（abseil-cpp、libprotobuf、fmt、libc++、libexpat、libpng、libzopfli、zlib），解压到 `/opt/aapt2-tx/{bin,lib}`。
2. proot 里 `/system` 已挂载（bionic linker 可用），二进制经 `LD_LIBRARY_PATH` 直接跑。
3. linker 会警告 `/linkerconfig/ld.config.txt` 缺失 → 建空文件 `/linkerconfig/ld.config.txt` 即可消除（AGP 会把 stderr 警告当致命错误）。
4. `gradle.properties`：`android.aapt2FromMavenOverride=/opt/aapt2-tx/bin/aapt2`（AGP 8.13 把它当**本地可执行文件路径**解析，不是 maven 坐标）。
5. `./gradlew :app:assembleDebug` 成功出 71MB debug apk。

安装到旧 vivo 手机（USB 接公司电脑）：
- 电脑下载 platform-tools（`dl.google.com/android/repository/platform-tools-latest-windows.zip`），scp apk 过去。
- vivo 安装会弹「继续安装」确认框且关不掉：`adb install` 后台跑，`adb shell uiautomator dump` 找到 `继续安装` 按钮坐标（约 (540,2082)），`adb shell input tap` 自动点。
- 最终：`am start -n com.cataiyst.app/com.cataiyst.app.MainActivity` 启动，首页渲染正常。
