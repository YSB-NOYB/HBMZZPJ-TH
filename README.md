# HBMZZPJ-TH

HBMZZ 的附属模组：一块**内置聊天平板**。右键打开聊天窗口，消息直接发到
聊天服务器 `liaotian.ysbdwz.dpdns.org`，支持实时接收、发送和本地历史记录。

- Minecraft **1.12.2** · Forge **14.23.5.2847+**
- modid：`hbmzzpj_th` · 依赖：`after:hbmzz`（软依赖，HBMZZ 在不在都能跑）
- 许可：GPL-3.0-only（与 HBMZZ 主模组一致）

---

## 安装

1. 装好 Minecraft 1.12.2 + Forge（14.23.5.2847 及以上）。
2. 把 `HBMZZPJ-TH-<版本>.jar` 丢进 `.minecraft/mods`。
3. 启动一次游戏，生成配置文件 `config/hbmzzpj_th.cfg`。
4. 创造模式「杂项」栏里拿一块**聊天平板**，或者自己合成：

```
铁锭 玻璃板 铁锭
玻璃板 红石 玻璃板
铁锭 玻璃板 铁锭
```

（`I` = 铁锭、`G` = 玻璃板、`R` = 红石；见 `assets/hbmzzpj_th/recipes/chat_tablet.json`）

第一次打开会自动创建 UUID 账号，几秒后状态灯变绿就能发消息。

---

## 用法

- **右键**平板 → 打开聊天窗口。
- 底部输入框打字，**Enter** 发送；**↑/↓ / PgUp / PgDn** 或滚轮翻历史。
- 标题栏左边是小状态灯：
  - 绿 = 在线
  - 黄 = 正在连接
  - 红 = 离线（状态栏会写原因，比如超时、DNS、HTTP 500，并在后台自动重连）
- 关闭窗口会断开连接；下次打开重新登录。**聊天记录**存在
  `config/hbmzzpj_th/history-<房间>.json`，跟着人走，换存档不丢。

---

## 消息提示（界面右上角三个点）

平板界面**右上角有三个点**，点一下开关"消息提示"：

- **打开**：只要平板还在你背包里（含副手），就一直连着云聊——不用开着界面；
  新消息在**屏幕右下角弹窗**（窄条，最多叠 4 条，5 秒自动消失）。
- **关闭**：背包里有平板也不连；只有打开界面时才连。
- 自己发的不弹；聊天界面开着时也不弹（你正在看）。
- 状态存在配置里（`chat.notify`），开关一次就写盘，重启保留。

> 常驻登录的检查是每 0.5 秒扫一次背包，**只在"在场/不在场"变化时**调 start/stop，
> 不会反复重连。

## 音乐在线播放 / 图片查看

聊天平板标题栏多了两个按钮：**♪ 音乐** 和 **▣ 图片库**。
聊天里别人发的文件消息会渲染成可点的 `♪ 音乐 xxx.mp3` / `▣ 图片 xxx.png` 链接。

- **♪ 音乐播放器**：上半段列出聊天里发过的音频（ogg/mp3/wav/flac/m4a…），点一下就放；
  下方输入栏可以贴**在线音频直链**，回车或点「播放链接」即可在线播放。
  支持暂停/继续、停止、音量 ±。
- **▣ 图片查看器**：点聊天里的图片链接、或从图片库里选，打开全屏查看；
  滚轮缩放、左键拖动平移、R 复位、ESC 返回。
- 文件下载到 `config/hbmzzpj_th/media/`，按文件 id 缓存，重复点不重复下。

音频解码<b>复用 HBMZZ 主模组下载的 ffmpeg</b>（`config/rsaudiofm/bin/ffmpeg.exe`），
通过反射调用 HBMZZ 的 `FfmpegFinder`，没有硬编码依赖；主模组没装时退到游戏目录/PATH 里
现成的 ffmpeg。ffmpeg 把音频转成 s16le PCM，本地声卡播放。首次启动 HBMZZ 会自动下载
ffmpeg，不用另外装。

> 只有图片查看走 Java 自带 ImageIO（png/jpg/gif/bmp/webp）；音频必须要有 ffmpeg。
> 没有 ffmpeg 时点播放会在状态栏写明原因，不会崩。

## 快速发截图

标题栏第三个按钮 **截** 打开截图列表，列出当前游戏实例 `<gameDir>/screenshots/` 里的
所有截图（png/jpg/gif/webp/bmp），按时间从新到旧排，缩略图后台解码不卡游戏。
**点一下截图就直接发到云聊**，不用再切出去找文件。

- 走 `POST /api/files/upload`（base64，单文件上限 2MB，和网页端一致），
  `conv=room:<房间名>` —— 实测这样消息才落进房间；
- 上传在聊天后台线程做，回执作为一条 file 消息回到聊天里；失败只在状态栏提示，不卡界面；
- 超过 2MB 的截图会在列表里标红「超2MB」，服务端会拒，别白等。

## 配置（`config/hbmzzpj_th.cfg`）

**两种账号模式，默认不用填任何东西**：

1. **UUID 自动账号（默认）**：第一次打开平板时，用你的玩家 UUID 派生一个云聊账号
   （`mc` + UUID 去横线），自动注册、自动登录，再把昵称设成你的玩家名。
   每个玩家一个账号，互不干扰，换存档也还是你。
2. **自己的云聊账号（可选）**：在配置里填 `username` / `password`，就用你自己的账号，
   不再走 UUID 自动账号。适合想在电脑/手机客户端和游戏里用同一个账号的情况。

配置项：

| 键 | 默认 | 说明 |
|---|---|---|
| `chat.endpoint` | `https://liaotian.ysbdwz.dpdns.org` | 云聊服务器地址，不带结尾斜杠 |
| `chat.autoAccount` | `true` | 默认用玩家 UUID 自动注册/登录 |
| `chat.username` | 空 | 可选：已有云聊账号（填了就优先用它） |
| `chat.password` | 空 | 可选：已有云聊账号的密码 |
| `chat.room` | `HBM交流` | 房间名；服务器上现成的还有「大厅~ 都来看看吧(●'◡'●)」 |
| `chat.pollMillis` | `2000` | 拉消息间隔（毫秒） |
| `chat.timeoutMillis` | `10000` | 单次请求超时（毫秒） |
| `chat.historyLimit` | `300` | 本地保留多少条 |
| `chat.autoConnect` | `true` | 打开界面自动登录 |
| `chat.notify` | `false` | 消息提示：平板在背包里就常驻在线 + 右下角弹窗（界面三个点改） |
| `chat.useDisplayName` | `true` | 用云端昵称显示（关掉用登录名） |

`autoAccount` 关掉且没填账号时，界面照常打开，只提示「没有可用账号」，不会报错也不会崩。

> UUID 自动账号的密码是从 UUID 推出来的固定值，**不是安全凭据**：它只保证
> "每个玩家有自己的一格"。要安全就别用它，注册自己的云聊账号填进配置。

## 通信协议（照真实服务端，已实测）

端点：`https://liaotian.ysbdwz.dpdns.org`（用户自己的「云聊」服务）。
所有请求 `/json`，登录之后每个请求都带 `X-Auth: {"username":"<登录名>"}`。

### 1. 登录

```
POST /api/login
{ "username": "ysb", "password": "***" }
```

```json
{ "username": "ysb", "displayName": "斯博", "avatar": "A2" }
```

失败时返回 401 + `{"error":"用户不存在，请先注册"}`（客户端把 `error` 原文显示出来）。

### 2. 拉消息（**整个房间的历史，服务端没有 since / 没有消息 id**）

```
GET /api/messages/<URL 编码的房间名>
X-Auth: {"username":"ysb"}
```

```json
{"messages":[
  {"user":"ysb","avatar":"A2","text":"hello","timestamp":1788882677711},
  {"user":"gay","avatar":"A1","text":"hello","timestamp":1788882720068}
]}
```

字段：`user`（登录名）、`displayName`（可选）、`avatar`、`text`、`timestamp`（毫秒）、
`type`（`"file"` = 文件消息）、`ai`（AI 回复）。

### 3. 发消息

```
POST /api/messages/<URL 编码的房间名>
X-Auth: {"username":"ysb"}

{ "text": "稳，温度 1200" }
```

```json
{ "message": { "user":"ysb", "text":"稳，温度 1200", "timestamp":1788883671310 } }
```

### 4. 发文件 / 截图（`POST /api/files/upload`）

```
POST /api/files/upload
X-Auth: {"username":"ysb"}

{ "conv":"room:HBM交流", "name":"截图.png", "path":"",
  "size":253621, "type":"image/png", "data":"<base64>" }
```

`conv` 必须是 `room:`+房间名（实测这样才落进 `GET /api/messages/房间`）。
返回 `{"message":{...,"type":"file","file":{"id":..,"name":..,"size":..,"path":..}}}`，
file 消息下载走 `GET /api/files/<id>`。单文件上限 2MB（网页前端同样限制）。

### 5. 房间列表（连接时取一次，用来确认房间名拼对）

```
GET /api/rooms
→ {"rooms":[{"name":"HBM交流","password":false}, ...]}
```

### 客户端为什么每次整份替换

服务端只给"整个房间的历史"，没有增量接口。所以客户端每轮把列表**整份替换**，
本地回显的那条在下一轮被服务端版本覆盖（去重靠 `user + timestamp + text`）。
这不是偷懒：有增量接口时再改 `ChatTransport` 的实现就行，`ChatClient` 不用动。

## HBMZZ 联动

- 软依赖：`after:hbmzz`。装了就一起用，没装也能单独跑。
- 检测到 HBMZZ 时，物品提示里会标一行「已检测到 HBMZZ」。
- 对外暴露 `com.hbmzzpj.th.integration.THChatApi`（**仅客户端**）：

```java
THChatApi.send("反应堆 3 号温度超标");   // false = 当前没连上
boolean online = THChatApi.isOnline();
List<ChatMessage> msgs = THChatApi.messages();
```

HBMZZ 那边要"机器报警顺手发一条到聊天"的话，直接调这一行就够，不用管传输层。

---

## 代码结构

```
src/main/java/com/hbmzzpj/th/
├─ THMod.java                主类（@Mod，软依赖 after:hbmzz）
├─ THConfig.java             配置（端点/频道/轮询间隔/令牌/历史上限）
├─ THCommonProxy.java        服务端代理（什么都不做）
├─ item/
│  ├─ THItems.java           物品注册
│  └─ ItemChatTablet.java    聊天平板：右键开界面（客户端）
├─ client/
│  ├─ THClientProxy.java     客户端代理 + 客户端 tick
│  ├─ ChatClient.java        一个后台线程 + 两条队列：连接 / 轮询 / 发送 / 退避重连
│  ├─ ChatMessage.java       一条消息（含 file 字段）
│  ├─ ChatHistory.java       本地历史（config/hbmzzpj_th/history-<频道>.json）
│  ├─ GuiChatTablet.java     聊天界面（折行、滚动、状态灯、媒体链接、Enter 发送）
│  ├─ MediaFile.java         云聊 file 字段的数据模型
│  ├─ MediaFiles.java        文件下载/缓存/类型识别（图片/音频）
│  ├─ FfmpegBridge.java      反射复用 HBMZZ 下载的 ffmpeg，解码成 PCM
│  ├─ MusicPlayer.java       SourceDataLine 播放 PCM，暂停/音量
│  ├─ GuiMusic.java          音乐播放器界面（列表 + 在线链接 + 控制）
│  ├─ GuiImageView.java      图片查看器（缩放/平移）
│  ├─ GuiImageGallery.java   聊天图片库
│  └─ GuiScreenshots.java    截图列表（缩略图 + 点击发送）
├─ transport/
│  ├─ ChatTransport.java     传输层接口（加 WebSocket 只加实现类）
│  ├─ YunLiaoTransport.java  云聊实现：登录/拉消息/发消息/发文件
└─ integration/
   ├─ HbmzzIntegration.java  HBMZZ 检测
   └─ THChatApi.java         给别的模组用的聊天接口
```

### 线程模型（重要）

- **后台线程**（`HBMZZPJ-TH-Chat`）：连接、轮询、发送。只碰传输层和两条队列，
  **不碰** Minecraft 的任何对象。
- **客户端线程**：每 tick `ChatClient.pump()` 把队列搬进消息表，界面只读内存。

所以网络卡住最多状态灯变红，**不会卡画面**。重连用退避（1s→2s→4s→…→15s 封顶），
成功一次清零。

---

## 构建

```bash
export JAVA_HOME=<JDK 8>          # 需要带 tools.jar 的完整 JDK
./gradlew build --offline         # 产物在 build/libs/
```

本项目复用 HBMZZ 主仓库那套已验证的 ForgeGradle 2.3 配置（Gradle 4.10.3、JDK 8、
`--offline` 用本地缓存），不需要联网。

---

## 已知限制

- 只做了 HTTP 轮询（1.5 秒间隔）。要做"服务端推"就实现一个 `ChatTransport` 的
  WebSocket 版本，`ChatClient` 不用改。
- 没有账号体系：`sender` 就是玩家名，服务端如果需要鉴权，用 `chat.token` + 自己在
  服务端校验。
- 消息正文上限 256 字符，单行折行显示（最多 4 行 + 省略号）。
- 聊天走玩家客户端直连，**服务端不需要装这个模组**；反过来，服务端装了但玩家没装，
  也只是这个玩家看不到平板。
