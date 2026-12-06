package com.hbmzzpj.th.client;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.THMod;

/**
 * 文件消息的下载与缓存。
 *
 * <p>云聊把文件放在 {@code GET /api/files/<id>}，浏览器前端是个普通 {@code <a href>}，
 * 所以下载<b>不需要鉴权</b>（带上 {@code X-Auth} 也不碍事）。下载到
 * {@code config/hbmzzpj_th/media/}，按文件 id 缓存，重复点不重复下。
 *
 * <p>下载在调用方自己的后台线程里做，这里不碰 Minecraft 主线程对象。
 */
public final class MediaFiles {

    private MediaFiles() {
    }

    /** 缓存目录：跟着人走，不跟着存档走 */
    public static File cacheDir() {
        File dir = new File("config", "hbmzzpj_th");
        File media = new File(dir, "media");
        if (!media.isDirectory() && !media.mkdirs()) {
            THMod.log.warn("建不出媒体缓存目录 {}", media);
        }
        return media;
    }

    /** 缓存在磁盘就直接用，否则下载。返回 null = 失败。 */
    public static File get(MediaFile mf) {
        if (mf == null || !mf.valid()) {
            return null;
        }
        File target = new File(cacheDir(), mf.cacheName());
        if (target.isFile() && target.length() > 0L) {
            return target;
        }
        return download(mf, target);
    }

    /** 强制重新下载（缓存坏掉时用） */
    public static File redownload(MediaFile mf) {
        if (mf == null || !mf.valid()) {
            return null;
        }
        File target = new File(cacheDir(), mf.cacheName());
        if (target.isFile() && !target.delete()) {
            THMod.log.warn("删不掉旧缓存 {}", target);
        }
        return download(mf, target);
    }

    private static File download(MediaFile mf, File target) {
        HttpURLConnection conn = null;
        try {
            String url = THConfig.baseUrl() + "/api/files/" + URLEncoder.encode(mf.id, "UTF-8");
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(THConfig.timeoutMillis);
            conn.setReadTimeout(THConfig.timeoutMillis);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("User-Agent", "HBMZZPJ-TH/1.0");
            if (ChatClient.get() != null && ChatClient.get().me != null && !ChatClient.get().me.isEmpty()) {
                // 带上也无妨：云聊的 X-Auth 是明文 JSON，非 ASCII 用户名转义一下
                conn.setRequestProperty("X-Auth", authHeader(ChatClient.get().me));
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                THMod.log.warn("下载文件 {} 失败：HTTP {}", mf.name, code);
                return null;
            }
            File tmp = new File(target.getParentFile(), target.getName() + ".part");
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
                in.close();
            }
            if (!tmp.renameTo(target)) {
                // Windows 上 rename 偶尔失败（杀软扫着），退而求其次：删旧的再拷
                if (target.exists() && !target.delete()) {
                    THMod.log.warn("覆盖旧缓存失败 {}", target);
                }
                if (!tmp.renameTo(target)) {
                    THMod.log.warn("缓存落盘失败 {}", target);
                    return null;
                }
            }
            return target;
        } catch (Throwable t) {
            THMod.log.warn("下载文件 {} 失败: {}", mf.name, t.toString());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String authHeader(String user) {
        StringBuilder sb = new StringBuilder("{\"username\":\"");
        for (int i = 0; i < user.length(); i++) {
            char c = user.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20 || c > 0x7E) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append("\"}").toString();
    }

    /** 直接按 URL 下载（在线音乐输入框用）。缓存文件名按 URL 哈希，避免撞名。 */
    public static File downloadUrl(String url, String name) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }
        String clean = url.trim();
        String key = Integer.toHexString(clean.hashCode());
        String safe = name == null ? "" : name.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.length() > 40) {
            safe = safe.substring(safe.length() - 40);
        }
        File target = new File(cacheDir(), "url-" + key + "-" + safe);
        if (target.isFile() && target.length() > 0L) {
            return target;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(clean).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(THConfig.timeoutMillis);
            conn.setReadTimeout(THConfig.timeoutMillis);
            conn.setRequestProperty("Accept", "audio/*, */*");
            conn.setRequestProperty("User-Agent", "HBMZZPJ-TH/1.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                THMod.log.warn("在线音频下载失败：HTTP {}", code);
                return null;
            }
            File tmp = new File(target.getParentFile(), target.getName() + ".part");
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
                in.close();
            }
            if (target.exists() && !target.delete()) {
                THMod.log.warn("覆盖旧缓存失败 {}", target);
            }
            if (!tmp.renameTo(target)) {
                THMod.log.warn("在线音频缓存落盘失败 {}", target);
                return null;
            }
            return target;
        } catch (Throwable t) {
            THMod.log.warn("在线音频下载失败 {}: {}", clean, t.toString());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    // ---------------------------------------------------------------- 类型判断

    /** 图片文件？（按扩展名，云聊不保证给 MIME） */
    public static boolean isImage(String name) {
        String e = ext(name);
        return e.equals("png") || e.equals("jpg") || e.equals("jpeg") || e.equals("gif")
                || e.equals("bmp") || e.equals("webp");
    }

    /** 音频文件？ */
    public static boolean isAudio(String name) {
        String e = ext(name);
        return e.equals("ogg") || e.equals("oga") || e.equals("mp3") || e.equals("wav")
                || e.equals("flac") || e.equals("m4a") || e.equals("aac") || e.equals("aiff")
                || e.equals("aif");
    }

    private static String ext(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
