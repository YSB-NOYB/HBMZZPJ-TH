package com.hbmzzpj.th;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * 配置：聊天端点、频道、轮询间隔、身份后缀、历史条数。
 *
 * <p>配置在 {@code config/hbmzzpj_th.cfg}。改完重启一次即可生效
 * （端点这类连接参数不在运行中热切，避免半连不连的状态）。
 */
public final class THConfig {

    /** 聊天服务器端点 */
    public static String endpoint = "https://liaotian.ysbdwz.dpdns.org";
    /** 频道名（同频道的人互相看得见） */
    public static String channel = "global";
    /** 轮询间隔（毫秒） */
    public static int pollMillis = 1500;
    /** 请求超时（毫秒） */
    public static int timeoutMillis = 8000;
    /** 可选的访问令牌；空 = 不带 */
    public static String token = "";
    /** 自己名字后面要不要缀服务器名，避免不同服务器的同名玩家混在一起 */
    public static boolean suffixWithWorld = false;
    /** 本地保留多少条历史 */
    public static int historyLimit = 400;
    /** 打开界面时自动开始连接 */
    public static boolean autoConnect = true;

    private THConfig() {
    }

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        try {
            cfg.load();
            endpoint = cfg.getString("endpoint", "chat",
                    "https://liaotian.ysbdwz.dpdns.org",
                    "聊天服务器地址（协议 + 域名，不带结尾斜杠）");
            channel = cfg.getString("channel", "chat", "global",
                    "频道名：同一个频道里的人互相看得见");
            pollMillis = cfg.getInt("pollMillis", "chat", 1500, 300, 60000,
                    "多久取一次新消息（毫秒）。世界越小越好，服务器越远越要大");
            timeoutMillis = cfg.getInt("timeoutMillis", "chat", 8000, 1000, 60000,
                    "单次请求超时（毫秒）");
            token = cfg.getString("token", "chat", "",
                    "访问令牌（可选）。会作为 X-TH-Token 头发给服务器");
            suffixWithWorld = cfg.getBoolean("suffixWithWorld", "chat", false,
                    "名字后面缀上目录名，避免不同服务器的同名玩家撞在一起");
            historyLimit = cfg.getInt("historyLimit", "chat", 400, 50, 5000,
                    "本地保留多少条聊天记录");
            autoConnect = cfg.getBoolean("autoConnect", "chat", true,
                    "打开界面时自动连接");
        } catch (Exception e) {
            THMod.log.warn("读取配置失败，用默认值: {}", e.toString());
        } finally {
            if (cfg.hasChanged()) {
                cfg.save();
            }
        }
    }

    /** 规范化端点：去掉结尾斜杠，没有协议就补 https:// */
    public static String baseUrl() {
        String u = endpoint == null ? "" : endpoint.trim();
        if (u.isEmpty()) {
            return "https://liaotian.ysbdwz.dpdns.org";
        }
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
