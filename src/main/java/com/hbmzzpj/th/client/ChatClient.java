package com.hbmzzpj.th.client;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.THMod;
import com.hbmzzpj.th.transport.ChatTransport;
import com.hbmzzpj.th.transport.YunLiaoTransport;

/**
 * 聊天客户端：<b>一个后台线程 + 两条队列</b>，界面永远不等网络。
 *
 * <h3>★ 和云聊接口对齐的一点：服务端给的是"整个房间的历史"</h3>
 * 云聊没有 {@code since} 也没有消息 id，{@code GET /api/messages/<房间>}
 * 每次返回全部。所以这里的做法是：每轮拉到的最新列表<b>整份替换</b>内存表
 * （服务端是唯一真相），本地刚发的先回显一条，等下一轮被服务端版本覆盖。
 *
 * <h3>线程模型</h3>
 * 后台线程只碰传输层与队列；界面只读 {@link #messages}；
 * {@link #pump()} 在客户端 tick 里把队列搬进表。
 */
public final class ChatClient {

    public enum State {
        IDLE, CONNECTING, ONLINE, OFFLINE
    }

    private static final ChatClient INSTANCE = new ChatClient();

    public static ChatClient get() {
        return INSTANCE;
    }

    /** 界面读的消息表（客户端线程独占） */
    public final List<ChatMessage> messages = new ArrayList<ChatMessage>();
    public volatile State state = State.IDLE;
    public volatile String statusText = "未连接";
    /** 我的登录名（判定"我发的"用这个） */
    public volatile String me = "";
    /** 我的显示名（标题栏用） */
    public volatile String myDisplay = "";
    /** 房间名 */
    public volatile String room = "";

    private final ConcurrentLinkedQueue<List<ChatMessage>> snapshots =
            new ConcurrentLinkedQueue<List<ChatMessage>>();
    private final ConcurrentLinkedQueue<ChatMessage> echoes = new ConcurrentLinkedQueue<ChatMessage>();
    private final ConcurrentLinkedQueue<String> outbox = new ConcurrentLinkedQueue<String>();
    /** 待上传的截图（截图面板点一下丢进来，后台线程上传） */
    private final ConcurrentLinkedQueue<File> fileOutbox = new ConcurrentLinkedQueue<File>();
    private final ConcurrentLinkedQueue<String> notices = new ConcurrentLinkedQueue<String>();
    /** 待弹窗的新消息（界面关着时用；界面开着就不弹） */
    private final ConcurrentLinkedQueue<ChatMessage> toastQueue =
            new ConcurrentLinkedQueue<ChatMessage>();
    /** 上一轮的消息 key 集合，用来判断"哪些是新的" */
    private java.util.Set<String> lastKeys = new java.util.HashSet<String>();

    private ChatTransport transport;
    /** 玩家的 UUID（UUID 自动账号用） */
    private String playerUuid = "";
    /** 玩家的名字（UUID 账号的昵称） */
    private String playerName = "";
    private Thread worker;
    private volatile boolean running;
    private volatile boolean historyLoaded;
    private volatile boolean dirty;

    private ChatClient() {
    }

    // ---------------------------------------------------------------- 生命周期

    /** 界面打开时把玩家身份交给客户端（UUID 自动账号要用） */
    public void player(String uuid, String name) {
        this.playerUuid = uuid == null ? "" : uuid;
        this.playerName = name == null ? "" : name;
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        String user;
        String pass;
        boolean auto;
        if (THConfig.hasCredentials()) {
            // ① 玩家自己填了云聊账号 → 用他的
            user = THConfig.username.trim();
            pass = THConfig.password;
            auto = false;
        } else if (THConfig.autoAccount && !playerUuid.isEmpty()) {
            // ② 默认：用玩家 UUID 派生一个云聊账号（每个玩家一个，互不干扰）
            String u = playerUuid.replace("-", "");
            user = "mc" + u;
            pass = "th" + u;
            auto = true;
        } else {
            state = State.IDLE;
            statusText = "没有可用账号：配置里填 username/password，或打开 autoAccount";
            return;
        }
        me = user;
        myDisplay = auto && !playerName.isEmpty() ? playerName : user;
        room = THConfig.room;
        if (!historyLoaded) {
            messages.clear();
            messages.addAll(ChatHistory.load(THConfig.room));
            historyLoaded = true;
        }
        transport = new YunLiaoTransport(THConfig.baseUrl(), THConfig.room,
                user, pass, auto, playerName);
        running = true;
        state = State.CONNECTING;
        statusText = "正在登录云聊…";
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "HBMZZPJ-TH-Chat");
        worker.setDaemon(true);
        worker.start();
    }

    public synchronized void stop() {
        running = false;
        if (transport != null) {
            try {
                transport.close();
            } catch (Throwable ignored) {
            }
        }
        worker = null;
        state = State.IDLE;
        statusText = "已断开";
        save();
    }

    public boolean isRunning() {
        return running;
    }

    /** 发一条（界面调） */
    public void send(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || t.length() > 256) {
            return;
        }
        if (!running) {
            notices.add("离线：消息没有发出去");
            return;
        }
        outbox.add(t);
    }

    /**
     * 发一张截图（界面调）。走和文字消息一样的后台队列：上传成功后服务端回执
     * 会作为一条 file 消息回到消息表；网络问题不卡界面，只在状态栏提示。
     */
    public void sendScreenshot(File file) {
        if (file == null || !file.isFile()) {
            notices.add("截图不存在：" + (file == null ? "null" : file.getName()));
            return;
        }
        if (!running) {
            // 兜底重连：点发送时连接恰好断了（或刚从别的界面切过来），
            // 有账号就立刻拉起来，把截图排队；没账号才明确告诉用户发不出去。
            if (THConfig.canLogin() && !playerUuid.isEmpty()) {
                start();
            }
            if (!running) {
                notices.add("离线：截图没有发出去（没登录或没拿到账号）");
                return;
            }
        }
        fileOutbox.add(file);
        notices.add("正在上传截图：" + file.getName());
    }

    public static void pump() {
        INSTANCE.pumpInternal();
    }

    private void pumpInternal() {
        for (String n = notices.poll(); n != null; n = notices.poll()) {
            statusText = n;
        }
        // 服务端整份替换
        List<ChatMessage> snap;
        while ((snap = snapshots.poll()) != null) {
            java.util.Set<String> nowKeys = new java.util.HashSet<String>();
            for (ChatMessage m : snap) {
                nowKeys.add(m.key());
            }
            // ★ 新消息 = 这一轮有、上一轮没有的；自己发的不弹
            if (!lastKeys.isEmpty()) {
                for (ChatMessage m : snap) {
                    if (!lastKeys.contains(m.key()) && !m.isMine(me)) {
                        toastQueue.add(m);
                    }
                }
            }
            lastKeys = nowKeys;
            messages.clear();
            messages.addAll(snap);
            java.util.Collections.sort(messages);
            dirty = true;
        }
        ChatMessage echo;
        while ((echo = echoes.poll()) != null) {
            boolean dup = false;
            for (ChatMessage m : messages) {
                if (m.key().equals(echo.key())) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                messages.add(echo);
                java.util.Collections.sort(messages);
                dirty = true;
            }
        }
        String out;
        while ((out = outbox.poll()) != null) {
            // 本地回显（服务端下一轮会把它带回来，去重靠 key）
            ChatMessage local = new ChatMessage();
            local.user = me;
            local.displayName = myDisplay;
            local.text = out;
            local.timestamp = System.currentTimeMillis();
            messages.add(local);
            dirty = true;
            post(out);
        }
        if (dirty) {
            dirty = false;
            save();
        }
    }

    /** 取走一条待弹窗的消息（界面/overlay 调） */
    public ChatMessage pollToast() {
        return toastQueue.poll();
    }

    private void save() {
        if (!historyLoaded) {
            return;
        }
        ChatHistory.save(THConfig.room, messages);
    }

    // ---------------------------------------------------------------- 后台线程

    private void loop() {
        int backoff = 1000;
        while (running) {
            try {
                if (state != State.ONLINE) {
                    transport.connect();
                    if (transport instanceof YunLiaoTransport) {
                        YunLiaoTransport t = (YunLiaoTransport) transport;
                        if (t.displayName != null && !t.displayName.isEmpty()) {
                            myDisplay = t.displayName;
                        }
                    }
                    state = State.ONLINE;
                    statusText = "在线 · " + THConfig.room + "（" + myDisplay + "）";
                    backoff = 1000;
                }
                snapshots.add(transport.fetch(0L, 0));
                drainFiles();
                sleep(THConfig.pollMillis);
            } catch (Throwable t) {
                state = State.OFFLINE;
                statusText = "离线：" + reason(t) + "（自动重试）";
                THMod.log.debug("云聊连接失败: {}", t.toString());
                sleep(backoff);
                backoff = Math.min(backoff * 2, 20000);
            }
        }
    }

    /** 后台线程：把队列里的截图一张张传上去，回执丢进 echoes（和文字消息一个待遇） */
    private void drainFiles() {
        File f;
        while (running && (f = fileOutbox.poll()) != null) {
            try {
                ChatMessage back = transport.sendFile(f);
                if (back != null) {
                    echoes.add(back);
                    notices.add("截图已发送：" + f.getName());
                } else {
                    notices.add("截图上传没拿到回执：" + f.getName());
                }
            } catch (Throwable t) {
                notices.add("截图发送失败：" + reason(t));
            }
        }
    }

    private void post(String text) {
        try {
            ChatMessage back = transport.send(me, text);
            if (back != null) {
                // 服务端回执里的那条（带服务器时间），替换本地回显
                echoes.add(back);
            }
        } catch (Throwable t) {
            notices.add("发送失败：" + reason(t));
            state = State.OFFLINE;
        }
    }

    private static String reason(Throwable t) {
        String m = t.getMessage();
        String s = t.getClass().getSimpleName();
        return m == null ? s : (m.length() > 60 ? m.substring(0, 60) : m);
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
