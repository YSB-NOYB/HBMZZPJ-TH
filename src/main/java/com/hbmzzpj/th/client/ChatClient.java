package com.hbmzzpj.th.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.THMod;
import com.hbmzzpj.th.transport.ChatTransport;
import com.hbmzzpj.th.transport.HttpChatTransport;

/**
 * 聊天客户端：<b>一个后台线程 + 两条队列</b>，界面永远不等网络。
 *
 * <h3>线程模型</h3>
 * <ul>
 *   <li><b>后台线程</b>：连接、轮询、发送。只碰 {@link ChatTransport} 和两条队列，
 *       <b>不碰</b> Minecraft 的任何东西。</li>
 *   <li><b>客户端线程</b>：{@link #pump()} 每 tick 把队列搬进 {@link #messages}，
 *       界面直接读 {@code messages}。</li>
 * </ul>
 * 这样界面每帧都是"读内存"，网络卡住最多显示"离线"，不会卡画面。
 *
 * <h3>★ 为什么自己管重连</h3>
 * 这个端点是公网上的一个独立服务，可能重启、可能网络抖动、玩家也可能开着界面
 * 掉进传送门。重连用<b>退避</b>（1s、2s、4s…最多 15s），成功一次就清零，
 * 免得服务器一抖就每 1.5 秒砸一次请求。
 */
public final class ChatClient {

    /** 状态 */
    public enum State {
        /** 还没连 */
        IDLE,
        /** 正在连 */
        CONNECTING,
        /** 通了 */
        ONLINE,
        /** 断了，正在重试 */
        OFFLINE
    }

    private static final ChatClient INSTANCE = new ChatClient();

    public static ChatClient get() {
        return INSTANCE;
    }

    /** 界面读的消息表（客户端线程独占） */
    public final List<ChatMessage> messages = new ArrayList<ChatMessage>();
    /** 当前状态 */
    public volatile State state = State.IDLE;
    /** 状态说明（给界面看） */
    public volatile String statusText = "未连接";
    /** 我的显示名 */
    public volatile String me = "";

    private final ConcurrentLinkedQueue<ChatMessage> incoming = new ConcurrentLinkedQueue<ChatMessage>();
    private final ConcurrentLinkedQueue<String> outbox = new ConcurrentLinkedQueue<String>();
    private final ConcurrentLinkedQueue<String> notices = new ConcurrentLinkedQueue<String>();

    private ChatTransport transport;
    private Thread worker;
    private volatile boolean running;
    private volatile long lastId;
    private volatile boolean historyLoaded;
    private volatile boolean dirty;

    private ChatClient() {
    }

    // ---------------------------------------------------------------- 生命周期

    /** 开始连接（界面打开时调） */
    public synchronized void start() {
        if (running) {
            return;
        }
        if (!historyLoaded) {
            messages.clear();
            messages.addAll(ChatHistory.load(THConfig.channel));
            Collections.sort(messages);
            lastId = messages.isEmpty() ? 0L : messages.get(messages.size() - 1).id;
            historyLoaded = true;
        }
        transport = new HttpChatTransport(THConfig.baseUrl(), THConfig.channel);
        running = true;
        state = State.CONNECTING;
        statusText = "正在连接…";
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "HBMZZPJ-TH-Chat");
        worker.setDaemon(true);
        worker.start();
    }

    /** 断开（界面关掉时调；下次打开会重新连） */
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

    /** 发一条（界面调；立刻回显为"发送中"，服务端回执再补 id） */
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

    /** 客户端 tick：把队列搬进内存表 */
    public static void pump() {
        INSTANCE.pumpInternal();
    }

    private void pumpInternal() {
        boolean changed = false;
        for (String n = notices.poll(); n != null; n = notices.poll()) {
            statusText = n;
        }
        ChatMessage m;
        while ((m = incoming.poll()) != null) {
            // 去重：同一个 id 只留一条
            boolean dup = false;
            for (ChatMessage e : messages) {
                if (m.id > 0 && e.id == m.id) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                messages.add(m);
                if (m.id > lastId) {
                    lastId = m.id;
                }
                changed = true;
            }
        }
        String out;
        while ((out = outbox.poll()) != null) {
            // 先本地回显，服务端回执到了再补 id（不重复显示）
            ChatMessage local = new ChatMessage(0L, me, out, System.currentTimeMillis());
            messages.add(local);
            changed = true;
            post(out);
        }
        if (changed) {
            Collections.sort(messages);
            dirty = true;
        }
        if (dirty) {
            dirty = false;
            save();
        }
    }

    private void save() {
        if (!historyLoaded) {
            return;
        }
        ChatHistory.save(THConfig.channel, messages);
    }

    // ---------------------------------------------------------------- 后台线程

    private void loop() {
        int backoff = 1000;
        while (running) {
            try {
                if (state != State.ONLINE) {
                    transport.connect();
                    state = State.ONLINE;
                    statusText = "在线 · " + THConfig.channel;
                    backoff = 1000;
                }
                // 拉新消息
                List<ChatMessage> got = transport.fetch(lastId, 100);
                for (ChatMessage m : got) {
                    incoming.add(m);
                }
                sleep(THConfig.pollMillis);
            } catch (Throwable t) {
                state = State.OFFLINE;
                statusText = "离线：" + shortReason(t) + "，重试中…";
                THMod.log.debug("聊天连接失败: {}", t.toString());
                sleep(backoff);
                backoff = Math.min(backoff * 2, 15000);
            }
        }
    }

    private void post(String text) {
        try {
            ChatMessage back = transport.send(me, text);
            if (back != null && back.id > 0) {
                // 把本地回显那条补上 id，免得下次轮询又拉一遍
                for (ChatMessage e : messages) {
                    if (e.id == 0L && me.equals(e.sender) && e.text.equals(text)) {
                        e.id = back.id;
                        if (back.id > lastId) {
                            lastId = back.id;
                        }
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            notices.add("发送失败：" + shortReason(t));
            state = State.OFFLINE;
        }
    }

    private static String shortReason(Throwable t) {
        String s = t.getClass().getSimpleName();
        String m = t.getMessage();
        return m == null ? s : s + "(" + (m.length() > 40 ? m.substring(0, 40) : m) + ")";
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
