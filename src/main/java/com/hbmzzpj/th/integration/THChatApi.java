package com.hbmzzpj.th.integration;

import java.util.List;

import com.hbmzzpj.th.client.ChatClient;
import com.hbmzzpj.th.client.ChatMessage;

/**
 * 给别的模组用的聊天接口（HBMZZ 那边可以直接调）。
 *
 * <p>★ 只能在<b>客户端</b>用：聊天是玩家客户端直连服务器，服务端上没有这条连接。
 *
 * <pre>
 * THChatApi.send("反应堆 3 号温度超标");
 * int n = THChatApi.unread();          // 界面关着的时候攒了几条
 * </pre>
 */
public final class THChatApi {

    private THChatApi() {
    }

    /** 发一条消息；返回 false = 当前没连上 */
    public static boolean send(String text) {
        ChatClient c = ChatClient.get();
        if (!c.isRunning()) {
            return false;
        }
        c.send(text);
        return true;
    }

    /** 当前消息表（只读，别改） */
    public static List<ChatMessage> messages() {
        return ChatClient.get().messages;
    }

    /** 是否在线 */
    public static boolean isOnline() {
        return ChatClient.get().state == ChatClient.State.ONLINE;
    }

    /** 界面关着的时候攒下的消息数（近似：最近 60 秒内收到的） */
    public static int recentCount() {
        long now = System.currentTimeMillis();
        int n = 0;
        for (ChatMessage m : messages()) {
            if (now - m.timestamp < 60000L) {
                n++;
            }
        }
        return n;
    }
}
