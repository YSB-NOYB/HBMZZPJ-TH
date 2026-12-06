package com.hbmzzpj.th.client;

/**
 * 云聊文件消息的 {@code file} 字段。
 *
 * <p>服务端发文件消息时长这样：
 * <pre>
 * {"type":"file","text":"","file":{"id":"Fmttv3d3pxh0myx",
 *  "name":"DMR爆炸声.ogg","size":552347,"path":""}}
 * </pre>
 * 下载链接是 {@code GET /api/files/<id>}。这里只留界面用得上的几项。
 */
public class MediaFile {

    /** 服务端文件 id —— 拼下载链接用 */
    public String id = "";
    /** 原始文件名（含扩展名） */
    public String name = "";
    /** 服务端子路径，通常为空 */
    public String path = "";
    /** 字节数 */
    public long size;

    public MediaFile() {
    }

    public boolean valid() {
        return id != null && !id.isEmpty();
    }

    /** 缓存文件名：id 打头，后面跟清洗过的原名，避免不同文件撞名 */
    public String cacheName() {
        String safe = name == null ? "" : name.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.length() > 60) {
            safe = safe.substring(safe.length() - 60);
        }
        return id + "-" + safe;
    }
}
