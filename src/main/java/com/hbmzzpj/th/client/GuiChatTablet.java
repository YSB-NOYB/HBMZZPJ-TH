package com.hbmzzpj.th.client;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.hbmzzpj.th.THConfig;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 聊天平板界面。
 *
 * <h3>布局</h3>
 * <pre>
 * ┌────────────────────────────────────┐
 * │ 聊天平板   在线 · global        [x] │  ← 标题 + 状态
 * │────────────────────────────────────│
 * │ [12:04] 斯博：今天的DMR稳住了吗     │  ← 消息（可滚动、自动贴底）
 * │ [12:05] 老王：稳，温度 1200         │
 * │ ...                                 │
 * │────────────────────────────────────│
 * │ [输入框                    ] [发送] │
 * └────────────────────────────────────┘
 * </pre>
 *
 * <p>★ 界面<b>不等网络</b>：打开时启动后台连接，之后每帧只读内存里的消息表；
 * 状态栏会显示在线/离线与原因，离线时输入框仍然可用，但发送会提示发不出去。
 */
public class GuiChatTablet extends GuiScreen {

    /** 面板尺寸 */
    private static final int W = 320;
    private static final int H = 200;
    /** 一条消息最多折几行 */
    private static final int MAX_LINES = 4;

    /** 右上角"三个点"按钮的尺寸（点开/关消息提示） */
    private static final int DOTS_W = 22;
    private static final int DOTS_H = 12;
    /** 标题栏 ♪ / ▣ / 截 按钮：音乐 / 图片库 / 截图列表 */
    private static final int TBTN_W = 16;
    private static final int TBTN_H = 12;

    private int left;
    private int top;
    private GuiTextField input;
    /** 滚动偏移（0 = 贴底） */
    private int scroll;

    /** 可点击的媒体链接区域（每帧重画时收集）：x1,y1,x2,y2,消息 */
    private final List<int[]> mediaHits = new ArrayList<int[]>();
    private final List<ChatMessage> mediaMsgs = new ArrayList<ChatMessage>();

    public GuiChatTablet() {
        this.width = W;
        this.height = H;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        left = (this.width - W) / 2;
        top = (this.height - H) / 2;
        if (left < 0) {
            left = 0;
        }
        if (top < 0) {
            top = 0;
        }
        input = new GuiTextField(0, this.fontRenderer, left + 8, top + H - 26, W - 76, 18);
        input.setMaxStringLength(256);
        input.setFocused(true);
        // ★ 默认用玩家 UUID 派生云聊账号；玩家自己填了账号就用他自己的
        if (mc.player != null) {
            ChatClient.get().player(mc.player.getUniqueID().toString(), mc.player.getName());
        }
        TabletPresence.markPresent();
        if (THConfig.autoConnect && THConfig.canLogin()) {
            ChatClient.get().start();
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        // ★ 不在这里无条件 stop：点开截图/音乐/图片库子面板时主界面也会关，
        //   一刀切 stop 会让子面板里的发送永远"离线"。连不连交给 TabletPresence
        //   按"背包里有没有平板 + 有没有开着面板"每 0.5 秒判断一次。
        //   真正退场（背包没平板、notify 也关）时 tick 自然会 stop。
        super.onGuiClosed();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        ChatClient chat = ChatClient.get();

        // 外框：深底 + 金属边（和 HBMZZ 的面板一个味道）
        Gui.drawRect(left - 2, top - 2, left + W + 2, top + H + 2, 0xFF6B6B6B);
        Gui.drawRect(left, top, left + W, top + H, 0xFF1B1D20);
        Gui.drawRect(left, top, left + W, top + 20, 0xFF2A2E33);
        // 状态灯
        int led = chat.state == ChatClient.State.ONLINE ? 0xFF4CD964
                : (chat.state == ChatClient.State.CONNECTING ? 0xFFFFCC00 : 0xFFE04A4A);
        Gui.drawRect(left + 8, top + 7, left + 14, top + 13, led);

        this.fontRenderer.drawString("聊天平板", left + 20, top + 6, 0xFFEDE6D6);
        String roomLabel = "· " + (chat.room == null || chat.room.isEmpty() ? THConfig.room : chat.room);
        this.fontRenderer.drawString(roomLabel, left + 76, top + 6, 0xFF9A9186);
        // 右上角三个点：消息提示开关（亮 = 开）
        int dotsX = left + W - DOTS_W - 4;
        int dotsY = top + 4;
        boolean on = THConfig.notify;
        Gui.drawRect(dotsX, dotsY, dotsX + DOTS_W, dotsY + DOTS_H,
                on ? 0xFF2E4A2E : 0xFF2A2E33);
        int dotColor = on ? 0xFF8FD98F : 0xFF6E6E6E;
        for (int i = 0; i < 3; i++) {
            int dx = dotsX + 5 + i * 6;
            Gui.drawRect(dx, dotsY + 5, dx + 3, dotsY + 8, dotColor);
        }
        // ♪ 音乐 / ▣ 图片库 / 截 截图列表 三个快捷入口
        int musicX = musicBtnX();
        int imageX = imageBtnX();
        int shotX = shotBtnX();
        Gui.drawRect(musicX, dotsY, musicX + TBTN_W, dotsY + TBTN_H, 0xFF2A2E33);
        Gui.drawRect(imageX, dotsY, imageX + TBTN_W, dotsY + TBTN_H, 0xFF2A2E33);
        Gui.drawRect(shotX, dotsY, shotX + TBTN_W, dotsY + TBTN_H, 0xFF2A2E33);
        this.fontRenderer.drawString("♪", musicX + 4, dotsY + 2, 0xFF8FD98F);
        this.fontRenderer.drawString("▣", imageX + 3, dotsY + 2, 0xFFB8D8FF);
        this.fontRenderer.drawString("截", shotX + 3, dotsY + 2, 0xFFE0A32E);

        String status = this.fontRenderer.trimStringToWidth(chat.statusText, shotX - 6 - (left + 134));
        this.fontRenderer.drawString(status,
                shotX - 6 - this.fontRenderer.getStringWidth(status), top + 6,
                chat.state == ChatClient.State.ONLINE ? 0xFF8FD98F : 0xFFE0A32E);

        // 消息区
        int listTop = top + 24;
        int listBottom = top + H - 30;
        drawMessages(chat, listTop, listBottom, mouseX, mouseY);

        // 输入框 + 发送提示
        input.drawTextBox();
        if (input.getText().isEmpty() && !input.isFocused()) {
            this.fontRenderer.drawString("点这里打字…", left + 12, top + H - 22, 0xFF6E6E6E);
        }
        this.fontRenderer.drawString(THConfig.notify ? "提示：开" : "提示：关",
                left + W - 96, top + H - 22, THConfig.notify ? 0xFF8FD98F : 0xFF6E6E6E);
        this.fontRenderer.drawString("Enter 发送", left + W - 48, top + H - 22, 0xFF6E6E6E);

        // 滚动条
        int total = totalLines(chat);
        int visible = (listBottom - listTop) / 10;
        if (total > visible) {
            int barX = left + W - 5;
            Gui.drawRect(barX, listTop, barX + 3, listBottom, 0xFF2A2E33);
            int h = Math.max(12, (listBottom - listTop) * visible / total);
            int maxScroll = total - visible;
            int y = listTop + (listBottom - listTop - h) * (maxScroll - scroll) / Math.max(1, maxScroll);
            Gui.drawRect(barX, y, barX + 3, y + h, 0xFF6B6B6B);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /** 画消息（从底部往上排，scroll=0 是最新一条贴底） */
    private void drawMessages(ChatClient chat, int listTop, int listBottom, int mouseX, int mouseY) {
        mediaHits.clear();
        mediaMsgs.clear();
        List<String> lines = new ArrayList<String>();
        List<Integer> colors = new ArrayList<Integer>();
        List<ChatMessage> lineMsg = new ArrayList<ChatMessage>();
        String me = chat.me;
        for (ChatMessage m : chat.messages) {
            String head = "[" + m.clock() + "] " + m.shownName() + "：";
            boolean mine = m.isMine(me);
            int color = mine ? 0xFFB8D8FF : 0xFFEDE6D6;
            int headColor = mine ? 0xFF7FA8D8 : 0xFFE0A32E;
            // ★ 文件消息渲染成可点击链接：图片/音乐/普通文件
            if (m.file != null && m.file.valid() && "file".equals(m.type)) {
                String name = m.file.name == null ? "文件" : m.file.name;
                String kind;
                int linkColor;
                if (MediaFiles.isImage(name)) {
                    kind = "▣ 图片";
                    linkColor = 0xFF8FD98F;
                } else if (MediaFiles.isAudio(name)) {
                    kind = "♪ 音乐";
                    linkColor = 0xFFB8D8FF;
                } else {
                    kind = "📎 文件";
                    linkColor = 0xFFE0A32E;
                }
                if (name.length() > 26) {
                    name = name.substring(0, 26) + "…";
                }
                lines.add(head + kind + " " + name);
                colors.add(linkColor);
                lineMsg.add(m);
                continue;
            }
            // ★ 折行：一条消息最多折 MAX_LINES 行，超出打省略号（聊天不是小说）
            List<String> wrapped = this.fontRenderer.listFormattedStringToWidth(
                    (m.text == null ? "" : m.text), W - 40);
            if (wrapped.isEmpty()) {
                wrapped.add("");
            }
            for (int i = 0; i < Math.min(wrapped.size(), MAX_LINES); i++) {
                String body = wrapped.get(i);
                if (i == MAX_LINES - 1 && wrapped.size() > MAX_LINES) {
                    body = body + "…";
                }
                lines.add((i == 0 ? head : "    ") + body);
                colors.add(i == 0 ? headColor : color);
                lineMsg.add(null);
            }
        }
        // 从底往上画
        int y = listBottom - 10;
        int skip = scroll;
        for (int i = lines.size() - 1; i >= 0 && y >= listTop; i--) {
            if (skip > 0) {
                skip--;
                continue;
            }
            String s = lines.get(i);
            this.fontRenderer.drawString(s, left + 8, y, colors.get(i).intValue());
            ChatMessage linked = lineMsg.get(i);
            if (linked != null && linked.file != null
                    && (MediaFiles.isImage(linked.file.name) || MediaFiles.isAudio(linked.file.name))) {
                int tw = this.fontRenderer.getStringWidth(s);
                mediaHits.add(new int[]{left + 8, y - 1, left + 8 + tw, y + 9});
                mediaMsgs.add(linked);
            }
            y -= 10;
        }
        if (lines.isEmpty()) {
            String hint = THConfig.canLogin()
                    ? "还没有消息。说点什么？"
                    : "没有可用账号：配置里填 username/password，或打开 autoAccount";
            this.fontRenderer.drawString(hint, left + 8, listTop + 4, 0xFF6E6E6E);
        }
    }

    private int totalLines(ChatClient chat) {
        int n = 0;
        for (ChatMessage m : chat.messages) {
            if (m.file != null && m.file.valid() && "file".equals(m.type)) {
                n += 1;
                continue;
            }
            List<String> wrapped = this.fontRenderer.listFormattedStringToWidth(
                    m.text == null ? "" : m.text, W - 40);
            n += Math.max(1, Math.min(wrapped.size(), MAX_LINES));
        }
        return n;
    }

    private int musicBtnX() {
        return left + W - DOTS_W - 4 - TBTN_W - 6;
    }

    private int imageBtnX() {
        return left + W - DOTS_W - 4 - TBTN_W * 2 - 8;
    }

    private int shotBtnX() {
        return left + W - DOTS_W - 4 - TBTN_W * 3 - 10;
    }

    /** 点开图片或音频 */
    private void openMedia(MediaFile mf) {
        if (MediaFiles.isImage(mf.name)) {
            mc.displayGuiScreen(new GuiImageView(this, mf));
        } else if (MediaFiles.isAudio(mf.name)) {
            // 音频直接丢给播放器，界面切到音乐播放器看状态
            MusicPlayer.get().stop();
            loadingAudio(mf);
            mc.displayGuiScreen(new GuiMusic(this));
        }
    }

    private void loadingAudio(final MediaFile mf) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                File f = MediaFiles.get(mf);
                if (f != null) {
                    MusicPlayer.get().play(mf.name, f);
                }
            }
        }, "HBMZZPJ-TH-AudioLoad");
        t.setDaemon(true);
        t.start();
    }

    // ---------------------------------------------------------------- 输入

    @Override
    protected void keyTyped(char c, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(null);
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN) {
            String text = input.getText();
            if (!text.trim().isEmpty()) {
                ChatClient.get().send(text);
                input.setText("");
                scroll = 0;
            }
            return;
        }
        // 上/下/PgUp/PgDn 翻消息
        if (keyCode == Keyboard.KEY_UP) {
            scroll++;
            return;
        }
        if (keyCode == Keyboard.KEY_DOWN) {
            scroll = Math.max(0, scroll - 1);
            return;
        }
        if (keyCode == Keyboard.KEY_PRIOR) {
            scroll += 8;
            return;
        }
        if (keyCode == Keyboard.KEY_NEXT) {
            scroll = Math.max(0, scroll - 8);
            return;
        }
        input.textboxKeyTyped(c, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        // 三个点：开关消息提示
        int dotsX = left + W - DOTS_W - 4;
        int dotsY = top + 4;
        if (mouseX >= dotsX && mouseX < dotsX + DOTS_W && mouseY >= dotsY && mouseY < dotsY + DOTS_H) {
            boolean on = !THConfig.notify;
            THConfig.setNotify(on);
            ChatToasts.info("消息提示", on ? "已打开：平板在背包里就一直在线的" : "已关闭");
            if (on) {
                // 立刻连一次，不用等界面关掉
                TabletPresence.tick();
            }
            return;
        }
        // ♪ 音乐 / ▣ 图片库
        if (mouseX >= musicBtnX() && mouseX < musicBtnX() + TBTN_W
                && mouseY >= dotsY && mouseY < dotsY + TBTN_H) {
            mc.displayGuiScreen(new GuiMusic(this));
            return;
        }
        if (mouseX >= imageBtnX() && mouseX < imageBtnX() + TBTN_W
                && mouseY >= dotsY && mouseY < dotsY + TBTN_H) {
            mc.displayGuiScreen(new GuiImageGallery(this));
            return;
        }
        if (mouseX >= shotBtnX() && mouseX < shotBtnX() + TBTN_W
                && mouseY >= dotsY && mouseY < dotsY + TBTN_H) {
            mc.displayGuiScreen(new GuiScreenshots(this));
            return;
        }
        // 消息里的图片/音乐链接：点一下打开
        for (int i = 0; i < mediaHits.size(); i++) {
            int[] h = mediaHits.get(i);
            if (mouseX >= h[0] && mouseX <= h[2] && mouseY >= h[1] && mouseY <= h[3]) {
                ChatMessage m = i < mediaMsgs.size() ? mediaMsgs.get(i) : null;
                if (m != null && m.file != null) {
                    openMedia(m.file);
                }
                return;
            }
        }
        input.mouseClicked(mouseX, mouseY, button);
        // 点输入框右边那一块 = 发送
        if (mouseX >= left + W - 64 && mouseX <= left + W - 8
                && mouseY >= top + H - 26 && mouseY <= top + H - 8) {
            String text = input.getText();
            if (!text.trim().isEmpty()) {
                ChatClient.get().send(text);
                input.setText("");
                scroll = 0;
            }
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? 2 : -2;
            if (scroll < 0) {
                scroll = 0;
            }
        }
    }

    /** 有新消息时自动贴底（但玩家正在往上翻时不要抢） */
    @Override
    public void updateScreen() {
        input.updateCursorCounter();
        ChatClient chat = ChatClient.get();
        if (scroll == 0 && !chat.messages.isEmpty()) {
            scroll = 0;
        }
    }
}
