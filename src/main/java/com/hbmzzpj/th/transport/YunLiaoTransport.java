package com.hbmzzpj.th.transport;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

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
    /** 登录后的头像名（可选，界面不用也行） */
    public String avatar = "";
    /** 登录后的显示名 */
    public String displayName = "";

    public YunLiaoTransport(String base, String room) {
        this.base = base;
        this.room = room == null || room.trim().isEmpty() ? "HBM交流" : room.trim();
    }

    @Override
    public void connect() throws Exception {
        if (!THConfig.hasCredentials()) {
            throw new IllegalStateException("配置里没填云聊账号（config/hbmzzpj_th.cfg）");
        }
        JsonObject req = new JsonObject();
        req.addProperty("username", THConfig.username);
        req.addProperty("password", THConfig.password);
        String body = http("POST", base + "/api/login", req.toString(), false);
        JsonObject o = parseObj(body);
        if (o == null) {
            throw new java.io.IOException("登录返回不是 JSON");
        }
        if (o.has("error")) {
            throw new IllegalStateException("登录失败：" + o.get("error").getAsString());
        }
        displayName = o.has("displayName") ? o.get("displayName").getAsString() : THConfig.username;
        avatar = o.has("avatar") ? o.get("avatar").getAsString() : "";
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
        return m;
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
    private static String authHeader() {
        StringBuilder sb = new StringBuilder("{\"username\":\"");
        String u = THConfig.username == null ? "" : THConfig.username;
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
