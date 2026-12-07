package com.hbmzzpj.th.transport;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.bind.DatatypeConverter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.client.ChatMessage;

/**
 * 「云聊」的接口实现 —— 协议照<b>真实服务端</b>来的（不是猜的）。
 *
 * <h3>登录</h3>
 * <pre>
 * POST /api/login  {"username":"ysb","password":"***"}
 *      200 {"username":"ysb","displayName":"斯博","avatar":"pic_1"}   ← error 字段存在 = 失败
 * 之后每个请求都带：X-Auth: {"username":"ysb"}
 * </pre>
 *
 * <h3>拉消息（整个房间的历史，服务端不分页、没有 since）</h3>
 * <pre>
 * GET /api/messages/&lt;URL 编码的房间名&gt;
 *      200 {"messages":[{"user":..,"displayName":..,"text":..,"timestamp":..,"type":..,"ai":..}]}
 * </pre>
 *
 * <h3>发消息</h3>
 * <pre>
 * POST /api/messages/&lt;房间名&gt;  {"text":"hi"}
 *      200 {"message":{...}}      ← error 字段存在 = 失败
 * </pre>
 *
 * <p>★ 服务端<b>没有消息 id</b>：去重靠 {@link ChatMessage#key()}（user+timestamp+text）。
 * <p>★ {@code X-Auth} 是明文 JSON，不是真令牌 —— 这是服务端的设计，别把它当鉴权。
 */
public class YunLiaoTransport implements ChatTransport {

    private final String base;
    private final String room;
    /** 登录名（手动账号 或 UUID 自动账号） */
    private final String user;
    /** 密码 */
    private final String pass;
    /** 自动账号：登录前先尝试注册 */
    private final boolean autoRegister;
    /** 想设置的昵称（玩家名）；空 = 不改 */
    private final String nickname;
    /** 登录后的头像名（可选，界面不用也行） */
    public String avatar = "";
    /** 登录后的显示名 */
    public String displayName = "";

    public YunLiaoTransport(String base, String room, String user, String pass,
                            boolean autoRegister, String nickname) {
        this.base = base;
        this.room = room == null || room.trim().isEmpty() ? "HBM交流" : room.trim();
        this.user = user == null ? "" : user;
        this.pass = pass == null ? "" : pass;
        this.autoRegister = autoRegister;
        this.nickname = nickname == null ? "" : nickname;
    }

    @Override
    public void connect() throws Exception {
        if (user.isEmpty() || pass.isEmpty()) {
            throw new IllegalStateException("没有可用的账号（配置里没填，也没拿到玩家 UUID）");
        }
        if (autoRegister) {
            // ★ UUID 账号第一次用要注册。已经注册过会返回 error，忽略即可；
            //   密码是从 UUID 推出的固定值，所以每次登录都对得上。
            JsonObject reg = new JsonObject();
            reg.addProperty("username", user);
            reg.addProperty("password", pass);
            reg.addProperty("avatar", "A1");
            try {
                http("POST", base + "/api/register", reg.toString(), false);
            } catch (Throwable ignored) {
                // 已存在 / 网络抖动都无所谓，下面登录会给出真实结论
            }
        }
        JsonObject req = new JsonObject();
        req.addProperty("username", user);
        req.addProperty("password", pass);
        String body = http("POST", base + "/api/login", req.toString(), false);
        JsonObject o = parseObj(body);
        if (o == null) {
            throw new java.io.IOException("登录返回不是 JSON");
        }
        if (o.has("error")) {
            throw new IllegalStateException("登录失败：" + o.get("error").getAsString());
        }
        displayName = o.has("displayName") ? o.get("displayName").getAsString() : user;
        avatar = o.has("avatar") ? o.get("avatar").getAsString() : "";
        // UUID 自动账号：把昵称改成玩家名（服务端默认昵称 = 用户名，一串 mc+UUID 不好看）
        if (autoRegister && !nickname.isEmpty() && !nickname.equals(displayName)) {
            try {
                JsonObject prof = new JsonObject();
                prof.addProperty("displayName", nickname);
                http("PUT", base + "/api/profile", prof.toString(), true);
                displayName = nickname;
            } catch (Throwable ignored) {
                // 改昵称失败不影响聊天
            }
        }
        // 拿一次房间是否存在，免得界面上一直"在线"却没人说话
        fetchRooms();
    }

    @Override
    public List<ChatMessage> fetch(long sinceId, int limit) throws Exception {
        // sinceId/limit 服务端不支持：整份拉回来，客户端自己去重
        String body = http("GET", base + "/api/messages/" + enc(room), null, true);
        JsonObject o = parseObj(body);
        List<ChatMessage> out = new ArrayList<ChatMessage>();
        if (o == null) {
            throw new java.io.IOException("消息返回不是 JSON");
        }
        if (o.has("error")) {
            throw new IllegalStateException(o.get("error").getAsString());
        }
        JsonElement arrEl = o.get("messages");
        if (arrEl == null || !arrEl.isJsonArray()) {
            return out;
        }
        JsonArray arr = arrEl.getAsJsonArray();
        for (JsonElement e : arr) {
            if (!e.isJsonObject()) {
                continue;
            }
            ChatMessage m = parse(e.getAsJsonObject());
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    @Override
    public ChatMessage send(String sender, String text) throws Exception {
        JsonObject req = new JsonObject();
        req.addProperty("text", text);
        String body = http("POST", base + "/api/messages/" + enc(room), req.toString(), true);
        JsonObject o = parseObj(body);
        if (o == null) {
            return null;
        }
        if (o.has("error")) {
            throw new IllegalStateException(o.get("error").getAsString());
        }
        if (o.has("message") && o.get("message").isJsonObject()) {
            return parse(o.getAsJsonObject("message"));
        }
        return null;
    }

    /** 服务端单文件上限 2MB（和网页前端一致），超了直接拒，别浪费带宽 */
    private static final long MAX_FILE_BYTES = 2L * 1024L * 1024L;

    /**
     * 上传一个文件到当前房间。
     *
     * <pre>
     * POST /api/files/upload
     * {"conv":"room:HBM交流","name":"xx.png","path":"","size":123,"type":"image/png","data":"base64..."}
     * → 200 {"message":{...,"type":"file","file":{...}}}
     * </pre>
     * ★ conv 必须是 {@code room:}+房间名 —— 实测只有这样消息才落进 {@code GET /api/messages/房间}。
     * ★ 带 X-Auth；服务端用 user 字段标明是谁发的。
     */
    @Override
    public ChatMessage sendFile(File file) throws Exception {
        if (file == null || !file.isFile()) {
            throw new java.io.IOException("文件不存在：" + (file == null ? "null" : file.getName()));
        }
        long size = file.length();
        if (size <= 0L) {
            throw new java.io.IOException("空文件：" + file.getName());
        }
        if (size > MAX_FILE_BYTES) {
            throw new java.io.IOException("超过 2MB，服务端不让传：" + file.getName()
                    + "（" + (size / 1024L) + "KB）");
        }
        byte[] bytes = new byte[(int) size];
        FileInputStream fin = new FileInputStream(file);
        try {
            int off = 0;
            while (off < bytes.length) {
                int n = fin.read(bytes, off, bytes.length - off);
                if (n <= 0) {
                    break;
                }
                off += n;
            }
            if (off < bytes.length) {
                byte[] exact = new byte[off];
                System.arraycopy(bytes, 0, exact, 0, off);
                bytes = exact;
            }
        } finally {
            fin.close();
        }

        JsonObject req = new JsonObject();
        req.addProperty("conv", "room:" + room);
        req.addProperty("name", file.getName());
        req.addProperty("path", "");
        req.addProperty("size", bytes.length);
        req.addProperty("type", mimeOf(file.getName()));
        req.addProperty("data", DatatypeConverter.printBase64Binary(bytes));

        String body = http("POST", base + "/api/files/upload", req.toString(), true);
        JsonObject o = parseObj(body);
        if (o == null) {
            return null;
        }
        if (o.has("error")) {
            throw new IllegalStateException(o.get("error").getAsString());
        }
        if (o.has("message") && o.get("message").isJsonObject()) {
            return parse(o.getAsJsonObject("message"));
        }
        return null;
    }

    private static String mimeOf(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".bmp")) return "image/bmp";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        return "application/octet-stream";
    }

    @Override
    public void close() {
        // 无状态
    }

    @Override
    public String describe() {
        return "云聊 " + room;
    }

    /** 房间列表（只在连接时拿一次，用来确认房间拼写） */
    public List<String> fetchRooms() throws Exception {
        List<String> names = new ArrayList<String>();
        String body = http("GET", base + "/api/rooms", null, true);
        JsonObject o = parseObj(body);
        if (o == null || !o.has("rooms") || !o.get("rooms").isJsonArray()) {
            return names;
        }
        for (JsonElement e : o.getAsJsonArray("rooms")) {
            if (e.isJsonObject() && e.getAsJsonObject().has("name")) {
                names.add(e.getAsJsonObject().get("name").getAsString());
            }
        }
        return names;
    }

    // ---------------------------------------------------------------- 工具

    private static ChatMessage parse(JsonObject o) {
        if (!o.has("text")) {
            return null;
        }
        ChatMessage m = new ChatMessage();
        m.user = o.has("user") ? o.get("user").getAsString() : "";
        m.displayName = o.has("displayName") ? o.get("displayName").getAsString() : m.user;
        m.text = o.get("text").getAsString();
        m.timestamp = o.has("timestamp") ? o.get("timestamp").getAsLong() : System.currentTimeMillis();
        m.type = o.has("type") && !o.get("type").isJsonNull() ? o.get("type").getAsString() : "";
        m.ai = o.has("ai") && o.get("ai").getAsBoolean();
        m.file = parseFile(o);
        return m;
    }

    /** 解析 file 字段（图片/音频消息），没有就返回 null */
    private static com.hbmzzpj.th.client.MediaFile parseFile(JsonObject o) {
        if (!o.has("file") || !o.get("file").isJsonObject()) {
            return null;
        }
        JsonObject f = o.getAsJsonObject("file");
        com.hbmzzpj.th.client.MediaFile mf = new com.hbmzzpj.th.client.MediaFile();
        if (f.has("id") && !f.get("id").isJsonNull()) {
            mf.id = f.get("id").getAsString();
        }
        if (f.has("name") && !f.get("name").isJsonNull()) {
            mf.name = f.get("name").getAsString();
        }
        if (f.has("path") && !f.get("path").isJsonNull()) {
            mf.path = f.get("path").getAsString();
        }
        if (f.has("size") && !f.get("size").isJsonNull()) {
            try {
                mf.size = f.get("size").getAsLong();
            } catch (Throwable ignored) {
            }
        }
        return mf.valid() ? mf : null;
    }

    private static JsonObject parseObj(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }
        try {
            JsonElement e = new JsonParser().parse(body);
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 发请求。
     *
     * @param withAuth 要不要带 {@code X-Auth}
     */
    private String http(String method, String url, String jsonBody, boolean withAuth) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(THConfig.timeoutMillis);
            conn.setReadTimeout(THConfig.timeoutMillis);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "HBMZZPJ-TH/1.0");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (withAuth) {
                // ★ X-Auth 是明文 JSON。非 ASCII 用户名要转成 unicode 转义（反斜杠 u 加四位十六进制），
                //   否则 HttpURLConnection 按 ISO-8859-1 写头会直接坏掉。
                conn.setRequestProperty("X-Auth", authHeader());
            }
            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes("UTF-8");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = conn.getOutputStream();
                os.write(bytes);
                os.close();
            }
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(in);
            if (code < 200 || code >= 300) {
                // 云聊的错误体也是 JSON（{"error":...}），原样交给上层解析
                if (body != null && body.trim().startsWith("{")) {
                    return body;
                }
                throw new java.io.IOException("HTTP " + code);
            }
            return body;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** {"username":"..."}；非 ASCII 字符转成 unicode 转义，保证请求头是纯 ASCII */
    private String authHeader() {
        StringBuilder sb = new StringBuilder("{\"username\":\"");
        String u = user == null ? "" : user;
        for (int i = 0; i < u.length(); i++) {
            char c = u.charAt(i);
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

    private static String readAll(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        char[] buf = new char[2048];
        int n;
        while ((n = r.read(buf)) > 0) {
            sb.append(buf, 0, n);
        }
        r.close();
        return sb.toString();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
