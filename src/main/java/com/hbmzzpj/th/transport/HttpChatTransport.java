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
 * HTTP 版传输层：轮询 {@code GET /api/messages}，发送 {@code POST /api/send}。
 *
 * <h3>协议（服务端照这个实现就能对上）</h3>
 * <pre>
 * GET  {base}/api/messages?channel=&lt;频道&gt;&since=&lt;最大消息号&gt;&limit=&lt;n&gt;
 *      200 {"messages":[{"id":1,"sender":"A","text":"hi","time":1699999999000}]}
 *
 * POST {base}/api/send
 *      {"channel":"global","sender":"A","text":"hi"}
 *      200 {"ok":true,"id":2}          ← 也可以直接回一条 message 对象
 * </pre>
 * 可选请求头 {@code X-TH-Token: <token>}。任何非 2xx 都当失败，交给上层重试。
 */
public class HttpChatTransport implements ChatTransport {

    private final String base;
    private final String channel;

    public HttpChatTransport(String base, String channel) {
        this.base = base;
        this.channel = channel;
    }

    @Override
    public void connect() throws Exception {
        // 健康检查：要一条最新消息。能解析出 JSON 就算通。
        fetch(0L, 1);
    }

    @Override
    public List<ChatMessage> fetch(long sinceId, int limit) throws Exception {
        String url = base + "/api/messages?channel=" + enc(channel)
                + "&since=" + sinceId + "&limit=" + Math.max(1, limit);
        String body = http("GET", url, null);
        List<ChatMessage> out = new ArrayList<ChatMessage>();
        if (body == null || body.isEmpty()) {
            return out;
        }
        JsonElement root = new JsonParser().parse(body);
        if (!root.isJsonObject()) {
            return out;
        }
        JsonObject o = root.getAsJsonObject();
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
        req.addProperty("channel", channel);
        req.addProperty("sender", sender);
        req.addProperty("text", text);
        String body = http("POST", base + "/api/send", req.toString());
        if (body == null || body.isEmpty()) {
            return null;
        }
        try {
            JsonElement root = new JsonParser().parse(body);
            if (!root.isJsonObject()) {
                return null;
            }
            JsonObject o = root.getAsJsonObject();
            // 回执可能是 {"ok":true,"id":2}，也可能直接是一条 message 对象
            if (o.has("messages") || o.has("id") && !o.has("text")) {
                long id = o.has("id") ? o.get("id").getAsLong() : 0L;
                return id > 0 ? new ChatMessage(id, sender, text, System.currentTimeMillis()) : null;
            }
            if (o.has("message")) {
                return parse(o.getAsJsonObject("message"));
            }
        } catch (Throwable ignored) {
            // 回执解析失败不影响"发出去了"这件事
        }
        return null;
    }

    @Override
    public void close() {
        // 无状态：没有要关的
    }

    @Override
    public String describe() {
        return "HTTP 轮询 " + base;
    }

    // ---------------------------------------------------------------- 工具

    private static ChatMessage parse(JsonObject o) {
        if (!o.has("text")) {
            return null;
        }
        ChatMessage m = new ChatMessage();
        m.id = o.has("id") ? o.get("id").getAsLong() : 0L;
        m.sender = o.has("sender") ? o.get("sender").getAsString() : "?";
        m.text = o.get("text").getAsString();
        m.time = o.has("time") ? o.get("time").getAsLong() : System.currentTimeMillis();
        return m;
    }

    private String http(String method, String url, String jsonBody) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(THConfig.timeoutMillis);
            conn.setReadTimeout(THConfig.timeoutMillis);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "HBMZZPJ-TH/1.0");
            if (!THConfig.token.isEmpty()) {
                conn.setRequestProperty("X-TH-Token", THConfig.token);
            }
            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes("UTF-8");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = conn.getOutputStream();
                os.write(bytes);
                os.close();
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new java.io.IOException("HTTP " + code);
            }
            InputStream in = conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            char[] buf = new char[2048];
            int n;
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
            }
            r.close();
            return sb.toString();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
