package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Capital ladder: REJECTED -> PAPER (quarter risk) -> PROVEN (full risk) -> DEMOTED when live results sour. */
public final class StrategyGate {
    public enum State { REJECTED, PAPER, PROVEN, DEMOTED }

    public static final class Entry {
        public State state = State.REJECTED;
        public String reason = "";
        public Report report;
        public final List<Double> live = new ArrayList<Double>();
    }

    public final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();

    public static String key(String market, String strategy) { return market + "|" + strategy; }

    public Entry get(String market, String strategy) {
        String k = key(market, strategy);
        Entry e = entries.get(k);
        if (e == null) { e = new Entry(); entries.put(k, e); }
        return e;
    }

    public boolean canTrade(String market, String strategy) {
        Entry e = entries.get(key(market, strategy));
        return e != null && (e.state == State.PAPER || e.state == State.PROVEN);
    }

    public double ladder(String market, String strategy) {
        Entry e = entries.get(key(market, strategy));
        if (e == null) return 0;
        return e.state == State.PROVEN ? 1.0 : (e.state == State.PAPER ? 0.25 : 0);
    }

    public void apply(Report r) {
        Entry e = get(r.market, r.strategy);
        e.report = r;
        e.reason = r.reason;
        if (r.passed) {
            if (e.state == State.REJECTED || e.state == State.DEMOTED) { e.state = State.PAPER; e.live.clear(); }
        } else {
            e.state = (e.state == State.PAPER || e.state == State.PROVEN) ? State.DEMOTED : State.REJECTED;
        }
    }

    public void recordTrade(String market, String strategy, double r) {
        Entry e = entries.get(key(market, strategy));
        if (e == null) return;
        e.live.add(r);
        int n = e.live.size();
        if (e.state == State.PAPER && n >= 30) {
            Stats s = Stats.of(e.live);
            if (s.mean > 0 && s.tstat >= 1.0) { e.state = State.PROVEN; e.reason = "proven on live paper trades"; }
        }
        if ((e.state == State.PAPER || e.state == State.PROVEN) && n >= 20) {
            double m = 0;
            for (int i = n - 20; i < n; i++) m += e.live.get(i);
            if (m / 20 < -0.15) { e.state = State.DEMOTED; e.reason = "last 20 live trades lost " + Validator.fmt(m / 20) + "R each"; }
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Entry> x : entries.entrySet()) {
            Entry e = x.getValue();
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("state", e.state.name()); o.put("reason", e.reason);
            List<Object> live = new ArrayList<Object>();
            int from = Math.max(0, e.live.size() - 100);
            for (int i = from; i < e.live.size(); i++) live.add(e.live.get(i));
            o.put("live", live);
            if (e.report != null) {
                Report r = e.report;
                Map<String, Object> rp = new LinkedHashMap<String, Object>();
                rp.put("n", r.n); rp.put("mean", r.mean); rp.put("win", r.winRate); rp.put("t", r.tstat); rp.put("z", r.zNeed);
                rp.put("pb", r.pBoot); rp.put("bm", r.baseMean); rp.put("bs", r.baseSd); rp.put("pf", r.profitFactor);
                rp.put("dd", r.maxDdR); rp.put("tp", r.avgTpR); rp.put("ok", r.passed); rp.put("why", r.reason);
                o.put("report", rp);
            }
            m.put(x.getKey(), o);
        }
        return m;
    }

    public void load(Map<String, Object> m) {
        entries.clear();
        for (Map.Entry<String, Object> x : m.entrySet()) {
            Map<String, Object> o = Json.obj(x.getValue());
            Entry e = new Entry();
            try { e.state = State.valueOf(Json.str(o.get("state"), "REJECTED")); } catch (IllegalArgumentException ex) { e.state = State.REJECTED; }
            e.reason = Json.str(o.get("reason"), "");
            for (Object v : Json.arr(o.get("live"))) e.live.add(Json.num(v, 0));
            if (o.get("report") != null) {
                Map<String, Object> rp = Json.obj(o.get("report"));
                Report r = new Report();
                String[] kk = x.getKey().split("\\|");
                r.market = kk[0]; r.strategy = kk.length > 1 ? kk[1] : "";
                r.n = Json.integer(rp.get("n"), 0); r.mean = Json.num(rp.get("mean"), 0); r.winRate = Json.num(rp.get("win"), 0);
                r.tstat = Json.num(rp.get("t"), 0); r.zNeed = Json.num(rp.get("z"), 0); r.pBoot = Json.num(rp.get("pb"), 1);
                r.baseMean = Json.num(rp.get("bm"), 0); r.baseSd = Json.num(rp.get("bs"), 0); r.profitFactor = Json.num(rp.get("pf"), 0);
                r.maxDdR = Json.num(rp.get("dd"), 0); r.avgTpR = Json.num(rp.get("tp"), 1.5); r.passed = Json.bool(rp.get("ok"), false);
                r.reason = Json.str(rp.get("why"), "");
                e.report = r;
            }
            entries.put(x.getKey(), e);
        }
    }
}
