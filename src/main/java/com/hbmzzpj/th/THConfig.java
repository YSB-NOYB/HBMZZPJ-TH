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
    /**
     * 默认账号模式：用<b>玩家的 UUID</b> 自动注册/登录一个云聊账号。
     * 填了 username 之后这个就不起作用（手动账号优先）。
     */
    public static boolean autoAccount = true;
    /** 手动账号：云聊用户名（留空 = 用 UUID 自动账号） */
    public static String username = "";
    /** 手动账号：云聊密码 */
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
    /**
     * 消息提示：开着时只要平板在背包里就一直连着云聊，新消息在右下角弹窗。
     * 界面右上角那三个点就是改这个。
     */
    public static boolean notify = false;
    /** 用 displayName 显示（关掉就用登录名） */
    public static boolean useDisplayName = true;

    /** 留着 Configuration 实例，界面上改开关时才能写回文件 */
    private static Configuration cfgInstance;

    private THConfig() {
    }

    /** 改"消息提示"开关并写盘（界面里三个点用这个） */
    public static void setNotify(boolean on) {
        notify = on;
        if (cfgInstance != null) {
            cfgInstance.get("chat", "notify", notify,
                    "消息提示：开着时只要平板在背包里就一直连着云聊，新消息右下角弹窗")
                    .setValue(notify);
            cfgInstance.save();
        }
    }

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        cfgInstance = cfg;
        try {
            cfg.load();
            endpoint = cfg.getString("endpoint", "chat", "https://liaotian.ysbdwz.dpdns.org",
                    "云聊服务器地址（不带结尾斜杠）");
            autoAccount = cfg.getBoolean("autoAccount", "chat", true,
                    "默认用玩家 UUID 自动注册/登录一个云聊账号（每个玩家一个，互不干扰）");
            username = cfg.getString("username", "chat", "",
                    "可选：已有云聊账号的用户名。填了就用它，不再用 UUID 自动账号");
            password = cfg.getString("password", "chat", "",
                    "可选：已有云聊账号的密码");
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
            notify = cfg.getBoolean("notify", "chat", false,
                    "消息提示：开着时只要平板在背包里就一直连着云聊，新消息右下角弹窗");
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

    /** 填了手动账号没有 */
    public static boolean hasCredentials() {
        return username != null && !username.trim().isEmpty()
                && password != null && !password.isEmpty();
    }

    /** 能不能开始登录：手动账号 或 UUID 自动账号 */
    public static boolean canLogin() {
        return hasCredentials() || autoAccount;
    }
}
