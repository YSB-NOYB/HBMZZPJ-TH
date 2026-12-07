package com.hbmzzpj.th.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.ImageIO;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 截图列表 —— 当前游戏实例 {@code <gameDir>/screenshots} 里的所有截图，点一下直接发到云聊。
 *
 * <h3>为什么要单做一个面板</h3>
 * F2 截完图还得切出去找文件、再拖进网页，太慢。这里把「看 → 选 → 发」压到一个界面：
 * 缩略图后台解码（不卡游戏），点一下走 {@link ChatClient#sendScreenshot(File)} 上传，
 * 上传回执作为一条 file 消息回到聊天里。
 */
public class GuiScreenshots extends GuiScreen {

    private static final int BAR_H = 22;
    private static final int CELL_W = 132;
    private static final int CELL_H = 100;
    private static final int THUMB_W = 128;
    private static final int THUMB_H = 72;
    private static final long MAX_BYTES = 2L * 1024L * 1024L;

    /** 返回哪张界面（聊天平板） */
    private final GuiScreen back;
    private final List<File> files = new ArrayList<File>();
    /** 后台解码好的缩略图 key = 绝对路径 */
    private final Map<String, BufferedImage> decoded = new ConcurrentHashMap<String, BufferedImage>();
    /** 主线程建的 GL 纹理，只在界面开着时存在 */
    private final Map<String, DynamicTexture> textures = new HashMap<String, DynamicTexture>();
    private final Map<String, ResourceLocation> locations = new HashMap<String, ResourceLocation>();

    private Thread loader;
    private volatile boolean loadingDone;
    private int scroll;
    private int cols = 1;
    private int gridLeft;
    private int gridTop;
    private File hovered;

    public GuiScreenshots(GuiScreen back) {
        this.back = back;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        cols = Math.max(1, (this.width - 16) / CELL_W);
        gridLeft = (this.width - cols * CELL_W) / 2;
        gridTop = BAR_H + 6;
        scroll = 0;
        scan();
        startLoader();
    }

    /** 扫当前实例的 screenshots 目录，按修改时间倒序（最新的在最前） */
    private void scan() {
        files.clear();
        File dir = new File(mc.mcDataDir, "screenshots");
        if (!dir.isDirectory()) {
            // 有些启动器把 gameDir 和 cwd 分开，兜底再试相对目录
            dir = new File("screenshots");
        }
        File[] list = dir.listFiles();
        if (list != null) {
            for (File f : list) {
                if (f.isFile() && MediaFiles.isImage(f.getName())) {
                    files.add(f);
                }
            }
        }
        Collections.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
    }

    private void startLoader() {
        loadingDone = false;
        loader = new Thread(new Runnable() {
            @Override
            public void run() {
                for (File f : files) {
                    if (Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    String key = f.getAbsolutePath();
                    if (!decoded.containsKey(key)) {
                        try {
                            BufferedImage src = ImageIO.read(f);
                            if (src != null) {
                                decoded.put(key, thumb(src));
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
                loadingDone = true;
            }
        }, "HBMZZPJ-TH-ShotThumb");
        loader.setDaemon(true);
        loader.start();
    }

    private static BufferedImage thumb(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        float s = Math.min((float) THUMB_W / w, (float) THUMB_H / h);
        int nw = Math.max(1, Math.round(w * s));
        int nh = Math.max(1, Math.round(h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        Gui.drawRect(0, 0, this.width, BAR_H, 0xFF1B1D20);
        String title = "截图 · 当前实例（" + files.size() + "）";
        this.fontRenderer.drawString(title, 8, 7, 0xFFEDE6D6);
        String hint = loadingDone ? "点击即发送 · 滚轮翻页 · ESC 返回"
                : "缩略图加载中 " + decoded.size() + "/" + files.size();
        this.fontRenderer.drawString(hint, this.width - 8 - this.fontRenderer.getStringWidth(hint),
                7, 0xFF9A9186);

        hovered = null;
        int rows = Math.max(1, (this.height - gridTop - 16) / CELL_H);
        int maxScroll = Math.max(0, (int) Math.ceil((double) files.size() / cols) - rows);
        if (scroll > maxScroll) {
            scroll = maxScroll;
        }
        for (int r = 0; r <= rows; r++) {
            int idx = (scroll + r) * cols;
            if (idx >= files.size()) {
                break;
            }
            int rowTop = gridTop + r * CELL_H;
            for (int c = 0; c < cols && idx + c < files.size(); c++) {
                int i = idx + c;
                File f = files.get(i);
                int x = gridLeft + c * CELL_W;
                boolean hover = mouseX >= x && mouseX < x + CELL_W - 2
                        && mouseY >= rowTop && mouseY < rowTop + CELL_H - 2;
                if (hover) {
                    hovered = f;
                    Gui.drawRect(x - 1, rowTop - 1, x + CELL_W - 1, rowTop + CELL_H - 1, 0xFF2E4A2E);
                }
                Gui.drawRect(x, rowTop, x + CELL_W - 2, rowTop + THUMB_H, 0xFF101215);
                drawThumb(f, x, rowTop, hover);
                String name = shortName(f);
                this.fontRenderer.drawString(name, x + 2, rowTop + THUMB_H + 2,
                        hover ? 0xFFB8D8FF : 0xFFCFC7B8);
                if (f.length() > MAX_BYTES) {
                    this.fontRenderer.drawString("超2MB", x + CELL_W - 2
                            - this.fontRenderer.getStringWidth("超2MB"), rowTop + THUMB_H + 2,
                            0xFFE04A4A);
                }
            }
        }
        if (files.isEmpty()) {
            String s = "这个实例还没有截图。进游戏按 F2 截一张再来。";
            this.fontRenderer.drawString(s, (this.width - this.fontRenderer.getStringWidth(s)) / 2,
                    gridTop + 10, 0xFF6E6E6E);
        }
        if (hovered != null) {
            String full = hovered.getName() + "  ·  " + kb(hovered) + "  ·  点击发送到云聊";
            this.fontRenderer.drawString(full, 8, this.height - 12, 0xFF9A9186);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private String kb(File f) {
        return (f.length() / 1024L) + " KB";
    }

    /** 文件名去掉日期前缀，留时间点，短一点看得清 */
    private static String shortName(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        if (dot > 0) {
            n = n.substring(0, dot);
        }
        int under = n.lastIndexOf('_');
        if (under >= 0 && under + 1 < n.length()) {
            n = n.substring(under + 1);
        }
        return n.length() > 16 ? n.substring(0, 16) : n;
    }

    /** 主线程建纹理；解码线程只碰 BufferedImage，不碰 OpenGL */
    private void drawThumb(File f, int x, int y, boolean hover) {
        String key = f.getAbsolutePath();
        BufferedImage img = decoded.get(key);
        if (img == null) {
            this.fontRenderer.drawString("…", x + 4, y + 4, 0xFF6E6E6E);
            return;
        }
        if (!textures.containsKey(key)) {
            DynamicTexture tex = new DynamicTexture(img);
            tex.updateDynamicTexture();
            ResourceLocation loc = mc.getTextureManager().getDynamicTextureLocation(
                    "hbmzzpj_shot_" + textures.size(), tex);
            textures.put(key, tex);
            locations.put(key, loc);
        }
        ResourceLocation loc = locations.get(key);
        int iw = img.getWidth();
        int ih = img.getHeight();
        int dx = x + (CELL_W - 2 - iw) / 2;
        int dy = y + (THUMB_H - ih) / 2;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1F, 1F, 1F, 1F);
        mc.getTextureManager().bindTexture(loc);
        Gui.drawModalRectWithCustomSizedTexture(dx, dy, 0F, 0F, iw, ih, (float) iw, (float) ih);
        GlStateManager.disableBlend();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (button == 0 && mouseY >= gridTop) {
            int rows = Math.max(1, (this.height - gridTop - 16) / CELL_H);
            int r = (mouseY - gridTop) / CELL_H;
            int c = (mouseX - gridLeft) / CELL_W;
            if (r >= 0 && r <= rows && c >= 0 && c < cols) {
                int idx = (scroll + r) * cols + c;
                if (idx >= 0 && idx < files.size()) {
                    ChatClient.get().sendScreenshot(files.get(idx));
                    mc.displayGuiScreen(back);
                    return;
                }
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
        int rows = Math.max(1, (this.height - gridTop - 16) / CELL_H);
        int maxScroll = Math.max(0, (int) Math.ceil((double) files.size() / cols) - rows);
        if (keyCode == Keyboard.KEY_UP) {
            scroll = Math.max(0, scroll - 1);
        } else if (keyCode == Keyboard.KEY_DOWN) {
            scroll = Math.min(maxScroll, scroll + 1);
        } else if (keyCode == Keyboard.KEY_PRIOR) {
            scroll = Math.max(0, scroll - rows);
        } else if (keyCode == Keyboard.KEY_NEXT) {
            scroll = Math.min(maxScroll, scroll + rows);
        }
        super.keyTyped(c, keyCode);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll += wheel > 0 ? -1 : 1;
            if (scroll < 0) {
                scroll = 0;
            }
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (loader != null) {
            loader.interrupt();
        }
        for (ResourceLocation loc : locations.values()) {
            mc.getTextureManager().deleteTexture(loc);
        }
        locations.clear();
        textures.clear();
        decoded.clear();
        super.onGuiClosed();
    }
}
