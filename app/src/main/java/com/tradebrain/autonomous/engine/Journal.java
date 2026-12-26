package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every decision, with the probability the system believed. Calibration shows whether that belief is honest. */
public final class Journal {
    public static final class Entry {
        public long t;
        public String market, strategy, decision, reason;
        public int side, posId;
        public double prob, stopDist, tpR;
        public boolean resolved;
        public double r;
    }

    public final List<Entry> entries = new ArrayList<Entry>();

    public Entry add(long t, String market, String strategy, int side, double prob, String decision, String reason, double stopDist, double tpR, int posId) {
        Entry e = new Entry();
        e.t = t; e.market = market; e.strategy = strategy; e.side = side; e.prob = prob;
        e.decision = decision; e.reason = reason; e.stopDist = stopDist; e.tpR = tpR; e.posId = posId;
        entries.add(e);
        if (entries.size() > 600) entries.remove(0);
        return e;
    }

    public void resolveTrade(int posId, double r) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.posId == posId && "TRADE".equals(e.decision)) { e.resolved = true; e.r = r; return; }
        }
    }

    /** Buckets of predicted probability: {low, high, count, avgPredicted, observedWinRate}. */
    public List<double[]> calibration() {
        double[] edges = {0, 0.4, 0.5, 0.6, 1.01};
        List<double[]> out = new ArrayList<double[]>();
        for (int b = 0; b < edges.length - 1; b++) {
            int n = 0; double pred = 0, wins = 0;
            for (Entry e : entries) {
                if (!e.resolved || !"TRADE".equals(e.decision) || e.prob < edges[b] || e.prob >= edges[b + 1]) continue;
                n++; pred += e.prob; if (e.r > 0) wins++;
            }
            out.add(new double[]{edges[b], Math.min(edges[b + 1], 1.0), n, n > 0 ? pred / n : 0, n > 0 ? wins / n : 0});
        }
        return out;
    }

    public int resolvedTrades() {
        int n = 0;
        for (Entry e : entries) if (e.resolved && "TRADE".equals(e.decision)) n++;
        return n;
    }

    public double brier() {
        double s = 0; int n = 0;
        for (Entry e : entries) {
            if (!e.resolved || !"TRADE".equals(e.decision)) continue;
            double y = e.r > 0 ? 1 : 0;
            s += (e.prob - y) * (e.prob - y); n++;
        }
        return n > 0 ? s / n : 0;
    }

    /** observed win rate / predicted win rate, once there are at least 30 resolved trades. */
    public double calibrationRatio() {
        double pred = 0, wins = 0; int n = 0;
        for (Entry e : entries) {
            if (!e.resolved || !"TRADE".equals(e.decision)) continue;
            n++; pred += e.prob; if (e.r > 0) wins++;
        }
        if (n < 30 || pred <= 0) return 1.0;
        return wins / pred;
    }

    /** Skipped signals that later turned out profitable vs losing: {count, avgR}. */
    public double[] skippedSummary() {
        int n = 0; double sum = 0;
        for (Entry e : entries) if (e.resolved && "SKIP".equals(e.decision)) { n++; sum += e.r; }
        return new double[]{n, n > 0 ? sum / n : 0};
    }

    public List<Object> toList() {
        List<Object> l = new ArrayList<Object>();
        int from = Math.max(0, entries.size() - 300);
        for (int i = from; i < entries.size(); i++) {
            Entry e = entries.get(i);
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("t", e.t); m.put("m", e.market); m.put("s", e.strategy); m.put("side", e.side); m.put("p", e.prob);
            m.put("d", e.decision); m.put("why", e.reason); m.put("sd", e.stopDist); m.put("tp", e.tpR);
            m.put("pid", e.posId); m.put("res", e.resolved); m.put("r", e.r);
            l.add(m);
        }
        return l;
    }

    public void load(List<Object> l) {
        entries.clear();
        for (Object o : l) {
            Map<String, Object> m = Json.obj(o);
            Entry e = new Entry();
            e.t = Json.lng(m.get("t"), 0); e.market = Json.str(m.get("m"), ""); e.strategy = Json.str(m.get("s"), "");
            e.side = Json.integer(m.get("side"), 0); e.prob = Json.num(m.get("p"), 0.5); e.decision = Json.str(m.get("d"), "SKIP");
            e.reason = Json.str(m.get("why"), ""); e.stopDist = Json.num(m.get("sd"), 0); e.tpR = Json.num(m.get("tp"), 1.5);
            e.posId = Json.integer(m.get("pid"), 0); e.resolved = Json.bool(m.get("res"), false); e.r = Json.num(m.get("r"), 0);
            entries.add(e);
        }
    }
}
