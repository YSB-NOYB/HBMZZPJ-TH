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

---

## 用法

- **右键**平板 → 打开聊天窗口。
- 底部输入框打字，**Enter** 发送；**↑/↓ / PgUp / PgDn** 或滚轮翻历史。
- 标题栏左边是小状态灯：
  - 绿 = 在线
  - 黄 = 正在连接
  - 红 = 离线（状态栏会写原因，比如超时、DNS、HTTP 500，并在后台自动重连）
- 关闭窗口会断开连接；下次打开重新连。**聊天记录**存在
  `config/hbmzzpj_th/history-<频道>.json`，跟着人走，换存档不丢。

---

## 配置（`config/hbmzzpj_th.cfg`）

| 键 | 默认 | 说明 |
|---|---|---|
| `chat.endpoint` | `https://liaotian.ysbdwz.dpdns.org` | 聊天服务器地址，不带结尾斜杠 |
| `chat.channel` | `global` | 频道名，同频道的人互相可见 |
| `chat.pollMillis` | `1500` | 轮询间隔（毫秒），300–60000 |
| `chat.timeoutMillis` | `8000` | 单次请求超时（毫秒） |
| `chat.token` | 空 | 可选的访问令牌，作为 `X-TH-Token` 头发送 |
| `chat.suffixWithWorld` | `false` | 名字后面缀服务器地址，避免不同服务器同名玩家撞名 |
| `chat.historyLimit` | `400` | 本地保留多少条 |
| `chat.autoConnect` | `true` | 打开界面自动连接 |

---

## 通信协议

端点：`{endpoint}`，默认 `https://liaotian.ysbdwz.dpdns.org`。
所有请求/响应都是 `application/json; charset=utf-8`；可选头 `X-TH-Token: <token>`。

### 拉取新消息

```
GET {endpoint}/api/messages?channel=<频道>&since=<已知最大消息号>&limit=<n>
```

```json
{
  "messages": [
    { "id": 12, "sender": "斯博", "text": "反应堆稳住了吗", "time": 1700000000000 }
  ]
}
```

- `since` = 客户端已知的最大 `id`；传 `0` 表示"给我最新的 limit 条"。
- `time` 是毫秒时间戳；缺省时客户端用本地时间。
- 其它字段忽略，服务端加字段不会让老客户端出错。

### 发送

```
POST {endpoint}/api/send
Content-Type: application/json

{ "channel": "global", "sender": "斯博", "text": "稳，温度 1200" }
```

回执可以是下面两种，客户端都认：

```json
{ "ok": true, "id": 13 }
```
```json
{ "message": { "id": 13, "sender": "斯博", "text": "稳，温度 1200", "time": 1700000001000 } }
```

非 2xx 一律按失败处理，界面上会显示"发送失败：…"。

### 服务端最小实现（伪代码）

```python
@app.get("/api/messages")
def messages(channel: str, since: int = 0, limit: int = 100):
    rows = db.query("SELECT id,sender,text,time FROM msg WHERE channel=? AND id>? "
                    "ORDER BY id LIMIT ?", channel, since, limit)
    return {"messages": [dict(r) for r in rows]}

@app.post("/api/send")
def send(body: dict):
    mid = db.insert("INSERT INTO msg(channel,sender,text,time) VALUES(?,?,?,?)",
                    body["channel"], body["sender"], body["text"], now_ms())
    return {"ok": True, "id": mid}
```

---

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
│  ├─ ChatMessage.java       一条消息
│  ├─ ChatHistory.java       本地历史（config/hbmzzpj_th/history-<频道>.json）
│  └─ GuiChatTablet.java     聊天界面（折行、滚动、状态灯、Enter 发送）
├─ transport/
│  ├─ ChatTransport.java     传输层接口（以后加 WebSocket 只加实现类）
│  └─ HttpChatTransport.java HTTP 轮询实现（上面的协议）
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
