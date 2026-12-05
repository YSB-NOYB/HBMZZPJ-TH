package com.hbmzzpj.th.client;

/**
 * 一条聊天消息。
 *
 * <p>字段名和服务器的 JSON 对齐（{@code id / sender / text / time}），
 * 多出来的字段忽略 —— 服务器加字段不会让老客户端出错。
 */
public class ChatMessage implements Comparable<ChatMessage> {

    /** 服务器分配的全局序号；本地刚发出去的还没拿到号时是 0 */
    public long id;
    /** 发送者显示名 */
    public String sender = "";
    /** 正文（单行） */
    public String text = "";
    /** 服务器时间戳（毫秒） */
    public long time;

    public ChatMessage() {
    }

    public ChatMessage(long id, String sender, String text, long time) {
        this.id = id;
        this.sender = sender;
        this.text = text;
        this.time = time;
    }

    /** 自己发的？（显示时右对齐、换色） */
    public boolean isMine(String me) {
        return me != null && me.equals(sender);
    }

    @Override
    public int compareTo(ChatMessage o) {
        if (id != o.id) {
            return Long.compare(id, o.id);
        }
        return Long.compare(time, o.time);
    }

    /** 时间显示成 HH:mm */
    public String clock() {
        if (time <= 0L) {
            return "--:--";
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(time);
        return String.format("%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY),
                c.get(java.util.Calendar.MINUTE));
    }
}
