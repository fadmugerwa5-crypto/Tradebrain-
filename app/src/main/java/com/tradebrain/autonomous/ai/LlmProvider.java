package com.tradebrain.autonomous.ai;

import com.tradebrain.autonomous.engine.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/** One class for Groq, OpenAI, OpenRouter and Claude keys. The provider is detected from the key. Rate limited. */
public final class LlmProvider implements AiProvider {
    private final List<String> keys = new ArrayList<String>();
    private int next;
    private long lastCall;
    private final LinkedList<Long> calls = new LinkedList<Long>();
    private final int maxPerHour;

    public LlmProvider(String commaSeparatedKeys, int maxPerHour) {
        for (String k : commaSeparatedKeys.split(",")) { String t = k.trim(); if (!t.isEmpty()) keys.add(t); }
        this.maxPerHour = maxPerHour;
    }

    public boolean hasKeys() { return !keys.isEmpty(); }

    public static String detect(String key) {
        if (key.startsWith("gsk_")) return "Groq";
        if (key.startsWith("sk-ant")) return "Claude";
        if (key.startsWith("sk-or-")) return "OpenRouter";
        if (key.startsWith("sk-")) return "OpenAI";
        return "";
    }

    public synchronized String complete(String system, String user) throws Exception {
        if (keys.isEmpty()) throw new IOException("no AI key");
        long now = System.currentTimeMillis();
        while (!calls.isEmpty() && now - calls.getFirst() > 3600000L) calls.removeFirst();
        if (calls.size() >= maxPerHour) throw new IOException("hourly AI call budget used up");
        long wait = 1500 - (now - lastCall);
        if (wait > 0) Thread.sleep(wait);
        lastCall = System.currentTimeMillis();
        calls.addLast(lastCall);
        Exception last = null;
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(next++ % keys.size());
            try { return call(key, system, user); } catch (IOException e) { last = e; }
        }
        throw last != null ? last : new IOException("AI call failed");
    }

    private String call(String key, String system, String user) throws IOException {
        String kind = detect(key);
        if (kind.equals("Claude")) return claude(key, system, user);
        if (kind.equals("Groq")) return openAi("https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", key, system, user, true);
        if (kind.equals("OpenRouter")) return openAi("https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4o-mini", key, system, user, false);
        if (kind.equals("OpenAI")) return openAi("https://api.openai.com/v1/chat/completions", "gpt-4o-mini", key, system, user, true);
        throw new IOException("unrecognised key type");
    }

    private String openAi(String url, String model, String key, String system, String user, boolean jsonMode) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", model); body.put("temperature", 0.2); body.put("max_tokens", 500);
        if (jsonMode) { Map<String, Object> rf = new LinkedHashMap<String, Object>(); rf.put("type", "json_object"); body.put("response_format", rf); }
        List<Object> msgs = new ArrayList<Object>();
        msgs.add(msg("system", system)); msgs.add(msg("user", user));
        body.put("messages", msgs);
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("Authorization", "Bearer " + key);
        String resp = post(url, h, Json.write(body));
        Map<String, Object> r = Json.obj(Json.parse(resp));
        List<Object> ch = Json.arr(r.get("choices"));
        if (ch.isEmpty()) throw new IOException("empty AI reply");
        return Json.str(Json.obj(Json.obj(ch.get(0)).get("message")).get("content"), "");
    }

    private String claude(String key, String system, String user) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", "claude-haiku-5-5"); body.put("max_tokens", 500); body.put("system", system);
        List<Object> msgs = new ArrayList<Object>();
        msgs.add(msg("user", user));
        body.put("messages", msgs);
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("x-api-key", key); h.put("anthropic-version", "2023-06-01");
        String resp = post("https://api.anthropic.com/v1/messages", h, Json.write(body));
        List<Object> content = Json.arr(Json.obj(Json.parse(resp)).get("content"));
        if (content.isEmpty()) throw new IOException("empty AI reply");
        return Json.str(Json.obj(content.get(0)).get("text"), "");
    }

    private static Map<String, Object> msg(String role, String content) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("role", role); m.put("content", content);
        return m;
    }

    private static String post(String url, Map<String, String> headers, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            OutputStream o = c.getOutputStream();
            try { o.write(body.getBytes(Charset.forName("UTF-8"))); } finally { o.close(); }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : read(in);
            if (code >= 400) throw new IOException("AI HTTP " + code + ": " + (text.length() > 120 ? text.substring(0, 120) : text));
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try { while ((n = in.read(buf)) > 0) b.write(buf, 0, n); } finally { in.close(); }
        return new String(b.toByteArray(), Charset.forName("UTF-8"));
    }

    /** Pull the first JSON object out of a model reply that may contain extra words. */
    public static Map<String, Object> extractJson(String text) {
        int a = text.indexOf('{'), b = text.lastIndexOf('}');
        if (a < 0 || b <= a) throw new IllegalArgumentException("no JSON in reply");
        return Json.obj(Json.parse(text.substring(a, b + 1)));
    }
}
