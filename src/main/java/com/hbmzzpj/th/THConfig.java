package com.hbmzzpj.th;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * 配置：端点、云聊账号、房间、轮询间隔、历史条数。
 *
 * <p>★ 账号是「云聊」自己的账号（web / 桌面 / 手机客户端上都行），
 * 不是在 Minecraft 里注册的。没填账号时界面只显示一条提示，不会崩。
 */
public final class THConfig {

    /** 聊天服务器端点 */
    public static String endpoint = "https://liaotian.ysbdwz.dpdns.org";
    /** 云聊账号（用户名） */
    public static String username = "";
    /** 云聊账号（密码） */
    public static String password = "";
    /** 房间名（默认「HBM交流」，是服务器上现成的公开房间） */
    public static String room = "HBM交流";
    /** 轮询间隔（毫秒） */
    public static int pollMillis = 2000;
    /** 请求超时（毫秒） */
    public static int timeoutMillis = 10000;
    /** 本地保留多少条历史 */
    public static int historyLimit = 300;
    /** 打开界面时自动连接 */
    public static boolean autoConnect = true;
    /** 用 displayName 显示（关掉就用登录名） */
    public static boolean useDisplayName = true;

    private THConfig() {
    }

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        try {
            cfg.load();
            endpoint = cfg.getString("endpoint", "chat", "https://liaotian.ysbdwz.dpdns.org",
                    "云聊服务器地址（不带结尾斜杠）");
            username = cfg.getString("username", "chat", "",
                    "云聊账号的用户名（先在 web/桌面/手机客户端注册）");
            password = cfg.getString("password", "chat", "",
                    "云聊账号的密码");
            room = cfg.getString("room", "chat", "HBM交流",
                    "要进的房间名。服务器上现成的有「HBM交流」「大厅~ 都来看看吧(●'◡'●)」");
            pollMillis = cfg.getInt("pollMillis", "chat", 2000, 500, 60000,
                    "多久拉一次消息（毫秒）");
            timeoutMillis = cfg.getInt("timeoutMillis", "chat", 10000, 1000, 60000,
                    "单次请求超时（毫秒）");
            historyLimit = cfg.getInt("historyLimit", "chat", 300, 50, 5000,
                    "本地保留多少条聊天记录");
            autoConnect = cfg.getBoolean("autoConnect", "chat", true,
                    "打开界面时自动连接");
            useDisplayName = cfg.getBoolean("useDisplayName", "chat", true,
                    "显示名用云端昵称（关掉就用登录名）");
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

    /** 账号填了没有 */
    public static boolean hasCredentials() {
        return username != null && !username.trim().isEmpty()
                && password != null && !password.isEmpty();
    }
}
