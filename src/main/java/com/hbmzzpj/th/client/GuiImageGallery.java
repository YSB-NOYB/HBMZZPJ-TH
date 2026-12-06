package com.hbmzzpj.th.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 图片库 —— 标题栏 ▣ 按钮打开，列出聊天里发过的所有图片，点一下进查看器。
 */
public class GuiImageGallery extends GuiScreen {

    private static final int W = 320;
    private static final int H = 200;
    private static final int ROW_H = 16;
    private static final int ROWS = 8;

    private final GuiScreen back;
    private int left;
    private int top;
    private final List<MediaFile> pics = new ArrayList<MediaFile>();
    private int scroll;

    public GuiImageGallery(GuiScreen back) {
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
        pics.clear();
        List<ChatMessage> msgs = ChatClient.get().messages;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage m = msgs.get(i);
            if (m != null && "file".equals(m.type) && m.file != null
                    && MediaFiles.isImage(m.file.name)) {
                pics.add(m.file);
            }
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        Gui.drawRect(left - 2, top - 2, left + W + 2, top + H + 2, 0xFF6B6B6B);
        Gui.drawRect(left, top, left + W, top + H, 0xFF1B1D20);
        Gui.drawRect(left, top, left + W, top + 20, 0xFF2A2E33);
        this.fontRenderer.drawString("▣ 图片库（" + pics.size() + "）", left + 8, top + 6, 0xFFEDE6D6);
        this.fontRenderer.drawString("点开查看", left + W - 66, top + 6, 0xFF9A9186);

        int rowTop = top + 26;
        for (int i = 0; i < ROWS; i++) {
            int idx = scroll + i;
            if (idx >= pics.size()) {
                break;
            }
            int y = rowTop + i * ROW_H;
            boolean hover = mouseX >= left + 8 && mouseX < left + W - 8
                    && mouseY >= y && mouseY < y + ROW_H - 1;
            if (hover) {
                Gui.drawRect(left + 6, y - 1, left + W - 6, y + ROW_H - 1, 0xFF2E4A2E);
            }
            String name = pics.get(idx).name == null ? "图片" : pics.get(idx).name;
            if (name.length() > 38) {
                name = name.substring(0, 38) + "…";
            }
            this.fontRenderer.drawString("▣ " + name, left + 10, y,
                    hover ? 0xFFB8D8FF : 0xFFEDE6D6);
        }
        if (pics.isEmpty()) {
            this.fontRenderer.drawString("聊天里还没有图片文件。", left + 10, rowTop, 0xFF6E6E6E);
        }
        if (pics.size() > ROWS) {
            int barX = left + W - 5;
            int barH = ROWS * ROW_H;
            Gui.drawRect(barX, rowTop, barX + 3, rowTop + barH, 0xFF2A2E33);
            int thumb = Math.max(14, barH * ROWS / pics.size());
            int ty = rowTop + (barH - thumb) * (pics.size() - ROWS - scroll) / Math.max(1, pics.size() - ROWS);
            Gui.drawRect(barX, ty, barX + 3, ty + thumb, 0xFF6B6B6B);
        }
        this.fontRenderer.drawString("ESC 返回", left + 8, top + H - 14, 0xFF6E6E6E);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        int rowTop = top + 26;
        if (mouseY >= rowTop && mouseY < rowTop + ROWS * ROW_H) {
            int idx = scroll + (mouseY - rowTop) / ROW_H;
            if (idx >= 0 && idx < pics.size()) {
                mc.displayGuiScreen(new GuiImageView(this, pics.get(idx)));
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void keyTyped(char c, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(back);
            return;
        }
        if (keyCode == Keyboard.KEY_UP) {
            scroll = Math.max(0, scroll - 1);
        } else if (keyCode == Keyboard.KEY_DOWN) {
            scroll = Math.min(Math.max(0, pics.size() - ROWS), scroll + 1);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? -1 : 1;
            scroll = Math.max(0, Math.min(Math.max(0, pics.size() - ROWS), scroll));
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }
}
