# Cataiyst 本地服务 API

App 内的本地 HTTP 服务只绑定 `127.0.0.1`，用来让电脑或其他 App 驱动 IDE。

## 在手机上打开

设置 → 本地服务：

1. 打开「启动本地 HTTP 服务」。
2. 记下端口（默认 `8737`）和令牌。
3. 服务以前台服务运行；重启手机后，若开关仍开着，会随开机启动。

## 从电脑访问

```sh
adb forward tcp:8737 tcp:8737
curl -s http://127.0.0.1:8737/v1/health
```

`/v1/health` 不需要令牌，其余接口需要：

```sh
TOKEN=<设置页里的完整令牌>
curl -s -H "Authorization: Bearer $TOKEN" \
     -H "X-Cataiyst-Client: my-script" \
     http://127.0.0.1:8737/v1/projects
```

`X-Cataiyst-Client` 会出现在手机上 1.5 秒的来源高亮里。

## 接口

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| GET | `/v1/health` | 存活探测，无需令牌 |
| GET | `/v1/projects` | 项目列表与根目录 |
| POST | `/v1/project/create` | 新建工程，body: `{name}` |
| POST | `/v1/project/delete` | 删除工程（只删登记，工作区文件留在磁盘），body: `{id}` |
| GET | `/v1/files?project=&path=` | 列目录 |
| GET | `/v1/file?project=&path=` | 读文本文件（上限 8MB） |
| PUT | `/v1/file` | 写文本文件，body: `{project,path,text}` |
| POST | `/v1/file/create` | 新建，body: `{project,path,dir?}` |
| POST | `/v1/file/delete` | 删除，body: `{project,path}` |
| POST | `/v1/file/rename` | 重命名，body: `{project,path,name}` |
| GET | `/v1/ui/state?project=` | 当前标签页、活动标签、抽屉状态 |
| POST | `/v1/ui/tab` | 打开标签，body: `{project,kind?,target,label?}` |
| POST | `/v1/ui/close-tab` | 关闭标签，body: `{project,kind?,target}` |
| POST | `/v1/ui/activate` | 激活标签，body: `{project,kind?,target}` |
| POST | `/v1/ui/panel` | 打开/关闭右侧面板，body: `{project,panel,open?}` |
| POST | `/v1/ui/files` | 打开/关闭文件抽屉，body: `{project,open?}` |
| POST | `/v1/ui/search` | 打开/关闭搜索面板，body: `{project,open?}` |
| POST | `/v1/editor/open` | 打开文件到编辑器并返回文本，body: `{project,path}` |
| GET | `/v1/git/status?project=` | `git status` 快照 |
| POST | `/v1/exec` | 在项目目录跑单条命令，body: `{project,command,secs?}`，需在设置里允许 |
| POST | `/v1/exec/shizuku` | 以 Shizuku shell 跑单条命令，body: `{command,secs?}`，需允许 exec 且服务在跑 |
| POST | `/v1/script/run` | 跑一段沙箱 JS（Rhino，无 Java 访问，250ms 预算），body: `{source,bindings?}` |
| POST | `/v1/plugin/inspect` | 只读解析插件 zip（base64），body: `{zip}` |
| POST | `/v1/plugin/install` | 安装插件 zip（base64）并重载注册表，body: `{zip}` |
| GET | `/v1/events` | SSE：`ui.state`、`fs.*`、`exec.finished` |

## SSE

```sh
curl -N -H "Authorization: Bearer $TOKEN" \
     http://127.0.0.1:8737/v1/events
```

每 15 秒发一次注释行保活。事件是 JSON，一行一个 `data:`。

## 两个边界开关

- `允许工作区外路径`：关闭时所有路径都落在项目目录内；打开后仍会规范化，但可读写整台设备。
- `允许 exec`：默认关闭，`/v1/exec` 返回 403。打开后请求方借用项目侧的 guest 跑单条命令。

令牌只存于本机 `SharedPreferences`，可在设置页重置；重置后旧令牌立即失效。
