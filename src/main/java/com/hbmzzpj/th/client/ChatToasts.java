package com.hbmzzpj.th.client;

import java.util.ArrayList;
import java.util.List;

import com.hbmzzpj.th.THConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * 右下角的消息弹窗。
 *
 * <h3>★ 为什么不用原版 Toast</h3>
 * 原版 {@code Toast} 是"系统通知"的样子（带图标、在右上、有声音），
 * 而且它只能通过 {@code GuiToast} 弹，样式改不动。聊天提示要的是
 * <b>右下角、窄条、多条叠着</b>，所以自己在 overlay 里画。
 *
 * <p>生命周期：每条 5 秒，最多同时叠 4 条，超出丢最旧的。
 * 界面开着（聊天平板界面）时不弹——你正在看，不需要提示。
 */
public class ChatToasts {

    /** 一条提示 */
    private static final class Entry {
        String sender;
        String text;
        long born;
        long life;
    }

    private static final List<Entry> QUEUE = new ArrayList<Entry>();
    private static final int W = 150;
    private static final int H = 24;
    private static final int GAP = 4;
    private static final int MAX = 4;

    /** 客户端 tick 里搬队列（不开界面也要搬） */
    public static void pump() {
        ChatClient chat = ChatClient.get();
        if (!THConfig.notify) {
            // 关掉提示时把待弹的清掉，免得开了之后一次弹一堆旧的
            while (chat.pollToast() != null) {
                // drop
            }
            return;
        }
        // 界面开着就不弹
        if (Minecraft.getMinecraft().currentScreen instanceof GuiChatTablet) {
            while (chat.pollToast() != null) {
                // drop
            }
            return;
        }
        ChatMessage m;
        while ((m = chat.pollToast()) != null) {
            Entry e = new Entry();
            e.sender = m.shownName();
            e.text = m.text == null ? "" : m.text;
            e.born = System.currentTimeMillis();
            e.life = 5000L;
            QUEUE.add(e);
            while (QUEUE.size() > MAX) {
                QUEUE.remove(0);
            }
        }
        long now = System.currentTimeMillis();
        QUEUE.removeIf(e -> now - e.born > e.life);
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        if (QUEUE.isEmpty() || !THConfig.notify) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen instanceof GuiChatTablet) {
            return;
        }
        int sw = event.getResolution().getScaledWidth();
        int sh = event.getResolution().getScaledHeight();
        long now = System.currentTimeMillis();
        int y = sh - 8 - H;
        // 从下往上叠
        for (int i = QUEUE.size() - 1; i >= 0; i--) {
            Entry e = QUEUE.get(i);
            float age = (now - e.born) / (float) e.life;
            // 最后 0.6 秒淡出（只淡背景，文字保持可读）
            float fade = age > 0.88F ? Math.max(0.0F, 1.0F - (age - 0.88F) / 0.12F) : 1.0F;
            int x = sw - 8 - W;
            int bg = ((int) (0xF0 * fade) << 24) | 0x1B1D20;
            Gui.drawRect(x, y, x + W, y + H, bg);
            Gui.drawRect(x, y, x + 3, y + H, 0xFFE0A32E);
            String head = e.sender;
            int hw = mc.fontRenderer.getStringWidth(head);
            mc.fontRenderer.drawString(head, x + 8, y + 4, 0xFFE0A32E);
            String body = mc.fontRenderer.trimStringToWidth(e.text, W - 16 - hw - 4);
            mc.fontRenderer.drawString(body, x + 8 + hw + 4, y + 4, 0xFFEDE6D6);
            y -= H + GAP;
        }
    }

    /** 界面上切开关时给一句即时反馈 */
    public static void info(String sender, String text) {
        Entry e = new Entry();
        e.sender = sender;
        e.text = text;
        e.born = System.currentTimeMillis();
        e.life = 2200L;
        QUEUE.add(e);
        while (QUEUE.size() > MAX) {
            QUEUE.remove(0);
        }
    }
}
