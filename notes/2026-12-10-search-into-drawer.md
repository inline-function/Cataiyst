# 2026-12-10 · 顶栏搜索按钮撤走，搜索并入左抽屉顶部搜索框

**决定（待确认）**：删除项目编辑页顶栏的搜索图标按钮；搜索的唯一入口收敛到左抽屉文件页顶部的搜索框（现 `CompactSearchField`）。全屏 `SearchSheet` 浮层退役，其结果列表与判定逻辑搬进抽屉。

## 现状（证据）

顶栏在 `ProjectShell.kt:976-1057` 的 `ShellTopBar`：菜单、工程名、撤销、重做、保存（`SaveButton`）、**搜索（1042-1048）**、面板。搜索按钮点击后以 `SearchMode.CurrentFile` 打开全屏浮层（`ProjectShell.kt:550`）。

现在共有三个互不相干的「搜」：

1. **顶栏搜索 → `SearchSheet`（`SearchSheet.kt:44-49`）**：一层四种模式——当前文件 / 内容（全区 grep）/ 文件（快速打开）/ 行（跳行）。状态在 `ProjectShell.kt:309-351`，内容模式 250ms 防抖后走 `ProjectSearch.run`。打开入口还有空状态按钮（`ProjectShell.kt:625`，强制 Content）、快捷键 `searchWorkspace`（`ProjectShell.kt:473-475`，强制 Files）、编辑页回调 `onQuickOpen`/`onGoToLine`（`ProjectShell.kt:645-652`，分别强制 Files/Line）、本地服务 `POST /v1/ui/search`（`LocalServer.kt:564-572`）。
2. **编辑器内查找 → `FindBar`（`FindBar.kt`，`Ctrl+F` 绑定在 `WorkspacePage.kt:1313-1317`）**：当前文件的查找替换，带大小写/正则/计数/上一处下一处。与搜索浮层的「当前文件」模式功能重叠且更强。
3. **抽屉顶框 → 路径/网址打开（`WorkspacePage.kt:369-387` 的 `CompactSearchField`，定义 820-877）**：占位文案「路径或网址」，非空时右侧出现「打开」按钮，经 `classifyOpen`（`OpenTargets.kt:92`）分发到打开目标；文本存在 `FilePageState.openPath`（`WorkspacePage.kt:200`），抽屉关掉不丢。

关键约束：`ShellController.kt:106-116` 里 `searchOpen` 与左右抽屉互斥——打开搜索就关抽屉。搜索搬进抽屉后这个互斥必须改掉。

## 设计原则

- **一个框、一个真理**：抽屉顶框即现 `openPath`，不另建第二份查询状态。
- **框在的地方就是结果在的地方**：结果列表直接替换抽屉里的文件树（同一个 `weight(1f)` 槽位），不在抽屉上再浮一层（沿用「一块底板」原则，`SearchSheet` 的全区浮层视觉整层退役）。
- **几何固定**：抽屉宽度、框高 38dp 不变；任何模式行若存在，占位高度恒定，不许把树顶得跳动。
- **不丢能力**：全区内容搜索、文件快速打开、跳行、路径/网址打开四件事，全数保留，只是换入口。

## UI 变化

### 1. 顶栏（`ShellTopBar`）

删掉搜索 `IconButton` 与 `onSearch` 参数（连带 `Icons.Default.Search` 导入）。顶栏回到：菜单 │ 工程名 │ 撤销 重做 保存 面板。工程名 `weight(1f)` 自动吃掉腾出的 48dp。不补任何替代图标——入口在菜单键那个方向，符合「去抽屉里找」的预期动线。

### 2. 抽屉顶框（`CompactSearchField` 扩展）

- 占位文案：「路径或网址」→ **「搜索，或输入路径」**（`size(17dp)` 搜索图标保持装饰性）。
- 有字时右侧动作从单一「打开」升级为就地判定（见下）；底部「多选」`FilterChip` 只在空框时出现（现状即如此，`WorkspacePage.kt:374-386`，不动）。
- 等宽字体、38dp 高、清空 × 的现有样式全保留；搜索词正好也适合等宽呈现路径与命中行。

### 3. 结果区（替换文件树）

框内非空 → 文件树 `LazyColumn` 整块换成结果列表（同槽位 `weight(1f)`），四个分区从上到下，就地判定、无模式开关：

| 分区 | 触发 | 内容 | 点选 |
|---|---|---|---|
| 打开 | `classifyOpen` 能解析成真实存在的文件/网址 | 首行钉住：「打开 `a/b.kt`」 | 走现有 `requestOpen` 路径（含 HTML/脚本二选一） |
| 行号 | 查询纯数字 | 一行：「跳到当前文件第 N 行」 | 关抽屉、光标落行（复用 `LinesResult` 逻辑） |
| 文件 | 路径包含查询（忽略大小写） | 排序路径列表，沿用 `FilesResult` 样式 | 开标签页、抽屉自动关（`openTab` 已关 `filesOpen`） |
| 内容 | 任意文本，250ms 防抖 | 按文件分组的命中，沿用 `ContentResult` 样式：组头路径（`primary`）+ 行号小牌（22dp `secondaryContainer`）+ 命中行文本 | 开文件并把光标定到命中偏移（`jumpTargets` 现成机制） |

分区顺序即品牌顺序：精确打开 > 跳行 > 哪个文件 > 哪里出现。内容结果上限 200 条仍是 `ProjectSearch` 的 `LIMIT`，文案口径沿用「N 处 · M 个文件 / 没有命中 / 搜索中…」。

**「当前文件」模式取消，不搬进抽屉。** 理由：编辑器内已有 `FindBar`（`Ctrl+F`），能力超集（替换、大小写、正则、回绕导航）；抽屉盖着编辑页时，在抽屉里看当前文件命中也看不到上下文。顶栏按钮退役后失去的只是这个重复入口。

## 交互与状态流

- **状态归位**：查询即 `FilePageState.openPath`；`searchMode/searchHits/projectFiles/searching`（现 `ProjectShell.kt:310-314`）搬入 `FilePageState` 或同级的搜索状态持有者（必须挂在 shell 层，抽屉离合不丢，沿 `WorkspacePage.kt:184-201` 的既有注释理由）。搜索副作用（防抖 grep、文件清单）在 `ProjectShell` 保留，键控从 `searchOpen` 换成 `filesOpen && openPath.isNotBlank()`。
- **打开即输入**：点顶栏菜单进抽屉是浏览，不弹键盘；任何「搜索类」入口进抽屉时要聚焦搜索框并弹键盘。用 `FocusRequester` + `SearchSheet.kt:80-88` 的老手法（藏键盘 → 清焦点 → 延迟 → 聚焦 → 弹键盘），因编辑器可能还握着 IME。可用 `FilePageState` 里一个自增计数器作跨组件触发，抽屉侧 `LaunchedEffect` 消费。
- **回车键**：框是 `BasicTextField`，加 IME 动作——能精确打开就打开，否则跳第一个结果（文件分区优先）。
- **返回键**：现 `BackHandler`（`ProjectShell.kt:535-541`）先关搜索再关抽屉。改后：抽屉开着且框非空 → 第一次返回只清空查询、留在抽屉看树；第二次返回关抽屉。
- **清空**：框尾 × 清空后立即切回文件树与「多选」Chip，树展开状态原样保留。

## 入口迁移

| 入口 | 现在 | 改后 |
|---|---|---|
| 顶栏搜索按钮 | 开浮层（CurrentFile） | **删除** |
| 空状态「搜索」按钮（`ProjectShell.kt:924,625`） | 开浮层（Content） | 与「浏览文件」合并为只剩「浏览文件」；文案改「从文件抽屉挑，或在顶上直接搜索。」搜索入口本身即抽屉顶框 |
| `Ctrl+Shift+F` 在工作区搜索 | 开浮层（Files） | 开抽屉 + 聚焦，默认分区结果；模式预设取消后语义归正为 Content 优先其实不变难，用户打字即在全部四分区里找 |
| `Ctrl+P` 快速打开 | 开浮层（Files） | 开抽屉 + 聚焦（文件分区因此前置显示） |
| `Ctrl+G` 跳转行 | 开浮层（Line） | 开抽屉 + 聚焦，输入数字即出跳行分区 |
| `Ctrl+F` 查找 | `FindBar` | **不动** |
| 本地服务 `/v1/ui/search` | `setSearch(open)` | 兼容垫片：映射为 `setFiles(open)`，见下 |

`FileTab` 的 `onQuickOpen/onGoToLine` 回调签名可保留，只换 `ProjectShell` 里的实现体，避免动 `WorkspacePage` 编辑器区。

## 控制器与外部接口

- `ShellController`：删 `searchOpen` 字段与 `setSearch`；`setFiles(true)` 不再需要关搜索。`openTab` 已有「开标签关左抽屉」行为，结果点选自动收抽屉。
- 兼容：`LocalServer.kt:397` 的 `shellJson` 里 `searchOpen` 键与 `showSearch` 接口保留输出/接受，但语义改为「左抽屉是否开着」——桌面端旧调用「开搜索」仍生效，得到的是抽屉（搜索框在最上），方向一致。`noteRemote(..., "search")` 与来源闪光沿用。
- `SearchSheet.kt`：浮层与四模式枚举删除；`ContentResult/FilesResult/LineResult` 三个结果组件搬进抽屉文件复用样式（或抽到独立文件，两处都不再浮层，搬家即可）。
- `ProjectSearch`（`ProjectSearch.kt`）、`WorkspaceSearch`（服务端纯函数）**不动**——判定与上限逻辑原样复用。

## 测试与验收

- `ShellControllerTest.kt:83-106` 两条互斥用例改写：开左抽屉不再牵连任何搜索字段；补一条「`setSearch` 垫片等价于开左抽屉」（垫片若保留在控制器层则测它，留在 `LocalServer` 层则测接口）。
- 真机验收清单：顶栏无搜索图标且工程名不截断；抽屉输文件名→文件分区命中、输函数名→内容分区命中、输现存相对路径→打开分区置顶、输网址→打开为网页、输纯数字→跳行分区；`Ctrl+P/G/Shift+F` 三键都进抽屉且键盘就位；点命中开文件且光标到位；返回键两级退法；外部 `/v1/ui/search` 开关抽屉；多选与树展开在搜过一轮后不丢。

## 实施顺序

1. `ShellController` 删 `searchOpen` + 垫片，改测试（先绿）。
2. 状态从 `ProjectShell` 搬进 `FilePageState`，搜索副作用改键控；抽屉内结果区分区渲染，搬运结果组件样式。
3. 顶栏删按钮与参数，入口逐条改线（空状态、回调、快捷键），`SearchSheet.kt` 删除。
4. 编译 + 单测 + 真机走验收清单。

## 待确认（有默认，可直接拍）

1. **无模式开关、分区结果**（推荐）：一个框打天下，不加「内容/文件」Chip 行，省一排高度也省一次选模式的犹豫。若更喜欢显式模式，退路是框下加固定高度 Chip 行，改动面只多一层状态。
2. **取消「当前文件」模式**，由 `Ctrl+F` 的 `FindBar` 独占文件内查找（推荐）。
3. **空状态页**删掉独立「搜索」按钮，只留「浏览文件」（推荐，文案带上搜索指引）。
