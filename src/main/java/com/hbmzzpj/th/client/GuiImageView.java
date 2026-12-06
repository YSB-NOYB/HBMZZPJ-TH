package com.hbmzzpj.th.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.imageio.ImageIO;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 图片查看器 —— 聊天里的图片点一下在这里看。
 *
 * <h3>流程</h3>
 * 后台线程下载 + ImageIO 解码 → 主线程建 {@link DynamicTexture} → 画面按需缩放绘制。
 * 解码/下载都在后台，界面只显示"加载中"，不会卡住游戏。
 */
public class GuiImageView extends GuiScreen {

    private static final int MAX_TEX = 2048;

    /** 返回哪张界面（聊天平板） */
    private final GuiScreen back;
    private final MediaFile ref;

    private volatile BufferedImage decoded;
    private volatile String error = "";

    private DynamicTexture texture;
    private ResourceLocation location;
    private int imgW;
    private int imgH;
    /** 显示缩放（1 = 原始像素），初始按窗口自适应 */
    private float zoom = 1F;
    private boolean fit = true;
    private int panX;
    private int panY;
    private boolean dragging;
    private int lastX;
    private int lastY;

    public GuiImageView(GuiScreen back, MediaFile ref) {
        this.back = back;
        this.ref = ref;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (texture == null && decoded == null && error.isEmpty()) {
            startLoad();
        }
        if (decoded != null) {
            installTexture();
        }
    }

    private void startLoad() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                File f = MediaFiles.get(ref);
                if (f == null || !f.isFile()) {
                    error = "下载失败，检查网络或服务器";
                    return;
                }
                BufferedImage img;
                try {
                    img = ImageIO.read(f);
                } catch (Throwable e) {
                    img = null;
                }
                if (img == null) {
                    error = "图片解码失败（不支持的格式？）";
                    return;
                }
                decoded = downscale(img);
            }
        }, "HBMZZPJ-TH-Image");
        t.setDaemon(true);
        t.start();
    }

    /** 限制纹理尺寸，免得超大图爆显卡 */
    private static BufferedImage downscale(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= MAX_TEX && h <= MAX_TEX) {
            return src;
        }
        float s = Math.min((float) MAX_TEX / w, (float) MAX_TEX / h);
        int nw = Math.max(1, Math.round(w * s));
        int nh = Math.max(1, Math.round(h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    /** 在主线程建 GL 纹理（不能后台线程碰 OpenGL） */
    private void installTexture() {
        BufferedImage img = decoded;
        if (img == null) {
            return;
        }
        imgW = img.getWidth();
        imgH = img.getHeight();
        texture = new DynamicTexture(img);
        texture.updateDynamicTexture();
        location = mc.getTextureManager().getDynamicTextureLocation("hbmzzpj_th_pic", texture);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        Gui.drawRect(0, 0, this.width, 22, 0xFF1B1D20);

        if (texture == null && error.isEmpty()) {
            this.fontRenderer.drawString("加载中: " + safeName(), 10, 8, 0xFFE0A32E);
        } else if (!error.isEmpty()) {
            this.fontRenderer.drawString("错误: " + error, 10, 8, 0xFFE04A4A);
            this.fontRenderer.drawString("ESC 返回", 10, 40, 0xFF9A9186);
        } else {
            this.fontRenderer.drawString(safeName() + "  " + imgW + "x" + imgH
                    + "  " + Math.round(zoom * 100) + "%"
                    + (fit ? "  [适应窗口]" : ""), 10, 8, 0xFFEDE6D6);
            this.fontRenderer.drawString("滚轮缩放 · 拖动平移 · R 复位 · ESC 返回",
                    this.width - 232, 8, 0xFF6E6E6E);
            drawImage();
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawImage() {
        if (texture == null || location == null) {
            return;
        }
        float s = fit ? fitScale() : zoom;
        int w = Math.max(1, Math.round(imgW * s));
        int h = Math.max(1, Math.round(imgH * s));
        int x = (this.width - w) / 2 + panX;
        int y = (22 + this.height - h) / 2 + panY;

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1F, 1F, 1F, 1F);
        mc.getTextureManager().bindTexture(location);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0F, 0F, w, h, (float) w, (float) h);
        GlStateManager.disableBlend();
    }

    private float fitScale() {
        if (imgW <= 0 || imgH <= 0) {
            return 1F;
        }
        float sx = (float) (this.width - 16) / imgW;
        float sy = (float) (this.height - 22 - 16) / imgH;
        return Math.min(sx, sy);
    }

    private String safeName() {
        String n = ref == null ? "" : ref.name;
        if (n == null || n.isEmpty()) {
            n = "图片";
        }
        return n.length() > 40 ? n.substring(0, 40) + "…" : n;
    }

    @Override
    public void updateScreen() {
        // 后台解码完成后，在主线程建纹理
        if (decoded != null && texture == null && error.isEmpty()) {
            installTexture();
        }
    }

    @Override
    protected void keyTyped(char c, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(back);
            return;
        }
        if (keyCode == Keyboard.KEY_R) {
            resetView();
        }
    }

    private void resetView() {
        fit = true;
        zoom = 1F;
        panX = 0;
        panY = 0;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (button == 1) {
            // 右键也返回
            mc.displayGuiScreen(back);
            return;
        }
        dragging = true;
        lastX = mouseX;
        lastY = mouseY;
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int state, long timeSinceLastClick) {
        if (!dragging) {
            return;
        }
        panX += mouseX - lastX;
        panY += mouseY - lastY;
        lastX = mouseX;
        lastY = mouseY;
        if (state == 0) {
            fit = false;
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = false;
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) {
            return;
        }
        // 第一次滚轮从"适应窗口"切到手动缩放，以当前适应比例为基准
        if (fit) {
            zoom = fitScale();
            fit = false;
        }
        zoom *= wheel > 0 ? 1.15F : 1F / 1.15F;
        zoom = Math.max(0.1F, Math.min(8F, zoom));
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (location != null) {
            mc.getTextureManager().deleteTexture(location);
            location = null;
        }
        texture = null;
        decoded = null;
        super.onGuiClosed();
    }
}
