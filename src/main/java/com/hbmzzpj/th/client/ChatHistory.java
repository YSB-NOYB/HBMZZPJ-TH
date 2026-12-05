package com.hbmzzpj.th.client;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.THMod;

/**
 * 本地聊天记录：{@code config/hbmzzpj_th/history-<频道>.json}。
 *
 * <p>★ 记录跟着<b>人</b>走，不跟着存档走：换存档、换服务器、单人游戏里也能翻到
 * 之前聊过的东西。按频道分文件，免得不同频道的内容混在一起。
 */
public final class ChatHistory {

    private ChatHistory() {
    }

    private static File fileFor(String channel) {
        File dir = new File("config", "hbmzzpj_th");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            THMod.log.warn("建不出配置目录 {}", dir);
        }
        return new File(dir, "history-" + safe(channel) + ".json");
    }

    private static String safe(String s) {
        return s == null ? "global" : s.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    /** 读历史（文件不存在就返回空表） */
    public static List<ChatMessage> load(String channel) {
        List<ChatMessage> out = new ArrayList<ChatMessage>();
        File f = fileFor(channel);
        if (!f.isFile()) {
            return out;
        }
        try {
            Reader r = new InputStreamReader(new FileInputStream(f), "UTF-8");
            JsonElement root = new JsonParser().parse(r);
            r.close();
            if (root.isJsonObject()) {
                JsonElement arr = root.getAsJsonObject().get("messages");
                if (arr != null && arr.isJsonArray()) {
                    for (JsonElement e : arr.getAsJsonArray()) {
                        if (!e.isJsonObject()) {
                            continue;
                        }
                        JsonObject o = e.getAsJsonObject();
                        ChatMessage m = new ChatMessage();
                        m.user = o.has("user") ? o.get("user").getAsString() : "";
                        m.displayName = o.has("displayName") ? o.get("displayName").getAsString() : m.user;
                        m.text = o.has("text") ? o.get("text").getAsString() : "";
                        m.timestamp = o.has("timestamp") ? o.get("timestamp").getAsLong() : 0L;
                        m.type = o.has("type") ? o.get("type").getAsString() : "";
                        m.ai = o.has("ai") && o.get("ai").getAsBoolean();
                        out.add(m);
                    }
                }
            }
        } catch (Throwable t) {
            THMod.log.warn("读聊天记录失败（{}）: {}", f, t.toString());
        }
        return out;
    }

    /** 写历史（超过上限就丢掉最旧的） */
    public static void save(String channel, List<ChatMessage> messages) {
        try {
            int from = Math.max(0, messages.size() - THConfig.historyLimit);
            JsonArray arr = new JsonArray();
            for (int i = from; i < messages.size(); i++) {
                ChatMessage m = messages.get(i);
                JsonObject o = new JsonObject();
                o.addProperty("user", m.user);
                o.addProperty("displayName", m.displayName);
                o.addProperty("text", m.text);
                o.addProperty("timestamp", m.timestamp);
                o.addProperty("type", m.type);
                o.addProperty("ai", m.ai);
                arr.add(o);
            }
            JsonObject root = new JsonObject();
            root.addProperty("channel", channel);
            root.add("messages", arr);
            File f = fileFor(channel);
            Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            new Gson().toJson(root, w);
            w.close();
        } catch (Throwable t) {
            THMod.log.warn("写聊天记录失败: {}", t.toString());
        }
    }
}
