package com.hbmzzpj.th.client;

import java.io.File;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

import com.hbmzzpj.th.THMod;

/**
 * 在线音乐播放：文件由 {@link MediaFiles} 下载，ffmpeg 解码成 PCM，
 * 这里用 {@link SourceDataLine} 播放。
 *
 * <p>单线程模型：后台线程只管解码/写声卡，界面每帧只读 {@link #state} /
 * {@link #title} / {@link #status} 这几个 volatile 字段，不碰声卡对象。
 */
public final class MusicPlayer {

    public enum State {
        IDLE, LOADING, PLAYING, PAUSED, ERROR
    }

    private static final MusicPlayer INSTANCE = new MusicPlayer();
    private static final int SAMPLE_RATE = 44100;
    private static final int CHANNELS = 2;
    private static final int BUF_BYTES = 16384;

    public volatile State state = State.IDLE;
    /** 当前曲目名 */
    public volatile String title = "";
    /** 状态栏文字（错误原因也放这里） */
    public volatile String status = "未播放";

    /** 音量 0.0~1.0，跨曲目保留 */
    private volatile float volume = 0.8F;

    private Thread worker;
    private SourceDataLine line;
    private FfmpegBridge.PcmStream stream;
    /** 每次 play/stop 递增，用来让旧线程自己退出 */
    private volatile int generation;

    private MusicPlayer() {
    }

    public static MusicPlayer get() {
        return INSTANCE;
    }

    /** 播放本地文件（已经下载好的） */
    public void play(String name, File file) {
        stop();
        final int gen = ++generation;
        title = name == null || name.isEmpty() ? "未命名" : name;
        state = State.LOADING;
        status = "解码中…";
        if (file == null || !file.isFile()) {
            state = State.ERROR;
            status = "文件不在缓存里";
            return;
        }
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                runPlay(gen, file);
            }
        }, "HBMZZPJ-TH-Music");
        worker.setDaemon(true);
        worker.start();
    }

    private void runPlay(int gen, File file) {
        FfmpegBridge.PcmStream pcm = null;
        SourceDataLine out = null;
        try {
            pcm = FfmpegBridge.decode(file);
            if (gen != generation) {
                closeQuietly(pcm);
                return;
            }
            stream = pcm;
            AudioFormat fmt = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    SAMPLE_RATE, 16, CHANNELS, CHANNELS * 2, SAMPLE_RATE, false);
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
            out = (SourceDataLine) AudioSystem.getLine(info);
            out.open(fmt, BUF_BYTES * 4);
            out.start();
            line = out;
            state = State.PLAYING;
            status = "播放中 · " + title;

            byte[] buf = new byte[BUF_BYTES];
            int n;
            while (gen == generation && (n = pcm.read(buf, 0, buf.length)) > 0) {
                // 暂停：停声卡，原地等恢复；ffmpeg 子进程继续写队列，满 8 块后自然背压
                if (state == State.PAUSED) {
                    out.stop();
                }
                while (gen == generation && state == State.PAUSED) {
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                if (gen != generation) {
                    break;
                }
                out.start();
                applyGain(buf, n);
                int written = 0;
                while (written < n && gen == generation) {
                    int k = out.write(buf, written, n - written);
                    if (k <= 0) {
                        break;
                    }
                    written += k;
                }
            }
            if (gen == generation) {
                state = State.IDLE;
                status = "播放结束 · " + title;
            }
        } catch (LineUnavailableException e) {
            if (gen == generation) {
                state = State.ERROR;
                status = "声卡不可用：" + brief(e);
            }
        } catch (Throwable t) {
            if (gen == generation) {
                state = State.ERROR;
                status = "播放失败：" + brief(t);
                THMod.log.warn("音乐播放失败 {}: {}", title, t.toString());
            }
        } finally {
            if (gen == generation) {
                line = null;
                stream = null;
            }
            closeQuietly(pcm);
            if (out != null) {
                try {
                    out.stop();
                    out.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 暂停 / 继续 */
    public void togglePause() {
        if (state == State.PLAYING) {
            state = State.PAUSED;
            status = "已暂停 · " + title;
        } else if (state == State.PAUSED) {
            state = State.PLAYING;
            status = "播放中 · " + title;
        }
    }

    /** 停止播放 */
    public void stop() {
        generation++;
        state = State.IDLE;
        status = "已停止";
        SourceDataLine l = line;
        FfmpegBridge.PcmStream s = stream;
        line = null;
        stream = null;
        if (l != null) {
            try {
                l.stop();
                l.close();
            } catch (Throwable ignored) {
            }
        }
        if (s != null) {
            s.close();
        }
        worker = null;
    }

    public float volume() {
        return volume;
    }

    /** 设音量 0~1（软件增益，下一段 PCM 生效） */
    public void setVolume(float v) {
        volume = v < 0F ? 0F : (v > 1F ? 1F : v);
    }

    /** 音量变化 0.1，返回新值 */
    public float stepVolume(float delta) {
        setVolume(volume + delta);
        return volume;
    }

    /** 软件增益，所有平台一致，不依赖 FloatControl */
    private void applyGain(byte[] buf, int len) {
        float g = volume;
        if (g >= 0.999F) {
            return;
        }
        for (int i = 0; i + 1 < len; i += 2) {
            int sample = (short) (((buf[i + 1] & 0xFF) << 8) | (buf[i] & 0xFF));
            int scaled = (int) (sample * g);
            if (scaled > 32767) {
                scaled = 32767;
            } else if (scaled < -32768) {
                scaled = -32768;
            }
            buf[i] = (byte) scaled;
            buf[i + 1] = (byte) (scaled >> 8);
        }
    }

    /** 有没有正在放（含暂停） */
    public boolean isActive() {
        return state == State.PLAYING || state == State.PAUSED || state == State.LOADING;
    }

    private static String brief(Throwable t) {
        String m = t.getMessage();
        String s = t.getClass().getSimpleName();
        return m == null ? s : (m.length() > 80 ? m.substring(0, 80) : m);
    }

    private static void closeQuietly(FfmpegBridge.PcmStream s) {
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
