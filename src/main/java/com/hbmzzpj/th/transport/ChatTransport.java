package com.hbmzzpj.th.transport;

import java.io.File;
import java.util.List;

import com.hbmzzpj.th.client.ChatMessage;

/**
 * 聊天传输层的接口：HTTP 轮询是默认实现，以后要加 WebSocket 推送只加一个实现类。
 *
 * <p>★ 约定：这些方法都会在<b>后台线程</b>被调用，实现里<b>不许</b>碰 Minecraft 的任何东西
 * （World、Minecraft、实体都不行）。要回给界面的东西一律丢进队列。
 */
public interface ChatTransport {

    /** 连接（或重新连接）并做一次健康检查 */
    void connect() throws Exception;

    /**
     * 拉取比 {@code sinceId} 新的消息。
     *
     * @param sinceId 已知的最大消息号（0 = 从头要最新的 limit 条）
     */
    List<ChatMessage> fetch(long sinceId, int limit) throws Exception;

    /** 发一条消息，返回服务器分配的消息（或 null = 成功但没回执） */
    ChatMessage send(String sender, String text) throws Exception;

    /**
     * 上传一个文件（当前只用来发截图）。返回服务端那条 file 消息；
     * 失败抛异常，由调用方转成界面提示。同样在后台线程调用。
     */
    ChatMessage sendFile(File file) throws Exception;

    /** 关掉连接 */
    void close();

    /** 给界面显示的名字 */
    String describe();
}
