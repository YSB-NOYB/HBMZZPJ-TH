package com.hbmzzpj.th.client;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import com.hbmzzpj.th.THConfig;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 音乐播放器 —— 聊天平板里的在线听歌界面。
 *
 * <p>上半部分是聊天里发过的音频文件（点一下就放），下面一个输入栏可以贴
 * 在线音频直链（mp3/ogg/wav/flac…），ffmpeg 解码后本地声卡播放。
 * 下载/解码都在后台线程，界面只读 {@link MusicPlayer} 的 volatile 状态。
 */
public class GuiMusic extends GuiScreen {

    private static final int W = 380;
    private static final int H = 240;
    private static final int ROW_H = 16;
    /** 列表一次最多显示几行 */
    private static final int ROWS = 6;

    private final GuiScreen back;
    private int left;
    private int top;
    private GuiTextField urlInput;
    /** 聊天里的音频文件（从消息表扫出来） */
    private final List<MediaFile> tracks = new ArrayList<MediaFile>();
    private int scroll;
    /** 点列表项触发下载+播放时显示 */
    private volatile String loading = "";

    public GuiMusic(GuiScreen back) {
        this.back = back;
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
        scanTracks();
        urlInput = new GuiTextField(0, this.fontRenderer, left + 8, top + H - 58, W - 92, 18);
        urlInput.setMaxStringLength(512);
    }

    /** 从聊天消息里扫出音频文件，最新的在前 */
    private void scanTracks() {
        tracks.clear();
        List<ChatMessage> msgs = ChatClient.get().messages;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage m = msgs.get(i);
            if (m != null && "file".equals(m.type) && m.file != null
                    && MediaFiles.isAudio(m.file.name)) {
                tracks.add(m.file);
            }
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        Gui.drawRect(left - 2, top - 2, left + W + 2, top + H + 2, 0xFF6B6B6B);
        Gui.drawRect(left, top, left + W, top + H, 0xFF1B1D20);
        Gui.drawRect(left, top, left + W, top + 20, 0xFF2A2E33);
        this.fontRenderer.drawString("♪ 音乐播放器", left + 8, top + 6, 0xFFEDE6D6);
        this.fontRenderer.drawString("在线播放 · ffmpeg 解码", left + W - 140, top + 6, 0xFF9A9186);

        // 曲目列表
        int listTop = top + 26;
        this.fontRenderer.drawString("聊天里的音频（" + tracks.size() + "）：", left + 8, listTop, 0xFFE0A32E);
        int rowTop = listTop + 12;
        for (int i = 0; i < ROWS; i++) {
            int idx = scroll + i;
            int y = rowTop + i * ROW_H;
            if (idx >= tracks.size()) {
                break;
            }
            MediaFile mf = tracks.get(idx);
            boolean hover = mouseX >= left + 8 && mouseX < left + W - 8
                    && mouseY >= y && mouseY < y + ROW_H - 1;
            if (hover) {
                Gui.drawRect(left + 6, y - 1, left + W - 6, y + ROW_H - 1, 0xFF2E4A2E);
            }
            String name = mf.name == null ? "未命名" : mf.name;
            if (name.length() > 40) {
                name = name.substring(0, 40) + "…";
            }
            int color = hover ? 0xFFB8D8FF : 0xFFEDE6D6;
            this.fontRenderer.drawString("▶ " + name, left + 10, y, color);
        }
        if (tracks.isEmpty()) {
            this.fontRenderer.drawString("聊天里还没有音频文件。", left + 10, rowTop, 0xFF6E6E6E);
        }
        // 滚动条
        if (tracks.size() > ROWS) {
            int barX = left + W - 5;
            int barTop = rowTop;
            int barH = ROWS * ROW_H;
            Gui.drawRect(barX, barTop, barX + 3, barTop + barH, 0xFF2A2E33);
            int thumb = Math.max(14, barH * ROWS / tracks.size());
            int maxScroll = tracks.size() - ROWS;
            int ty = barTop + (barH - thumb) * (maxScroll - scroll) / Math.max(1, maxScroll);
            Gui.drawRect(barX, ty, barX + 3, ty + thumb, 0xFF6B6B6B);
        }

        // 播放状态栏
        MusicPlayer mp = MusicPlayer.get();
        int statusY = top + H - 78;
        Gui.drawRect(left + 6, statusY - 2, left + W - 6, statusY + 14, 0xFF23262A);
        String state = mp.state == MusicPlayer.State.PLAYING ? TextFormatting.GREEN + "播放中"
                : (mp.state == MusicPlayer.State.PAUSED ? TextFormatting.YELLOW + "已暂停"
                : (mp.state == MusicPlayer.State.LOADING ? TextFormatting.YELLOW + "加载中"
                : (mp.state == MusicPlayer.State.ERROR ? TextFormatting.RED + "错误" : TextFormatting.GRAY + "空闲")));
        this.fontRenderer.drawString(state + TextFormatting.RESET + " " + mp.status, left + 10, statusY, 0xFFEDE6D6);

        // URL 输入 + 播放按钮
        this.fontRenderer.drawString("在线链接：", left + 8, top + H - 72, 0xFF9A9186);
        urlInput.drawTextBox();
        drawButton(left + W - 80, top + H - 58, 72, 18, "播放链接");

        // 控制按钮
        int btnY = top + H - 34;
        String pauseLabel = mp.state == MusicPlayer.State.PAUSED ? "▶ 继续" : "❚❚ 暂停";
        drawButton(left + 8, btnY, 60, 20, pauseLabel);
        drawButton(left + 72, btnY, 44, 20, "停止");
        drawButton(left + 120, btnY, 44, 20, "音量-");
        drawButton(left + 168, btnY, 44, 20, "音量+");
        this.fontRenderer.drawString("音量 " + Math.round(mp.volume() * 100) + "%",
                left + 220, btnY + 6, 0xFF9A9186);
        drawButton(left + W - 58, btnY, 50, 20, "返回");
        if (!loading.isEmpty()) {
            this.fontRenderer.drawString(loading, left + 8, statusY - 12, 0xFFE0A32E);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawButton(int x, int y, int w, int h, String label) {
        Gui.drawRect(x, y, x + w, y + h, 0xFF3A3E44);
        Gui.drawRect(x, y, x + w, y + 1, 0xFF5A5F66);
        int tw = this.fontRenderer.getStringWidth(label);
        this.fontRenderer.drawString(label, x + (w - tw) / 2, y + (h - 8) / 2, 0xFFEDE6D6);
    }

    private boolean hit(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        MusicPlayer mp = MusicPlayer.get();
        int btnY = top + H - 34;
        // 列表项：点一下播放
        int rowTop = top + 26 + 12;
        if (mouseY >= rowTop && mouseY < rowTop + ROWS * ROW_H
                && mouseX >= left + 8 && mouseX < left + W - 8) {
            int idx = scroll + (mouseY - rowTop) / ROW_H;
            if (idx >= 0 && idx < tracks.size()) {
                playFile(tracks.get(idx));
                return;
            }
        }
        if (hit(mouseX, mouseY, left + W - 80, top + H - 58, 72, 18)) {
            playUrl();
            return;
        }
        if (hit(mouseX, mouseY, left + 8, btnY, 60, 20)) {
            mp.togglePause();
            return;
        }
        if (hit(mouseX, mouseY, left + 72, btnY, 44, 20)) {
            mp.stop();
            return;
        }
        if (hit(mouseX, mouseY, left + 120, btnY, 44, 20)) {
            mp.stepVolume(-0.1F);
            return;
        }
        if (hit(mouseX, mouseY, left + 168, btnY, 44, 20)) {
            mp.stepVolume(0.1F);
            return;
        }
        if (hit(mouseX, mouseY, left + W - 58, btnY, 50, 20)) {
            mc.displayGuiScreen(back);
            return;
        }
        urlInput.mouseClicked(mouseX, mouseY, button);
        super.mouseClicked(mouseX, mouseY, button);
    }

    private void playFile(final MediaFile mf) {
        loading = "下载中: " + mf.name;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                File f = MediaFiles.get(mf);
                loading = "";
                if (f == null) {
                    ChatToasts.info("音乐", "下载失败: " + mf.name);
                    return;
                }
                MusicPlayer.get().play(mf.name, f);
            }
        }, "HBMZZPJ-TH-MusicLoad");
        t.setDaemon(true);
        t.start();
    }

    private void playUrl() {
        final String u = urlInput.getText().trim();
        if (u.isEmpty()) {
            return;
        }
        loading = "下载在线音频…";
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                String name = fileNameFromUrl(u);
                File f = MediaFiles.downloadUrl(u, name);
                loading = "";
                if (f == null) {
                    ChatToasts.info("音乐", "在线音频下载失败");
                    return;
                }
                MusicPlayer.get().play(name, f);
            }
        }, "HBMZZPJ-TH-MusicUrl");
        t.setDaemon(true);
        t.start();
    }

    private static String fileNameFromUrl(String url) {
        try {
            String path = new URL(url).getPath();
            String name = path.substring(path.lastIndexOf('/') + 1);
            if (name.isEmpty()) {
                return "在线音乐";
            }
            int q = name.indexOf('?');
            if (q > 0) {
                name = name.substring(0, q);
            }
            return name.length() > 60 ? name.substring(0, 60) : name;
        } catch (Throwable t) {
            return "在线音乐";
        }
    }

    @Override
    protected void keyTyped(char c, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(back);
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN && urlInput.isFocused()) {
            playUrl();
            return;
        }
        if (keyCode == Keyboard.KEY_UP) {
            scroll = Math.max(0, scroll - 1);
            return;
        }
        if (keyCode == Keyboard.KEY_DOWN) {
            scroll = Math.min(Math.max(0, tracks.size() - ROWS), scroll + 1);
            return;
        }
        urlInput.textboxKeyTyped(c, keyCode);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? -1 : 1;
            scroll = Math.max(0, Math.min(Math.max(0, tracks.size() - ROWS), scroll));
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }
}
