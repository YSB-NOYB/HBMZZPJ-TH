package com.hbmzzpj.th.client;

/**
 * 一条消息 —— 字段与「云聊」接口一一对应。
 *
 * <p>云聊 {@code GET /api/messages/<房间>} 返回：
 * <pre>
 * {"messages":[{"user":"ysb","displayName":"斯博","avatar":"pic_1",
 *               "text":"hi","timestamp":1700000000000,"type":"file","file":{...},"ai":false}]}
 * </pre>
 * 这里只留用得上的几项；其余字段忽略。
 */
public class ChatMessage implements Comparable<ChatMessage> {

    /** 登录名（判定"是不是我发的"用这个） */
    public String user = "";
    /** 显示名（昵称） */
    public String displayName = "";
    /** 正文 */
    public String text = "";
    /** 毫秒时间戳 */
    public long timestamp;
    /** 类型："file" = 文件消息；null/空 = 普通文本 */
    public String type = "";
    /** 文件消息附带的 file 字段（图片/音频才用得上）；普通消息为 null */
    public MediaFile file;
    /** AI 发的？ */
    public boolean ai;

    public ChatMessage() {
    }

    /** 界面上显示的名字 */
    public String shownName() {
        if (com.hbmzzpj.th.THConfig.useDisplayName && displayName != null && !displayName.isEmpty()) {
            return displayName;
        }
        return user == null ? "?" : user;
    }

    /** 是不是我发的 */
    public boolean isMine(String meUser) {
        return meUser != null && meUser.equals(user);
    }

    /** 用于去重（服务端没有消息 id） */
    public String key() {
        return user + "\u0000" + timestamp + "\u0000" + (text == null ? "" : text);
    }

    @Override
    public int compareTo(ChatMessage o) {
        return Long.compare(timestamp, o.timestamp);
    }

    /** 时间显示成 HH:mm */
    public String clock() {
        if (timestamp <= 0L) {
            return "--:--";
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(timestamp);
        return String.format("%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY),
                c.get(java.util.Calendar.MINUTE));
    }
}
