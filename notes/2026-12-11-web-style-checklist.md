# Cataiyst 风格清单（Android → Web 协调）

> 来源：Android 端现行实现。主题色唯一定义在 `app/.../Visuals.kt` 的 `CataiystColorScheme()`；
> 间距 token 为同文件 `Ui` 对象；编辑器样式在 `editor/.../EditorStyle.kt`，色值映射在
> `Visuals.kt` 的 `editorStyle()`。约定：业务代码只引用语义角色，不直接写死 hex；
> Web 端应一一对应 CSS 变量（`--c-*`），不要在组件里写裸色值。

## 1. 设计原则（先抄结论）

1. **固定品牌色，不跟随系统壁纸取色**：玫红主色 `primary` + 橙红 `error`。理由写在代码里：
   两者同在色轮上，唯一同时出现错误与强调的界面必须仍可读（`Visuals.kt:77-84`）。
2. **状态色承担语义**，禁止硬编码颜色散落各屏。例外只有命名过的状态色（成功/运行/警告/插件蓝/diff 绿）。
3. **顶栏与右抽屉分页条：纯图标、无小字**（已有大标题，不重复信息）。图标按钮下不挂文字。
4. **分页条图标：底卡放大而非图标贴边**——40dp 圆角底卡 + 24dp 图标；间隙 2dp。
   分页条内边距不要压到 2dp（已否决，会显得图标贴边发丑）。
5. **一屏只允许一个醒目色块**，其余状态用 3–4dp 的短条/细条表达（`AccentBar` 4dp 全高条、
   `ToneBar` 3×14dp 短条），不要整块上色。
6. **文件图标**：折角纸面 + 大写扩展名角标（≤4 字）+ 类别色；脏状态优先于类别色。
7. **浮层一块不透明底板**；顶栏阅读模式是“锁输入”不是换页（见 §7）。

## 2. 色板（M3 color roles，两套固定方案）

深色（默认主视觉）：

| Role | Hex | Role | Hex |
|---|---|---|---|
| primary | `#FF5C8A` | onPrimary | `#3E001D` |
| primaryContainer | `#7C1348` | onPrimaryContainer | `#FFD9E3` |
| secondary | `#E0B7C9` | onSecondary | `#402532` |
| secondaryContainer | `#583B49` | onSecondaryContainer | `#FDD9E6` |
| tertiary | `#B79CFF` | onTertiary | `#2C0E6B` |
| tertiaryContainer | `#443069` | onTertiaryContainer | `#E7DDFF` |
| error | `#FF8A66` | onError | `#4E1200` |
| errorContainer | `#5C2312` | onErrorContainer | `#FFDBCB` |
| background | `#0E0B12` | onBackground | `#EDE6EA` |
| surface | `#0E0B12` | onSurface | `#EDE6EA` |
| surfaceVariant | `#352E3C` | onSurfaceVariant | `#A393A0` |
| outline | `#8B7F88` | outlineVariant | `#403848` |
| surfaceTint | `#FF5C8A` | scrim | `#000000` |
| inverseSurface | `#EDE6EA` | inverseOnSurface | `#1F1A1E` |
| inversePrimary | `#B4215C` | | |
| surfaceDim | `#0A070D` | surfaceBright | `#332D3A` |
| surfaceContainerLowest | `#131018` | surfaceContainerLow | `#1A1620` |
| surfaceContainer | `#201B28` | surfaceContainerHigh | `#272131` |
| surfaceContainerHighest | `#302A3A` | | |

浅色：

| Role | Hex | Role | Hex |
|---|---|---|---|
| primary | `#B4215C` | onPrimary | `#FFF8F8` |
| primaryContainer | `#FFD9E3` | onPrimaryContainer | `#410015` |
| secondary | `#755765` | onSecondary | `#FFF8F8` |
| secondaryContainer | `#FFD9E6` | onSecondaryContainer | `#2B1521` |
| tertiary | `#6A4CA8` | onTertiary | `#FFFFFF` |
| tertiaryContainer | `#E9DDFF` | onTertiaryContainer | `#24005B` |
| error | `#A03A00` | onError | `#FFFFFF` |
| errorContainer | `#FFDBCF` | onErrorContainer | `#341000` |
| background | `#FFF8F9` | onBackground | `#1F1418` |
| surface | `#FFF8F9` | onSurface | `#1F1418` |
| surfaceVariant | `#EADAE1` | onSurfaceVariant | `#4F4448` |
| outline | `#817579` | outlineVariant | `#D3C5CA` |
| surfaceTint | `#B4215C` | scrim | `#000000` |
| inverseSurface | `#352E3C` | inverseOnSurface | `#F4EAEE` |
| inversePrimary | `#FFB0C8` | | |
| surfaceDim | `#E0D6D9` | surfaceBright | `#FDF6F8` |
| surfaceContainerLowest | `#FFFFFF` | surfaceContainerLow | `#FDF2F5` |
| surfaceContainer | `#F8ECF0` | surfaceContainerHigh | `#F2E7EA` |
| surfaceContainerHighest | `#ECE0E4` | | |

Web 映射：`[data-theme="dark"]` / `:root` 各放一套上面 36 个变量；组件只用变量名。
注意 `surfaceTint = primary`：任何 tonal elevation 都会偏玫红，Web 阴影不要另配中性灰环境光时需对齐这点。

### 2.1 无 M3 role 的状态色（命名后直接引用，勿再发明）

| 语义 | 深色 | 浅色 | 用处 |
|---|---|---|---|
| 成功 Success | `#4FC98A` | `#1E8A55` | 完成/通过 |
| 运行中 Running | `#5BA8FF` | `#1E6FD0` | 任务进行中 |
| 警告 Warning / TODO | `#F0B84A` | `#A9750F` | TODO、待改语义标记 |
| 插件已启用 | `#6FA8FF` | `#2F6FD6` | 插件卡状态条（与“运行中”不是同一蓝，见 §11 漂移） |
| diff 新增 | `#74D69B` | `#1D7A46` | + 行 |

## 3. 间距与尺寸 token（4dp 网格，dp ≡ CSS px @1x）

| Token | 值 | 典型用途 |
|---|---|---|
| `Ui.xs` | 4dp | 顶栏内边距、细小间隔 |
| `Ui.s` | 8dp | 次级间隔、元素内边距、查找条上下留白 |
| `Ui.m` | 12dp | 卡片内边距、列表缩进一级、代码块横向内边距 |
| `Ui.l` | 16dp | 页面横向边距（阅读器左右）、抽屉内容边距 |
| `Ui.xl` | 24dp | 大间隔、部分大圆角 |
| `Ui.avatar` | 28dp | 头像（现未实际引用，预留） |
| `Ui.glyph` | 15dp | 自绘小图标默认尺寸（眼睛/任务框/分支/执行标记） |
| `Ui.chip` | 28dp | 胶囊高、列表标记列宽、关闭小钮 |
| `Ui.gutter` | 36dp | 非用户气泡统一缩进列（28+8；现未实际引用） |

组件级固定尺寸（不要改成 token 比例，Web 照抄）：

- 顶栏圆钮：40dp、`CircleShape`、横向间隙 2dp、栏内边距 4dp；无文字，靠 `contentDescription`/Web `aria-label`+tooltip。
- 右抽屉分页图标：底卡 40dp、圆角 12dp、图标 24dp、横向间隙 2dp；选中 `primaryContainer` 底 + `onPrimaryContainer` 图标，未选 `surfaceContainerHigh` + `onSurfaceVariant`。
- 抽屉关闭钮：40dp 圆、图标 18dp。
- Material 图标常用尺寸：18dp 最多，其次 22/20/16dp；触摸目标 40–44dp。

## 4. 圆角与阴影

无全局 `shapes` 主题，圆角在各处按间距尺度写。Web 建议固化为 `--r-xs/sm/md/lg/xl/pill`：

| 尺度 | 值 | 主要场景 |
|---|---|---|
| xs | 4dp | 符号键、复选框边 |
| s | 8dp | 小控件、表格外框 |
| m | 12dp | 卡片、代码块、分页底卡、图片（最常用） |
| l | 16dp | 查找条、设置卡、主按钮容器 |
| xl | 24dp | 工具卡（ToolCard）、大容器 |
| chip/pill | 28dp | 胶囊形（模式切换胶囊、药丸按钮起始高度） |
| 专用 | 抽屉迎合侧 28dp（非对称）；分页底卡 12dp | 见组件 |

阴影（仅以下显式 elevation，其余 0）：

| 场景 | elevation | 圆角 |
|---|---|---|
| 右抽屉 | 12dp | 迎合侧 28dp，宽 `min(92vw, 420dp)` |
| 查找条 FindBar | 10dp | 16dp |
| 主 toast / 左抽屉 | 8dp | 16dp / 24dp |
| 次级通知、终端回到底部 FAB | 4dp | 12dp / 圆 |

边框：多为 0.5dp `outlineVariant`（表格、阅读卡）、1dp 控件边、选中 1.5dp。

## 5. 字体与字号

- **没有自定义 Typography**：UI 文字走库存 Material 3 默认字阶。Web 用系统无衬线栈对齐即可，不要另配品牌字体。
- **编辑器/终端**：JetBrains Mono（仅 Regular+Bold 两档已打包，
  `editor/.../EditorStyle.kt:24-27`），Web 引入同字体即可（终端 12sp/18sp）。
- **纯文本阅读器与阅读器内代码块**用平台 `FontFamily.Monospace`（`bodySmall`），不是 JetBrains Mono；
  Web 若统一为 JetBrains Mono 须记为有意偏离，不要误以为现行已统一。

## 6. 编辑器规范

基准字号 **13sp / 行高 19sp**，开启 ligatures（关时用 `"liga" 0, "calt" 0` 关特性，不换字体）。
颜色全部由角色映射（`editorStyle()`，`Visuals.kt:332-347`）：

| 部位 | 角色 | 备注 |
|---|---|---|
| 文字 | `onSurface` | |
| 行号 gutter | `onSurfaceVariant @55%` | 普通行号 11sp（按缩放比例），大行号（标题行）13sp 并上移对齐 |
| 光标 caret | `primary` | 弹性光标 spring/snapTo 为现有行为，Web 可保留 |
| 选区 | `primary @38%` | |
| 背景 | `surfaceContainerLow` | |
| 当前行底 | `surfaceContainer` | |
| 分隔线（行号与正文） | `outlineVariant` | |
| 弹层背景/文字 | `surfaceContainerHigh` / `onSurface` | 补全、菜单 |
| 点击涟纹 indication | `primary @32%` | 与底板色分离，勿混用 |
| 虚拟文本 | `textColor @45%` | 折行占位等 |

查找高亮：普通命中 `primary @16%`，当前命中 `primary @38%`。
缩放：双指捏合缩放字号并按比例放大行高、行号与标记；侧栏（gutter）随内容横滚、宽度按位数计算，
不是固定宽。Web 桌面端同理：行号列宽 = 最大行号位数 + 固定边距。
错误波浪线、诊断 squiggle 用 `error`。

Markdown 源码着色（编辑器内，与阅读器渲染分离）：

- 标题字号倍率按级：H1 2.0、H2 1.6、H3 1.35、H4 1.18、H5 1.10、H6 1.05；字重 H1–H2 Bold、H3–H4 SemiBold、其余 Medium。
- 标题颜色序：`primary, secondary, tertiary, primary@86%, secondary@86%, onSurfaceVariant`；`#`标记符同色 @55%。
- `**粗**`/`*斜*`/下划线/行内代码：粗体、不变、斜体、删除线；行内代码色 `tertiary`，底 `outlineVariant@35%`。
- 链接 `secondary`（含未闭合坏链转 `error` 波浪线）；列表/引用标记符 `onSurfaceVariant`。
- 代码围栏：围栏行仅标记符着色，内部整行底 `outlineVariant@22%`（围栏是底板不是警告）。
- 任务框 `[ ]/[x]`：未做底 `outlineVariant@45%`、已做底 `primary@20%`，可点切换即写回文本；
  `@提及`：底 `secondaryContainer`、字 `onSecondaryContainer`，点击选区。
- TODO/待改/待补：`WarningColor` 波浪线 + 短代码图标（`:bug:`→error、`:warn/:danger/:todo`→warning、`:check/:done`→success）。

代码高亮：语言高亮由 `LanguageRegistry.highlightFor` 提供 span，色值同样只从角色派生；
Web 端若用别的语法高亮主题，必须把语义映射回上表（关键词/字符串/注释不得自创一套色板独立于 UI）。

## 7. 外壳布局模式（Web 需保留语义、桌面可改排布）

- **顶栏**： hamburger（文件树）→ 项目名（titleLarge 加粗，单行省略）→ 撤销/重做 → 笔/眼 → 运行 → 面板。
  全部 40dp 圆形纯图标钮，间隙 2dp，无小字。撤销/重做不可用时 @35% 透明度。
- **笔/眼语义（已拍板，勿改回页面切换）**：笔=可输入，眼=锁输入（不拉起 IME、不写入）。
  - 普通文件（无胶囊）：顶栏只锁/解锁输入，**不换页**。
  - Markdown：点眼锁仍留在编辑页；胶囊（阅读/编辑）才真正切阅读页/编辑页。
    顶栏在阅读页显示眼，点笔回到编辑页并解锁。
  - 锁定时：自动清焦点收键盘、关闭查找条、隐藏符号栏；剪切/粘贴/删除/缩进/复制行/移行/撤销/重做被拒，
    复制/全选/移动光标允许。顶栏撤销/重做在锁定时置灰禁用。
- **标签条 TabStrip**：横向可滚标签；选中态用 `primary` 系，拖动即滚动、重排走菜单（不是拖拽排序）。
- **左右抽屉**：左为文件/项目，右为工具面板。右抽屉 = 顶部图标分页条 + 标题区（标题+副题在分页条下）+ 内容。
  分页顺序固定：诊断、编译、运行、助手、终端、仓库、大纲；插件面板排其后并可横滑。
  Web 桌面端可把抽屉改常驻侧栏，但分页语义、顺序、图标、选中色不变。
- **模式胶囊 ViewToggle**（Markdown 文件页右上悬浮）：28dp 高药丸，`surfaceContainerHigh` 底，
  选中段 `secondaryContainer`/`onSecondaryContainer`（160ms 变色），图标 15dp + “阅读/编辑”双段常显。
- **文件页其余部件**：
  - 自动保存，无手动保存钮；停输 900ms 落盘，失败只在 notice 提示一次并保留脏标记。
  - 符号栏 SymbolBar 是编辑器家具（贴键盘上沿），Web 桌面端可保留为底部工具行，语义（插入标点/快捷键/光标移动）不变。
  - 查找条 FindBar 漂浮底部、随 IME 内边距上移，圆角 16dp、elevation 10dp，含大小写/正则/替换。
  - 冲突提示（磁盘被外部改过）放左下，不占顶边（顶边归悬浮工具条）：`tertiaryContainer`，含增删行数与“看磁盘版/采用磁盘/保留我的”。
  - 顶部路径/网址框直接进入文件页；树内 html/js/sh 二选一打开、媒体进内建标签、md 直接阅读不弹选择。
- **首页/项目页**：项目行 = 填充文件夹标记（`primary`，38×30dp）+ 名称 + 相对时间 + 设置/删除图标钮；
  文件行图标见 §8；列表按“上次打开”排序。Web 桌面可改为网格，但行内元素顺序与语义不变。

## 8. 文件类型图标（FileTypeGlyph）

- 画法：14dp 折角纸面轮廓（描边宽 ≈ 边长×0.09），内部放类别标记；颜色携带类别，脏文件颜色优先。
- 分类与角标（`OpenTargets.kt:84-149`，Web 须用同一映射表）：
  - Markdown(`md/markdown`) → `MD`
  - Text(`txt/log/…`) → `TXT`（`log` → `LOG`）
  - Data(`json/jsonl/yaml/toml/sql/csv/xml/ini/env…`) → `json*` 显示 `{}`，其余大写扩展名（≤4 字）
  - Code(`kt/java/js/ts/py/go/rs/c/cpp/cs/php/css/sh…`) → 大写扩展名 ≤4 字，如 `JAVA`、`KT`
  - Web(`html/htm`) → `</>`
  - Image/Video/Audio/Archive → 固定 `IMG`/`MP4`/`MP3`/`ZIP`，且内部画小图/三角/音符形而非只靠字
  - Plain（未知）→ 无字，仅纸面横线
- 配色分工：Markdown/图片/视频/音频走强调色系（现 `tertiary` 一档），代码/Web/数据走中性 `onSurface`，
  其余 `onSurfaceVariant`。Web 若放大图标到 16–20dp，角标字号下限保证 4 字可读，不要缩字硬塞。

## 9. 阅读器（Markdown / 纯文本）

- 容器：横向边距 16dp，纵向内边距 8dp，块间距 8dp；嵌套层级只用缩进（`12dp × level`），不套盒子。
- 标题：H1 `titleLarge`、H2 `titleMedium`、其余 `titleSmall`；H1/H2 上加 12dp 顶距。默认色 `onSurface`。
- 段落 `bodyMedium`；引用：3dp `outlineVariant` 竖条（圆角 2dp）+ `onSurfaceVariant` 文字；
  列表：28dp 宽标记列（回绕第二行回到正文左对齐），要点为 5dp `primary` 圆点，任务用任务框标记；
  编号 `labelMedium` + `onSurfaceVariant`。
- 代码块：底 `surfaceContainerHigh`、文字 `onSurface`、圆角 12dp；语言标签 `labelSmall`/`onSurfaceVariant`；
  正文 `bodySmall` 等宽、**不换行横滑**、内边距横 12dp 纵 4dp。
- 分隔线 1dp `outlineVariant`、上下 8dp；表格：0.5dp `outlineVariant` 边、圆角 8dp，表头底 `surfaceContainerHigh`，
  单元格横 8dp 纵 4dp，最小列宽 88dp 横滑；图片圆角 12dp、最大高 420dp，失败显示 alt/路径。
- 纯文本阅读器：`bodySmall` 平台等宽逐行，横边距 16dp、纵 8dp。
- 聊天内嵌 Markdown：同上但块间距 4dp、用普通 Column 不自带滚动（避免与时间线抢滚动）。

## 10. 动效

- 全局 MotionScheme 为 Expressive 弹性（代码里只通过 `motionFast/motionSpatial/motionEffects` 等包装引用，
  时长不在仓内）。Web 用等价的 spring/cubic-bezier 近似即可，关键是相对节奏一致：
  - 页面/标签切换：淡入 160ms + 横滑 210ms（位移 1/10 宽）进，淡出 120ms + 横滑 170ms（1/12 宽）出。
  - 阅读/编辑切换：淡入 160 + 横滑 220 进，淡出 120 + 横滑 180 出（方向按去向镜像）。
  - 符号栏：展开 180ms + 淡入 140ms 进，收缩 160ms + 淡出 100ms 出；模式胶囊底色 160ms。
- 按压回弹：按下缩放默认 0.965（标签 0.94、文件行 0.985），松开回 1。
- 列表入场：错峰 `index × 26ms` 延迟 + 淡入 180ms + 上滑 220ms（位移 1/3 高）。
- 无限动画只有三类：思考三点（480ms 反复，间隔 150ms）、终端状态脉冲（900ms 线性往返）、刷新旋转（900ms 线性一圈）。
  Web 桌面端不得给仪表盘/看板加无限背景动效（与移动端控制面原则一致）。
- 辉光衰减 1500ms（焦点提示）。逻辑延时（自动保存 900ms 防抖、notice 2800ms 自动消失）不是动效，不要混进转场。

## 11. 已知漂移（Web 建 token 时顺手统一，不要双端各抄一份）

1. 两种“运行蓝”并存：插件启用 `#6FA8FF/#2F6FD6` vs 运行状态 `#5BA8FF/#1E6FD0`，语义相同须统一为一档。
2. 22 处字面圆角（14/20/28dp 等）与间距尺度圆角混用；标签条/终端/仓库页尤多。Web 只认 §4 的尺度表。
3. Material 图标尺寸全是字面量（以 18dp 居多），`Ui.glyph=15dp` 只管自绘图标；顶栏分页图标另有 24dp 例外（§3，已拍板）。
4. `Ui.avatar`、`Ui.gutter`、`motionSlow()` 定义未用；不要当成现行规范抄入 Web。
5. 启动器图标色 `#12101A`（底）/`#FFFF5C8A`（前）不在 role 体系内，Web favicon/PWA 图标需单独对齐这对色。
6. 仅两处裸色：视频黑盒 `Color.Black`、用户 Markdown 色块不可读时回退 `Color.White`。Web 出现同类场景照此办理并标明例外。

## 12. Web 落地映射（验收清单）

- [ ] 36 个 `--c-*` 颜色变量深浅两套齐全，与 §2 逐项一致；组件无裸 hex（lint 规则：一屏一强调块的检查可先人工）。
- [ ] `--sp-xs..xl` = 4/8/12/16/24px；420dp 抽屉最大宽、88 最小表列、420 图片最大高等固定 px 照抄。
- [ ] 圆角 `--r-xs..xl/pill` = 4/8/12/16/24/28px；抽屉迎合侧非对称 28px。
- [ ] 顶栏：40px 圆钮、2px 间隙、无可见小字，`aria-label`+tooltip 补齐无障碍名；笔/眼锁语义与 §7 一致（不换页）。
- [ ] 分页底卡：40px、12px 圆角、24px 图标、2px 间隙；选中/未选色与 §3 一致；横滑不压缩。
- [ ] 编辑器：JetBrains Mono 13/19（缩放同步缩放行号与行高），§6 十行映射逐项对色，查找双色高亮，
      当前行底、选区 38%、指示涟纹 32% 分开实现；锁定态符号栏消失且写入被拒、复制/移动仍可用。
- [ ] Markdown：编辑器六级标题倍率与配色序；阅读器块规范（§9）抽样比对含代码块/表格/任务列表/引用。
- [ ] 文件图标：§8 全类别抽验（含 `JAVA` 四字角标、`{}`、`</>`、脏文件优先色）。
- [ ] 状态色：成功/运行/警告/插件/diff 新增五色只用 §2.1 一套（统一后两档蓝只留一档）。
- [ ] 动效：转场时长/位移比例、按压缩放 0.965、列表错峰 26ms 对齐 §10；无长驻背景无限动画。
- [ ] 深/浅截图各跑一遍首页、项目页（文件树+编辑器）、Markdown 阅读/编辑双页、右抽屉七分页，人工对照本清单。
