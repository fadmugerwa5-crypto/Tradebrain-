package com.tradebrain.autonomous.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The autonomous trading loop (paper money). Validated rules trade; the AI sets limits and can veto; code enforces. */
public final class Mission {
    public interface Progress { void on(String message, double fraction); }

    public interface Reviewer {
        /** Return a short reason to veto the trade, or null to let it through. */
        String veto(String market, String strategy, int side, double prob, double evR, String features);
    }

    public static final int MAX_KEEP = 3000;
    public static final double MIN_EV = 0.05;

    public final double startCapital;
    public final Caps caps;
    public Limits limits = new Limits();
    public final RiskEngine risk = new RiskEngine();
    public final PaperBroker broker;
    public final StrategyGate gate = new StrategyGate();
    public final Journal journal = new Journal();
    public LimitAdvisor.Proposer proposer;
    public Reviewer reviewer;
    public boolean bootstrapped;

    private final CostModel cm = CostModel.standard();
    private final Map<String, MarketSpec> specs;
    private final List<Strategy> strategies = Strategies.all();
    private final Map<String, List<Candle>> candles = new HashMap<String, List<Candle>>();
    private final Map<String, Series> series = new HashMap<String, Series>();
    private final Map<String, Double> lastPrice = new HashMap<String, Double>();
    private final Map<String, Long> lastProcessed = new HashMap<String, Long>();
    private final LinkedList<String> log = new LinkedList<String>();
    private int closedSinceReview;

    public Mission(double capital, Caps caps, Map<String, MarketSpec> specs) {
        this.startCapital = capital;
        this.caps = caps;
        this.specs = specs;
        this.broker = new PaperBroker(capital, cm);
        this.limits = LimitAdvisor.baseline(context(), caps);
    }

    // ---------------------------------------------------------------- learning

    /** Validate every strategy on every market using long history. Decides which strategies may trade at all. */
    public synchronized void bootstrap(Map<String, List<Candle>> history, Progress pg) {
        int total = history.size() * strategies.size(), done = 0;
        int candidates = Math.max(2, total);
        for (Map.Entry<String, List<Candle>> e : history.entrySet()) {
            String m = e.getKey();
            List<Candle> cs = e.getValue();
            if (cs.size() < Backtester.WARMUP + 200) {
                note(m + ": only " + cs.size() + " candles from the feed, skipped");
                done += strategies.size();
                continue;
            }
            Series s = Series.of(cs);
            for (Strategy st : strategies) {
                if (pg != null) pg.on("Testing " + m + " / " + st.name(), total == 0 ? 1 : done / (double) total);
                long seed = m.hashCode() * 31L + st.name().hashCode();
                Report r = Validator.validate(m, st, s, cm, candidates, seed);
                gate.apply(r);
                done++;
            }
            setHistory(m, cs, true);
        }
        bootstrapped = true;
        int ok = 0;
        for (StrategyGate.Entry en : gate.entries.values()) if (en.state == StrategyGate.State.PAPER || en.state == StrategyGate.State.PROVEN) ok++;
        note("Learning finished: " + ok + " of " + total + " market/strategy pairs passed validation");
        limits = LimitAdvisor.baseline(context(), caps);
        if (pg != null) pg.on("Ready", 1);
    }

    /** Use history for live trading without re-validating (after a restart). Replays candles missed while offline. */
    public synchronized void attachHistory(String market, List<Candle> cs) {
        setHistory(market, cs, true);
        bootstrapped = true;
    }

    private void setHistory(String market, List<Candle> cs, boolean replay) {
        List<Candle> have = new ArrayList<Candle>(cs);
        while (have.size() > MAX_KEEP) have.remove(0);
        candles.put(market, have);
        Series s = Series.of(have);
        series.put(market, s);
        if (s.n > 0) lastPrice.put(market, s.c[s.n - 1]);
        long seen = lastProcessed.containsKey(market) ? lastProcessed.get(market) : Long.MAX_VALUE;
        if (replay && seen != Long.MAX_VALUE) {
            for (int i = 0; i < s.n; i++) if (s.t[i] > seen) processCandle(market, s, i, false);
        }
        if (s.n > 0) lastProcessed.put(market, s.t[s.n - 1]);
    }

    // ---------------------------------------------------------------- live

    /** Feed newly CLOSED candles for one market (oldest first). Safe to pass overlapping data. */
    public synchronized void onCandles(String market, List<Candle> fresh) {
        List<Candle> have = candles.get(market);
        if (have == null) { have = new ArrayList<Candle>(); candles.put(market, have); }
        long lastT = have.isEmpty() ? -1 : have.get(have.size() - 1).t;
        int firstNew = have.size();
        for (Candle c : fresh) if (c.t > lastT) { have.add(c); lastT = c.t; }
        if (have.size() == firstNew) return;
        int drop = 0;
        while (have.size() > MAX_KEEP) { have.remove(0); drop++; }
        firstNew = Math.max(0, firstNew - drop);
        Series s = Series.of(have);
        series.put(market, s);
        for (int i = firstNew; i < s.n; i++) processCandle(market, s, i, i == s.n - 1);
    }

    private void processCandle(String market, Series s, int i, boolean latest) {
        Candle c = new Candle(s.t[i], s.o[i], s.h[i], s.l[i], s.c[i]);
        lastPrice.put(market, s.c[i]);
        lastProcessed.put(market, s.t[i]);
        List<ClosedTrade> closed = broker.onCandle(market, c);
        for (ClosedTrade ct : closed) handleClosed(ct);
        double eq = broker.equity(lastPrice);
        boolean newDay = risk.tick(eq, s.t[i], limits, caps);
        broker.markCurve(s.t[i], eq);
        resolveSkips(market, s);
        if (newDay || !closed.isEmpty()) review(newDay);
        if (risk.killed) {
            if (!broker.open.isEmpty()) {
                for (ClosedTrade ct : broker.closeAll(lastPrice, s.t[i], "KILL")) handleClosed(ct);
                note(risk.blockReason);
            }
            return;
        }
        if (latest && bootstrapped) scan(market, s, i);
    }

    private void handleClosed(ClosedTrade ct) {
        risk.onClosed(ct.pnl);
        gate.recordTrade(ct.market, ct.strategy, ct.r);
        journal.resolveTrade(ct.id, ct.r);
        closedSinceReview++;
        note(String.format(Locale.US, "CLOSED %s %s %s %+.2fR (%s) $%+.2f", ct.market, ct.side > 0 ? "BUY" : "SELL", ct.strategy, ct.r, ct.reason, ct.pnl));
    }

    private static final class Cand { Strategy st; Signal sg; double p, ev; }

    private void scan(String market, Series s, int i) {
        for (Position p : broker.open) if (p.market.equals(market)) return;
        List<Cand> cands = new ArrayList<Cand>();
        double a = s.atr[i];
        for (Strategy st : strategies) {
            if (!gate.canTrade(market, st.name())) continue;
            Signal sg = st.check(s, i);
            if (sg == null) continue;
            Cand c = new Cand();
            c.st = st; c.sg = sg;
            c.p = probability(gate.get(market, st.name()).report);
            c.ev = c.p * sg.tpR - (1 - c.p) - cm.costR(a, sg.stopDist);
            cands.add(c);
        }
        Collections.sort(cands, new Comparator<Cand>() {
            public int compare(Cand x, Cand y) { return Double.compare(y.ev, x.ev); }
        });
        long t = s.t[i];
        double equity = broker.equity(lastPrice);
        for (Cand c : cands) {
            String name = c.st.name();
            if (c.ev < MIN_EV) {
                journal.add(t, market, name, c.sg.side, c.p, "SKIP", "expected value too low (" + fmt(c.ev) + "R)", c.sg.stopDist, c.sg.tpR, 0);
                continue;
            }
            if (reviewer != null) {
                String v = null;
                try { v = reviewer.veto(market, name, c.sg.side, c.p, c.ev, features(s, i)); } catch (Exception ex) { v = null; }
                if (v != null) {
                    journal.add(t, market, name, c.sg.side, c.p, "SKIP", "AI veto: " + v, c.sg.stopDist, c.sg.tpR, 0);
                    note("AI vetoed " + market + " " + name + ": " + v);
                    continue;
                }
            }
            RiskEngine.Proposal pr = new RiskEngine.Proposal();
            pr.market = market; pr.strategy = name; pr.side = c.sg.side; pr.stopDist = c.sg.stopDist;
            pr.ladder = gate.ladder(market, name);
            RiskEngine.Decision d = risk.approve(pr, equity, broker.open, limits, caps, specs);
            if (!d.ok) {
                journal.add(t, market, name, c.sg.side, c.p, "SKIP", "risk: " + d.reason, c.sg.stopDist, c.sg.tpR, 0);
                continue;
            }
            Position pos = broker.openPosition(market, name, c.sg.side, d.units, s.c[i], c.sg.stopDist, c.sg.tpR, a, c.p, pr.ladder, t);
            risk.onOpened();
            journal.add(t, market, name, c.sg.side, c.p, "TRADE", "approved, risk " + fmt(d.riskAmt) + " (" + fmt(pr.ladder * 100) + "% of full size)", c.sg.stopDist, c.sg.tpR, pos.id);
            note(String.format(Locale.US, "OPEN %s %s %s  size %.4g  risk $%.2f  win-prob %.0f%%  EV %+.2fR", market, c.sg.side > 0 ? "BUY" : "SELL", name, d.units, d.riskAmt, c.p * 100, c.ev));
            return;
        }
    }

    private double probability(Report r) {
        if (r == null) return 0.4;
        double p = (r.winRate * r.n + 0.45 * 8) / (r.n + 8.0);
        p *= Math.max(0.7, Math.min(1.1, journal.calibrationRatio()));
        return Math.max(0.2, Math.min(0.8, p));
    }

    private String features(Series s, int i) {
        int from = Math.max(0, i - 300);
        double m = 0;
        for (int j = from; j <= i; j++) m += s.atr[j];
        m /= (i - from + 1);
        return String.format(Locale.US, "adx=%.0f rsi=%.0f atrVsNormal=%.2f trend=%s", s.adx[i], s.rsi[i], m > 0 ? s.atr[i] / m : 1,
                s.ema50[i] > s.ema200[i] ? "up" : "down");
    }

    /** Hypothetical outcome of signals the system declined, to learn whether its filters help or hurt. */
    private void resolveSkips(String market, Series s) {
        for (Journal.Entry e : journal.entries) {
            if (e.resolved || !"SKIP".equals(e.decision) || !e.market.equals(market) || e.stopDist <= 0) continue;
            int idx = -1;
            for (int j = s.n - 1; j >= Math.max(0, s.n - 400); j--) if (s.t[j] == e.t) { idx = j; break; }
            if (idx < 0) continue;
            Trade t = Backtester.simulate(market, s, idx, new Signal(e.strategy, e.side, e.stopDist, e.tpR), cm);
            if (t != null) { e.resolved = true; e.r = t.r; }
        }
    }

    // ---------------------------------------------------------------- limits

    private LimitAdvisor.Context context() {
        LimitAdvisor.Context c = new LimitAdvisor.Context();
        c.balance = broker.balance;
        c.equity = broker.equity(lastPrice);
        c.peak = Math.max(risk.peakEquity, c.equity);
        double vol = 0; int k = 0;
        for (Series s : series.values()) {
            if (s.n < 100) continue;
            int from = Math.max(0, s.n - 300);
            double m = 0;
            for (int j = from; j < s.n; j++) m += s.atr[j];
            m /= (s.n - from);
            if (m > 0) { vol += s.atr[s.n - 1] / m; k++; }
        }
        c.volRatio = k > 0 ? vol / k : 1;
        int n = Math.min(20, broker.closed.size());
        double sum = 0;
        for (int i = broker.closed.size() - n; i < broker.closed.size(); i++) sum += broker.closed.get(i).r;
        c.recentTrades = n;
        c.recentExpectancy = n > 0 ? sum / n : 0;
        return c;
    }

    private void review(boolean sessionStart) {
        LimitAdvisor.Context cx = context();
        Limits base = LimitAdvisor.baseline(cx, caps);
        Limits prop = null;
        boolean askAi = proposer != null && (sessionStart || closedSinceReview >= 10);
        if (askAi) {
            try { prop = proposer.propose(cx, base, caps); } catch (Exception ex) { prop = null; }
            closedSinceReview = 0;
        }
        Limits want = (prop != null ? prop : base).clamp(caps);
        Limits merged = Limits.merge(limits, want, sessionStart).clamp(caps);
        if (!same(merged, limits)) {
            note(String.format(Locale.US, "Limits %s by %s: risk %.2f%%/trade, daily loss %.1f%%, max open %d, total risk %.1f%%",
                    sessionStart ? "set" : "tightened", prop != null ? "AI" : "rules", merged.riskPerTradePct, merged.dailyLossPct, merged.maxOpen, merged.maxTotalRiskPct));
        }
        limits = merged;
    }

    private static boolean same(Limits a, Limits b) {
        return a.riskPerTradePct == b.riskPerTradePct && a.dailyLossPct == b.dailyLossPct && a.maxTotalRiskPct == b.maxTotalRiskPct
                && a.maxOpen == b.maxOpen && a.maxTradesPerDay == b.maxTradesPerDay && a.maxConsecLosses == b.maxConsecLosses;
    }

    public synchronized void resetKill() { risk.killed = false; risk.peakEquity = broker.equity(lastPrice); risk.blockReason = ""; note("Kill switch reset by user"); }

    public synchronized void note(String msg) {
        log.addFirst(msg);
        while (log.size() > 200) log.removeLast();
    }

    private static String fmt(double v) { return String.format(Locale.US, "%.2f", v); }

    // ---------------------------------------------------------------- snapshot

    public synchronized MissionSnapshot snapshot() {
        MissionSnapshot m = new MissionSnapshot();
        m.startCapital = startCapital; m.balance = broker.balance; m.equity = broker.equity(lastPrice);
        m.peak = Math.max(risk.peakEquity, m.equity);
        m.drawdownPct = m.peak > 0 ? Math.max(0, (m.peak - m.equity) / m.peak * 100) : 0;
        m.dayPnl = risk.dayStartEquity > 0 ? m.equity - risk.dayStartEquity : 0;
        m.killed = risk.killed; m.dayBlocked = risk.dayBlocked; m.blockReason = risk.blockReason; m.bootstrapped = bootstrapped;
        m.limits = limits.copy(); m.caps = caps.copy();
        m.open = new ArrayList<Position>(broker.open);
        int from = Math.max(0, broker.closed.size() - 40);
        for (int i = broker.closed.size() - 1; i >= from; i--) m.recent.add(broker.closed.get(i));
        for (Map.Entry<String, StrategyGate.Entry> e : gate.entries.entrySet()) {
            StrategyGate.Entry en = e.getValue();
            MissionSnapshot.GateRow g = new MissionSnapshot.GateRow();
            String[] k = e.getKey().split("\\|");
            g.market = k[0]; g.strategy = k.length > 1 ? k[1] : ""; g.state = en.state.name(); g.reason = en.reason;
            if (en.report != null) { g.n = en.report.n; g.mean = en.report.mean; g.tstat = en.report.tstat; g.zNeed = en.report.zNeed; g.baseMean = en.report.baseMean; g.winRate = en.report.winRate; }
            Stats ls = Stats.of(en.live);
            g.liveN = ls.n; g.liveMean = ls.mean;
            m.gates.add(g);
            switch (en.state) {
                case PROVEN: m.provenCount++; break;
                case PAPER: m.paperCount++; break;
                case DEMOTED: m.demotedCount++; break;
                default: m.rejectedCount++;
            }
        }
        m.log = new ArrayList<String>(log.subList(0, Math.min(60, log.size())));
        int jf = Math.max(0, journal.entries.size() - 40);
        for (int i = journal.entries.size() - 1; i >= jf; i--) m.decisions.add(journal.entries.get(i));
        m.calibration = journal.calibration();
        m.brier = journal.brier(); m.resolvedTrades = journal.resolvedTrades();
        double[] sk = journal.skippedSummary();
        m.skippedResolved = (int) sk[0]; m.avgSkippedR = sk[1];
        int n = broker.curve.size(), step = Math.max(1, n / 200);
        List<Double> cv = new ArrayList<Double>();
        for (int i = 0; i < n; i += step) cv.add(broker.curve.get(i)[1]);
        if (n > 0 && (n - 1) % step != 0) cv.add(broker.curve.get(n - 1)[1]);
        m.curve = new double[cv.size()];
        for (int i = 0; i < cv.size(); i++) m.curve[i] = cv.get(i);
        m.lastPrice = new HashMap<String, Double>(lastPrice);
        return m;
    }

    // ---------------------------------------------------------------- persistence

    public synchronized void save(File f) throws IOException {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("v", 1); m.put("start", startCapital); m.put("balance", broker.balance); m.put("nextId", broker.nextId);
        List<Object> open = new ArrayList<Object>();
        for (Position p : broker.open) open.add(posMap(p));
        m.put("open", open);
        List<Object> cl = new ArrayList<Object>();
        for (int i = Math.max(0, broker.closed.size() - 200); i < broker.closed.size(); i++) cl.add(closedMap(broker.closed.get(i)));
        m.put("closed", cl);
        List<Object> cv = new ArrayList<Object>();
        for (int i = Math.max(0, broker.curve.size() - 800); i < broker.curve.size(); i++) {
            List<Object> pt = new ArrayList<Object>(); pt.add(broker.curve.get(i)[0]); pt.add(broker.curve.get(i)[1]); cv.add(pt);
        }
        m.put("curve", cv);
        Map<String, Object> r = new LinkedHashMap<String, Object>();
        r.put("peak", risk.peakEquity); r.put("dayStart", risk.dayStartEquity); r.put("day", risk.day); r.put("trades", risk.tradesToday);
        r.put("consec", risk.consecLosses); r.put("killed", risk.killed); r.put("blocked", risk.dayBlocked); r.put("why", risk.blockReason);
        m.put("risk", r);
        Map<String, Object> l = new LinkedHashMap<String, Object>();
        l.put("risk", limits.riskPerTradePct); l.put("daily", limits.dailyLossPct); l.put("total", limits.maxTotalRiskPct);
        l.put("open", limits.maxOpen); l.put("perDay", limits.maxTradesPerDay); l.put("consec", limits.maxConsecLosses);
        m.put("limits", l);
        m.put("gate", gate.toMap());
        m.put("journal", journal.toList());
        Map<String, Object> lp = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Long> e : lastProcessed.entrySet()) lp.put(e.getKey(), e.getValue());
        m.put("lastProcessed", lp);
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try { out.write(Json.write(m).getBytes(Charset.forName("UTF-8"))); } finally { out.close(); }
        if (!tmp.renameTo(f)) {
            if (f.exists() && !f.delete()) throw new IOException("cannot replace " + f);
            if (!tmp.renameTo(f)) throw new IOException("cannot write " + f);
        }
    }

    /** Restore saved state. Returns false when the file is missing or unreadable. */
    public synchronized boolean restore(File f) {
        if (!f.exists()) return false;
        try {
            byte[] b = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try { int off = 0; while (off < b.length) { int k = in.read(b, off, b.length - off); if (k < 0) break; off += k; } } finally { in.close(); }
            Map<String, Object> m = Json.obj(Json.parse(new String(b, Charset.forName("UTF-8"))));
            broker.balance = Json.num(m.get("balance"), startCapital);
            broker.nextId = Json.integer(m.get("nextId"), 1);
            broker.open.clear(); broker.closed.clear(); broker.curve.clear();
            for (Object o : Json.arr(m.get("open"))) broker.open.add(posFrom(Json.obj(o)));
            for (Object o : Json.arr(m.get("closed"))) broker.closed.add(closedFrom(Json.obj(o)));
            for (Object o : Json.arr(m.get("curve"))) { List<Object> pt = Json.arr(o); if (pt.size() == 2) broker.curve.add(new double[]{Json.num(pt.get(0), 0), Json.num(pt.get(1), 0)}); }
            Map<String, Object> r = Json.obj(m.get("risk"));
            risk.peakEquity = Json.num(r.get("peak"), 0); risk.dayStartEquity = Json.num(r.get("dayStart"), 0); risk.day = Json.lng(r.get("day"), -1);
            risk.tradesToday = Json.integer(r.get("trades"), 0); risk.consecLosses = Json.integer(r.get("consec"), 0);
            risk.killed = Json.bool(r.get("killed"), false); risk.dayBlocked = Json.bool(r.get("blocked"), false); risk.blockReason = Json.str(r.get("why"), "");
            Map<String, Object> l = Json.obj(m.get("limits"));
            Limits lim = new Limits();
            lim.riskPerTradePct = Json.num(l.get("risk"), lim.riskPerTradePct); lim.dailyLossPct = Json.num(l.get("daily"), lim.dailyLossPct);
            lim.maxTotalRiskPct = Json.num(l.get("total"), lim.maxTotalRiskPct); lim.maxOpen = Json.integer(l.get("open"), lim.maxOpen);
            lim.maxTradesPerDay = Json.integer(l.get("perDay"), lim.maxTradesPerDay); lim.maxConsecLosses = Json.integer(l.get("consec"), lim.maxConsecLosses);
            limits = lim.clamp(caps);
            gate.load(Json.obj(m.get("gate")));
            journal.load(Json.arr(m.get("journal")));
            lastProcessed.clear();
            for (Map.Entry<String, Object> e : Json.obj(m.get("lastProcessed")).entrySet()) lastProcessed.put(e.getKey(), Json.lng(e.getValue(), 0));
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    public synchronized boolean hasLearned() {
        for (StrategyGate.Entry e : gate.entries.values()) if (e.report != null) return true;
        return false;
    }

    private static Map<String, Object> posMap(Position p) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", p.id); m.put("mk", p.market); m.put("st", p.strategy); m.put("side", p.side); m.put("u", p.units); m.put("e", p.entry);
        m.put("sl", p.sl); m.put("tp", p.tp); m.put("sd", p.stopDist); m.put("ra", p.riskAmt); m.put("tr", p.tpR); m.put("at", p.atrAtEntry);
        m.put("p", p.prob); m.put("ld", p.ladder); m.put("t", p.openT); m.put("h", p.held);
        return m;
    }

    private static Position posFrom(Map<String, Object> m) {
        Position p = new Position();
        p.id = Json.integer(m.get("id"), 0); p.market = Json.str(m.get("mk"), ""); p.strategy = Json.str(m.get("st"), ""); p.side = Json.integer(m.get("side"), 1);
        p.units = Json.num(m.get("u"), 0); p.entry = Json.num(m.get("e"), 0); p.sl = Json.num(m.get("sl"), 0); p.tp = Json.num(m.get("tp"), 0);
        p.stopDist = Json.num(m.get("sd"), 0); p.riskAmt = Json.num(m.get("ra"), 0); p.tpR = Json.num(m.get("tr"), 1.5); p.atrAtEntry = Json.num(m.get("at"), 0);
        p.prob = Json.num(m.get("p"), 0.5); p.ladder = Json.num(m.get("ld"), 1); p.openT = Json.lng(m.get("t"), 0); p.held = Json.integer(m.get("h"), 0);
        return p;
    }

    private static Map<String, Object> closedMap(ClosedTrade c) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", c.id); m.put("mk", c.market); m.put("st", c.strategy); m.put("side", c.side); m.put("u", c.units); m.put("e", c.entry); m.put("x", c.exit);
        m.put("pnl", c.pnl); m.put("r", c.r); m.put("why", c.reason); m.put("ot", c.openT); m.put("ct", c.closeT); m.put("ra", c.riskAmt); m.put("p", c.prob);
        return m;
    }

    private static ClosedTrade closedFrom(Map<String, Object> m) {
        ClosedTrade c = new ClosedTrade();
        c.id = Json.integer(m.get("id"), 0); c.market = Json.str(m.get("mk"), ""); c.strategy = Json.str(m.get("st"), ""); c.side = Json.integer(m.get("side"), 1);
        c.units = Json.num(m.get("u"), 0); c.entry = Json.num(m.get("e"), 0); c.exit = Json.num(m.get("x"), 0); c.pnl = Json.num(m.get("pnl"), 0);
        c.r = Json.num(m.get("r"), 0); c.reason = Json.str(m.get("why"), ""); c.openT = Json.lng(m.get("ot"), 0); c.closeT = Json.lng(m.get("ct"), 0);
        c.riskAmt = Json.num(m.get("ra"), 0); c.prob = Json.num(m.get("p"), 0.5);
        return c;
    }
}
