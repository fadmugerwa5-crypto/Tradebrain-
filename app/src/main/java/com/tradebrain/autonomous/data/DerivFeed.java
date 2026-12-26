package com.tradebrain.autonomous.data;

import com.tradebrain.autonomous.engine.Candle;
import com.tradebrain.autonomous.engine.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/** Deriv's public price feed. No login or API key is needed to read candles. */
public final class DerivFeed {
    public static final String URL = "wss://api.derivws.com/trading/v1/options/ws/public";
    private static final OkHttpClient CLIENT = new OkHttpClient();

    private DerivFeed() {}

    /** Closed candles, oldest first. Pages backwards (5000 per request) until count is reached. */
    public static List<Candle> fetch(String symbol, int granularity, int count) throws Exception {
        List<Candle> out = new ArrayList<Candle>();
        long end = -1;
        int left = count;
        while (left > 0) {
            List<Candle> chunk = one(symbol, granularity, Math.min(5000, Math.max(50, left)), end);
            if (chunk.isEmpty()) break;
            if (!out.isEmpty() && chunk.get(chunk.size() - 1).t >= out.get(0).t) break;
            out.addAll(0, chunk);
            left -= 5000;
            end = chunk.get(0).t - 1;
        }
        long nowSec = System.currentTimeMillis() / 1000;
        while (!out.isEmpty() && out.get(out.size() - 1).t + granularity > nowSec) out.remove(out.size() - 1); // drop the forming candle
        return out;
    }

    private static List<Candle> one(String symbol, int granularity, int count, long end) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<String> reply = new AtomicReference<String>();
        final AtomicReference<String> error = new AtomicReference<String>();
        StringBuilder req = new StringBuilder();
        req.append("{\"ticks_history\":\"").append(symbol).append("\",\"adjust_start_time\":1,\"count\":").append(count)
           .append(",\"end\":").append(end < 0 ? "\"latest\"" : String.valueOf(end))
           .append(",\"start\":1,\"granularity\":").append(granularity).append(",\"style\":\"candles\",\"req_id\":1}");
        final String payload = req.toString();
        Request request = new Request.Builder().url(URL).build();
        WebSocket ws = CLIENT.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket w, Response r) { w.send(payload); }
            @Override public void onMessage(WebSocket w, String text) { reply.set(text); done.countDown(); }
            @Override public void onFailure(WebSocket w, Throwable t, Response r) { error.set(String.valueOf(t.getMessage())); done.countDown(); }
            @Override public void onClosed(WebSocket w, int code, String reason) { done.countDown(); }
        });
        boolean ok = done.await(25, TimeUnit.SECONDS);
        ws.close(1000, "done");
        if (!ok) throw new Exception("Deriv did not answer in time");
        if (reply.get() == null) throw new Exception("No connection to Deriv" + (error.get() != null ? " (" + error.get() + ")" : ""));
        Map<String, Object> m = Json.obj(Json.parse(reply.get()));
        if (m.get("error") != null) throw new Exception("Deriv: " + Json.str(Json.obj(m.get("error")).get("message"), "error"));
        List<Candle> out = new ArrayList<Candle>();
        for (Object o : Json.arr(m.get("candles"))) {
            Map<String, Object> k = Json.obj(o);
            out.add(new Candle(Json.lng(k.get("epoch"), 0), Json.num(k.get("open"), 0), Json.num(k.get("high"), 0), Json.num(k.get("low"), 0), Json.num(k.get("close"), 0)));
        }
        return out;
    }
}
