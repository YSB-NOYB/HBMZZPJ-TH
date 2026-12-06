package com.hbmzzpj.th.client;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.hbmzzpj.th.THMod;

/**
 * 复用 HBMZZ 主模组下载的 ffmpeg，不引入任何第三方解码库。
 *
 * <p>HBMZZ 把 ffmpeg 下载到 {@code config/rsaudiofm/bin/ffmpeg.exe}，并且
 * {@code com.rsaudio.formats.convert.FfmpegFinder.path()} 会按需触发在线下载。
 * 本附属模组通过<b>反射</b>拿这个路径——这样编译期不依赖 HBMZZ 的类（软依赖
 * {@code after:hbmzz}），没装 HBMZZ 时也能退到游戏目录 / PATH 里现成的 ffmpeg。
 *
 * <p>解码：ffmpeg 把任意音频转成 s16le PCM（44.1kHz 立体声）写 stdout，
 * 有界队列隔开阻塞的进程管道与播放线程，卡住的 ffmpeg 不会把界面线程拖死。
 */
public final class FfmpegBridge {

    private static final int SAMPLE_RATE = 44100;
    private static final int CHANNELS = 2;
    private static final int CHUNK_BYTES = 16384;
    private static final int QUEUE_CHUNKS = 8;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int START_TIMEOUT_MS = 4000;
    private static final byte[] END = new byte[0];

    private static String cachedPath;
    private static boolean probed;
    private static String lastReason = "";

    private FfmpegBridge() {
    }

    /** 找 ffmpeg 的绝对路径；必要时触发 HBMZZ 的在线下载。找不到返回 null。 */
    public static synchronized String locate() {
        if (probed && cachedPath != null) {
            return cachedPath;
        }
        // 找到才缓存；没找到不锁死——首次启动下载可能还在进行，下次播放再试
        probed = true;

        List<String> tried = new ArrayList<String>();
        // ① 反射 HBMZZ 的 FfmpegFinder.path()——它会触发下载，拿到的就是下载好的那份
        try {
            Class<?> cls = Class.forName("com.rsaudio.formats.convert.FfmpegFinder");
            Object path = cls.getMethod("path").invoke(null);
            if (path instanceof String && !((String) path).isEmpty()) {
                File f = new File((String) path);
                if (f.isFile()) {
                    cachedPath = f.getAbsolutePath();
                    return cachedPath;
                }
            }
        } catch (Throwable t) {
            tried.add("HBMZZ FfmpegFinder: " + brief(t));
        }

        // ② 直接找 HBMZZ 的下载落点（FfmpegFinder 反射失败时的兜底）
        File gameDir = new File(".");
        File[] fallback = {
                new File(gameDir, "config" + File.separator + "rsaudiofm" + File.separator + "bin" + File.separator + "ffmpeg.exe"),
                new File(gameDir, "ffmpeg.exe"),
                new File(gameDir, "ffmpeg" + File.separator + "ffmpeg.exe")
        };
        for (File f : fallback) {
            if (f.isFile()) {
                cachedPath = f.getAbsolutePath();
                return cachedPath;
            }
        }
        // ③ PATH
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                if (dir == null || dir.trim().isEmpty()) {
                    continue;
                }
                for (String exe : new String[]{"ffmpeg.exe", "ffmpeg"}) {
                    File f = new File(dir.trim(), exe);
                    if (f.isFile()) {
                        cachedPath = f.getAbsolutePath();
                        return cachedPath;
                    }
                }
            }
        }
        lastReason = tried.isEmpty()
                ? "未找到 ffmpeg（HBMZZ 首次启动会下载；也可手动放到 config/rsaudiofm/bin/）"
                : tried.get(0);
        return null;
    }

    /** 让调用方在下载完成后重试一次 */
    public static void reset() {
        synchronized (FfmpegBridge.class) {
            probed = false;
            cachedPath = null;
        }
    }

    public static String reason() {
        return lastReason;
    }

    /** 开一个解码进程，返回 PCM 字节流。调用方负责 close()。 */
    public static PcmStream decode(File file) throws IOException {
        String exe = locate();
        if (exe == null) {
            throw new IOException(reason());
        }
        return new PcmStream(file, exe);
    }

    /** ffmpeg 解码出来的 PCM 流（s16le / 44.1kHz / 立体声） */
    public static final class PcmStream implements Closeable {

        private final Process process;
        private final String fileName;
        private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<byte[]>(QUEUE_CHUNKS);
        private final Thread outPump;
        private final Thread errPump;
        private final List<String> errors = new ArrayList<String>();
        private volatile boolean closed;
        private boolean ended;
        private byte[] pending;
        private int pendingPos;

        PcmStream(File file, String exe) throws IOException {
            this.fileName = file.getName();
            List<String> cmd = Arrays.asList(
                    exe, "-hide_banner", "-nostdin", "-v", "error",
                    "-i", file.getAbsolutePath(),
                    "-vn", "-f", "s16le", "-ar", String.valueOf(SAMPLE_RATE),
                    "-ac", String.valueOf(CHANNELS), "-");
            this.process = new ProcessBuilder(cmd).redirectErrorStream(false).start();
            this.outPump = new Thread(new Runnable() {
                @Override
                public void run() {
                    pumpOut();
                }
            }, "HBMZZPJ-TH-ffmpeg-out");
            this.outPump.setDaemon(true);
            this.errPump = new Thread(new Runnable() {
                @Override
                public void run() {
                    pumpErr();
                }
            }, "HBMZZPJ-TH-ffmpeg-err");
            this.errPump.setDaemon(true);
            this.outPump.start();
            this.errPump.start();
            // 等第一块数据，确认解码真开始了（坏的 URL/格式在这里就报出来）
            long deadline = System.currentTimeMillis() + START_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                if (!queue.isEmpty()) {
                    return;
                }
                if (!process.isAlive()) {
                    String msg = errorSummary();
                    close();
                    throw new IOException(msg.isEmpty()
                            ? "ffmpeg 退出码 " + process.exitValue() : msg);
                }
                try {
                    Thread.sleep(20L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        public String name() {
            return fileName;
        }

        public int read(byte[] buf, int off, int len) throws IOException {
            if (closed || ended) {
                return -1;
            }
            int written = 0;
            while (written < len) {
                if (pending != null && pendingPos < pending.length) {
                    int copy = Math.min(len - written, pending.length - pendingPos);
                    System.arraycopy(pending, pendingPos, buf, off + written, copy);
                    pendingPos += copy;
                    written += copy;
                    continue;
                }
                pending = null;
                byte[] chunk;
                try {
                    chunk = queue.poll(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (chunk == null) {
                    if (!process.isAlive()) {
                        ended = true;
                        break;
                    }
                    THMod.log.warn("ffmpeg 解码卡住，已终止: {}", fileName);
                    kill();
                    ended = true;
                    break;
                }
                if (chunk == END) {
                    ended = true;
                    break;
                }
                pending = chunk;
                pendingPos = 0;
            }
            return written == 0 ? -1 : written;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            kill();
            outPump.interrupt();
            errPump.interrupt();
            queue.clear();
        }

        private void pumpOut() {
            InputStream in = null;
            try {
                in = process.getInputStream();
                byte[] buf = new byte[CHUNK_BYTES];
                int n;
                while ((n = in.read(buf)) > 0) {
                    byte[] chunk = new byte[n];
                    System.arraycopy(buf, 0, chunk, 0, n);
                    queue.put(chunk);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // 进程被杀了
            } finally {
                closeQuietly(in);
                offerEnd();
            }
        }

        private void offerEnd() {
            while (!closed) {
                try {
                    if (queue.offer(END, 200L, TimeUnit.MILLISECONDS)) {
                        return;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void pumpErr() {
            BufferedReader r = null;
            try {
                r = new BufferedReader(new InputStreamReader(process.getErrorStream(), "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) {
                    if (!line.trim().isEmpty()) {
                        synchronized (errors) {
                            if (errors.size() >= 12) {
                                errors.remove(0);
                            }
                            errors.add(line.trim());
                        }
                    }
                }
            } catch (IOException ignored) {
            } finally {
                closeQuietly(r);
            }
        }

        private String errorSummary() {
            synchronized (errors) {
                for (int i = errors.size() - 1; i >= 0; i--) {
                    String low = errors.get(i).toLowerCase(Locale.ROOT);
                    if (low.contains("error") || low.contains("invalid") || low.contains("failed")
                            || low.contains("unable") || low.contains("no such")) {
                        return errors.get(i);
                    }
                }
                return errors.isEmpty() ? "" : errors.get(errors.size() - 1);
            }
        }

        private void kill() {
            try {
                process.getOutputStream().close();
            } catch (IOException ignored) {
            }
            process.destroy();
            try {
                if (!process.waitFor(400L, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
    }

    private static String brief(Throwable t) {
        String m = t.getMessage();
        return m == null ? t.getClass().getSimpleName() : m;
    }

    private static void closeQuietly(Closeable c) {
        try {
            if (c != null) {
                c.close();
            }
        } catch (IOException ignored) {
        }
    }
}
