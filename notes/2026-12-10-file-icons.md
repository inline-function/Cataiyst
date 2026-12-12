# 2026-12-10 · 文件页文件图标特设计划（待确认）

**诉求**：文件页里所有文件现在共用一个通用文档图标。希望按类型特设，例如 `.txt` 显示 txt 图标、`.md` 显示 md 图标、`.java` 显示 java 图标，等等。

## 现状

- 文件行只有一个图标槽位：[WorkspacePage.kt:846-853](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/WorkspacePage.kt#L846-L853) —— 目录用实心文件夹（`FolderGlyph`，根目录主色/子目录辅助色），文件一律用 `DocumentGlyph`（[Visuals.kt:386-406](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/Visuals.kt#L386-L406) 的 14dp 折角文档描边），未保存（dirty）时整图变主色。文件名旁没有类型字样，大小以等宽小字在行尾。
- 类型信息已在手边：行对象 `FileRow` 有 `path/name/isDir`；扩展名集合已定义在 [OpenTargets.kt:51-61](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/OpenTargets.kt#L51-L61)（文本/图片/视频/音频）与 `mediaKindFor`/`isHtmlPath`。特设花色不需要新增扫描，取后缀即可。
- 图标库只有 `material-icons-core` 附带图标；[Visuals.kt](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/Visuals.kt) 已自绘多枚 glyph（文件夹、文档、任务勾选、分支等）。现状约束：**不硬编码颜色**（颜色只走 `colorScheme` role）、图标须 24dp 网格/2dp 描边一致；
- 单槽位宽 14–19dp、整行高约 32dp —— 这决定了像素级品牌 logo（Java 咖啡杯、Git 分支原样）在这种尺寸下读不出来，要看「形状 + 色块 + 两个字母」能不能认。

## 方案一（推荐）：折角文档 + 角标字 + 分类色

保留现有折角文档轮廓（所有文件的「文件」身份不变，行列对齐不动），在文档上加两件事：**右下角小字角标**（扩展名缩写）与**按类别着色**。dirty 时仍整体变主色（状态优先于类型）。

角标字规则（大写，取前 3 字符内）：`txt`、`md`、`java`→`JV`？不——字面用全称缩写更易认，尺寸允许时：`TXT`、`MD`、`KT`、`JS`、`PY`、`GO`、`RS`、`HTML`→`HTM`（4 字符角标字距收紧）、`JSON`→`{}`、图片→山形？全部角标字方案如下：

| 类别 | 扩展名 | 角标字 | 色（role） |
|---|---|---|---|
| 文档 | `md, markdown` | `MD`，或更示意：折角加 `M↓` | `tertiary`（紫，区别于主色文件夹） |
| 纯文本 | `txt, text, log` | `TXT` / `LOG` | `onSurfaceVariant`（维持现状灰） |
| 代码 | `kt, kts, java, js, ts, py, go, rs, c, h, cpp, cs, rb, sh, html, css, json, xml, yml, yaml, toml, gradle, properties` | 取扩展名大写（`KT`/`JAVA`/`JS`/`PY`），`json` 用 `{ }`，`html` 用 `</>` | 统一一色：建议 `onSurface` 提亮一档或 `tertiary` 与 md 撞色——待拍（见待确认） |
| 图片 | `png, jpg, gif, webp, bmp, heic` | 山形小画（两点峰线）或 `IMG` | `tertiary` |
| 视频 | `mp4, webm, mkv, mov` | `▶` 播放三角 | `tertiary` |
| 音频 | `mp3, wav, flac, ogg` | `♪` 音符或波形三竖线 | `tertiary` |
| 压缩包 | `zip, tar, gz, xz, 7z` | `ZIP` | `onSurfaceVariant` |
| 未知/无扩展 | 其余 | 无角标（现状） | `onSurfaceVariant` |
| 脚本二选一 | `js/mjs/sh/bash` | 同代码行（`JS`/`SH`） | 同代码；运行时行为（编辑/执行）不进图标 |

字面品牌化（java 咖啡杯、kotlin 图案）**不做**——14dp 下读不出来且需引外部图标资产，与「自绘、克制」的现有风格冲突；角标字本身即品牌（`JAVA` 一眼可辨）。

## 方案二（备选）：整图替换字形

按类别换完全不同的小图（图片山形、视频播放键、音频音符、代码花括号、压缩包拉链），不加角标字。识别快，但「这是文件」的统一感弱，且每类要单独自绘、单独验收；与方案一可叠加（轮廓换形 + 角标字），分两期。

## 实施计划（方案一）

1. [Visuals.kt](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/Visuals.kt) 新增 `FileTypeGlyph(path, tint, …)`：在现有 `DocumentGlyph` 折角轮廓上，以 `drawText`（等宽、粗、字号按 14dp 画布内约 4.5sp 等比）绘制角标字；`{ }`、`</>`、`▶`、`♪` 用字符绘制。画布保持 14dp 不动（行高不变）。
2. [WorkspacePage.kt:852](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/WorkspacePage.kt#L852) 调用点改为传 `row.path`；着色：dirty → 主色（现状不动），否则按类别给色。
3. 扩展名分类函数放 [OpenTargets.kt](file:///F:/Cataiyst/app/src/main/kotlin/com/cataiyst/app/OpenTargets.kt) 或 `Visuals` 旁，与既有 `TEXT_EXTENSIONS` 等集合共用一份，不另抄一遍。
4. 验证：编译 + 单元测试（分类函数纯逻辑可测）；真机看一眼——重点是 `JAVA`、`HTML`、`JSON` 四字符角标在 14dp 下可读性，以及 `md`/`txt` 与灰文档的区分度。

## 待确认（有默认，可直接拍）

1. **角标字 vs 整图字形**：默认方案一（折角 + 角标字）。方案二更「花」，但行列统一感差。
2. **代码类与 md 的颜色**：默认代码用 `onSurface`（提亮），md/图片/视频/音频用 `tertiary` 紫。若想全类别一色到底，改为全部 `tertiary`，只靠角标字区分。
3. **角标字大小写**：默认全大写（`JAVA`、`TXT`）。若觉大写吵，可改小写（`java`、`txt`）——更贴近文件名后缀本身。
4. **`▶`/`♪` 用字符还是描边自绘**：默认字符（系统字体在 14dp 下可辨）；若觉得字符风格与描边轮廓不齐，改自绘小三角/音符，需多一轮验收。

## 明确不做

- 像素级品牌 logo（咖啡杯、Kotlin 大 K 等）：14dp 不可读，且要引外部资产。
- 每扩展名单独一色（彩虹行）：状态色语义会被淹没，dirty 的主色也会失效。
- 无扩展名文件猜类型：维持现状灰文档。
