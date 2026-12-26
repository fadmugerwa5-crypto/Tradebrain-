import com.tradebrain.autonomous.engine.*;

import java.io.File;
import java.util.*;

/** Engine self-test. Runs with plain Java, no phone needed. Exit code 1 means something is wrong. */
public final class Selftest {
    static int fails = 0, checks = 0;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL: " + what); } else System.out.println("ok:   " + what);
    }

    static final long T0 = 1699920000L; // a UTC midnight

    /** Random walk candles with optional momentum (autocorrelation) so we can test a real edge vs pure noise. */
    static List<Candle> synth(long seed, int n, int tf, double drift, double vol, double momentum) {
        Random r = new Random(seed);
        List<Candle> out = new ArrayList<Candle>();
        double p = 100, prevRet = 0;
        for (int i = 0; i < n; i++) {
            double ret = drift + momentum * prevRet + vol * r.nextGaussian();
            prevRet = ret;
            double o = p, c = p * Math.exp(ret);
            double h = Math.max(o, c) * (1 + Math.abs(r.nextGaussian()) * vol * 0.4);
            double l = Math.min(o, c) * (1 - Math.abs(r.nextGaussian()) * vol * 0.4);
            out.add(new Candle(T0 + (long) i * tf, o, h, l, c));
            p = c;
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        // ---- JSON
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("a", 1); m.put("b", "x\"y\n"); m.put("c", Arrays.asList(1.5, true, null));
        Map<String, Object> back = Json.obj(Json.parse(Json.write(m)));
        check(Json.num(back.get("a"), 0) == 1 && "x\"y\n".equals(back.get("b")) && Json.arr(back.get("c")).size() == 3, "json round trip");

        // ---- indicators
        List<Candle> flat = new ArrayList<Candle>();
        for (int i = 0; i < 300; i++) flat.add(new Candle(T0 + i * 900L, 100, 101, 99, 100));
        Series fs = Series.of(flat);
        check(Math.abs(fs.ema20[299] - 100) < 1e-9 && fs.atr[299] > 1.9 && fs.atr[299] < 2.1, "ema of constant and atr of 2-wide candles");
        List<Candle> syn = synth(1, 3000, 900, 0, 0.002, 0);
        Series ss = Series.of(syn);
        boolean bounds = true;
        for (int i = 100; i < ss.n; i++) if (ss.rsi[i] < 0 || ss.rsi[i] > 100 || ss.adx[i] < 0 || ss.adx[i] > 100) bounds = false;
        check(bounds, "rsi and adx stay within 0..100");

        // ---- cost model
        CostModel cm = CostModel.standard();
        check(cm.fillEntry(1, 100, 1) > 100 && cm.fillEntry(-1, 100, 1) < 100, "entry fills are worse than the quote on both sides");
        check(cm.fillExit(1, 100, 1, true) < cm.fillExit(1, 100, 1, false), "stop exits are worse than target exits");

        // ---- backtester: stop and target both inside one candle must count as a stop
        List<Candle> bt = new ArrayList<Candle>();
        for (int i = 0; i < 260; i++) bt.add(new Candle(T0 + i * 900L, 100, 100.5, 99.5, 100));
        bt.add(new Candle(T0 + 260 * 900L, 100, 100.5, 99.5, 100));
        bt.add(new Candle(T0 + 261 * 900L, 100, 110, 90, 100)); // entry candle swings through both levels
        Series bs = Series.of(bt);
        Trade tr = Backtester.simulate("X", bs, 260, new Signal("t", 1, 1.0, 2.0), cm);
        check(tr != null && "SL".equals(tr.reason) && tr.r < -1.0, "both levels in one candle -> stop first, loss > 1R after costs");

        // ---- statistics gate
        Random rr = new Random(5);
        List<Double> noise = new ArrayList<Double>(), edge = new ArrayList<Double>(), few = new ArrayList<Double>();
        for (int i = 0; i < 200; i++) { noise.add(rr.nextBoolean() ? 1.5 : -1.0); edge.add(rr.nextDouble() < 0.6 ? 1.5 : -1.0); }
        for (int i = 0; i < 15; i++) few.add(1.0);
        check(!Validator.judgeStats(noise, 54, 1).passed, "coin-flip trades do not pass");
        check(Validator.judgeStats(edge, 54, 1).passed, "a real 60% edge over 200 trades passes");
        check(!Validator.judgeStats(few, 54, 1).passed, "15 trades is too few to trust");

        // ---- the important one: pure noise must NOT produce validated strategies
        int noisePasses = 0, noiseTests = 0;
        for (int seed = 1; seed <= 6; seed++) {
            Series s = Series.of(synth(100 + seed, 8000, 900, 0, 0.0015, 0));
            for (Strategy st : Strategies.all()) {
                Report r = Validator.validate("NOISE" + seed, st, s, cm, 54, seed);
                noiseTests++;
                if (r.passed) noisePasses++;
            }
        }
        System.out.println("      noise markets: " + noisePasses + " of " + noiseTests + " strategy tests passed validation");
        check(noisePasses == 0, "random-walk data produces no validated strategy");

        // ---- risk engine
        Caps caps = new Caps();
        Map<String, MarketSpec> specs = MarketSpec.defaults();
        Limits wild = new Limits();
        wild.riskPerTradePct = 10; wild.dailyLossPct = 50; wild.maxTotalRiskPct = 99; wild.maxOpen = 40;
        Limits cl = wild.clamp(caps);
        check(cl.riskPerTradePct <= 2.0 && cl.dailyLossPct <= 5.0 && cl.maxTotalRiskPct <= 8.0 && cl.maxOpen <= 6, "AI limits are clamped to the outer caps");
        Limits cur = new Limits(); cur.riskPerTradePct = 0.5;
        Limits ask = cur.copy(); ask.riskPerTradePct = 1.5;
        check(Limits.merge(cur, ask, false).riskPerTradePct == 0.5, "loosening mid-session is refused");
        check(Limits.merge(cur, ask, true).riskPerTradePct == 1.5, "loosening is allowed at session start");
        ask.riskPerTradePct = 0.2;
        check(Limits.merge(cur, ask, false).riskPerTradePct == 0.2, "tightening is allowed any time");

        RiskEngine re = new RiskEngine();
        re.tick(1000, T0, cur, caps);
        RiskEngine.Proposal pr = new RiskEngine.Proposal();
        pr.market = "EURUSD"; pr.strategy = "x"; pr.side = 1; pr.stopDist = 0.0010; pr.ladder = 1;
        RiskEngine.Decision d = re.approve(pr, 1000, new ArrayList<Position>(), cur, caps, specs);
        check(d.ok && Math.abs(d.riskAmt - 5.0) < 0.6, "sizes a 0.5% risk on a $1000 account to about $5");
        check(d.ok && d.units % 1000 == 0, "size respects the contract step");
        RiskEngine.Decision tiny = re.approve(pr, 100, new ArrayList<Position>(), cur, caps, specs);
        check(!tiny.ok && tiny.reason.contains("smallest size"), "small account skips a trade when the minimum size is too big");
        pr.stopDist = 0.01;
        Limits lo = cur.copy(); lo.riskPerTradePct = 0.05;
        RiskEngine.Decision nodeal = re.approve(pr, 1000, new ArrayList<Position>(), lo, caps, specs);
        check(!nodeal.ok, "refuses when minimum size would exceed the risk limit");
        pr.stopDist = 0.0010;

        PaperBroker pb = new PaperBroker(1000, cm);
        Position pos = pb.openPosition("GBPUSD", "x", 1, 1000, 1.25, 0.001, 1.5, 0.0005, 0.5, 1, T0);
        List<Position> open = new ArrayList<Position>(); open.add(pos);
        RiskEngine.Decision corr = re.approve(pr, 1000, open, cur, caps, specs);
        check(!corr.ok && corr.reason.contains("correlated"), "EURUSD buy is blocked while GBPUSD buy is open (same USD exposure)");
        pr.market = "USDJPY"; pr.side = -1;
        check(!re.approve(pr, 1000, open, cur, caps, specs).ok, "USDJPY sell counts as the same USD exposure");
        pr.market = "BTCUSD"; pr.side = 1; pr.stopDist = 100;
        check(re.approve(pr, 1000, open, cur, caps, specs).ok, "an unrelated market is allowed");

        RiskEngine re2 = new RiskEngine();
        re2.tick(1000, T0, cur, caps);
        re2.tick(1000 * (1 - 0.0151), T0 + 3600, cur, caps);
        check(re2.dayBlocked, "daily loss limit (1.5% here) blocks new trades");
        re2.tick(1000, T0 + 86400, cur, caps);
        check(!re2.dayBlocked, "block lifts on the next UTC day");
        re2.tick(840, T0 + 90000, cur, caps);
        check(re2.killed, "kill switch triggers at 15% drawdown");

        RiskEngine re3 = new RiskEngine();
        re3.tick(1000, T0, cur, caps);
        for (int i = 0; i < 3; i++) re3.onClosed(-5);
        pr.market = "EURUSD"; pr.side = 1; pr.stopDist = 0.001;
        check(!re3.approve(pr, 1000, new ArrayList<Position>(), cur, caps, specs).ok, "pauses after 3 losses in a row");

        // ---- strategy gate ladder
        StrategyGate g = new StrategyGate();
        Report ok = new Report(); ok.market = "M"; ok.strategy = "s"; ok.passed = true; ok.reason = "ok";
        g.apply(ok);
        check(g.canTrade("M", "s") && g.ladder("M", "s") == 0.25, "a validated strategy starts at quarter risk");
        for (int i = 0; i < 30; i++) g.recordTrade("M", "s", i % 3 == 0 ? -1 : 1.0);
        check(g.ladder("M", "s") == 1.0, "30 profitable paper trades promote it to full size");
        for (int i = 0; i < 20; i++) g.recordTrade("M", "s", -1);
        check(!g.canTrade("M", "s"), "20 bad live trades demote it");

        // ---- end to end on synthetic data, including persistence
        Map<String, List<Candle>> hist = new LinkedHashMap<String, List<Candle>>();
        Map<String, List<Candle>> live = new LinkedHashMap<String, List<Candle>>();
        String[] ms = {"EURUSD", "XAUUSD", "BTCUSD"};
        for (int k = 0; k < ms.length; k++) {
            List<Candle> all = synth(40 + k, 9000, 900, 0.00002, 0.0016, 0.12);
            hist.put(ms[k], new ArrayList<Candle>(all.subList(0, 7000)));
            live.put(ms[k], new ArrayList<Candle>(all.subList(7000, 9000)));
        }
        Mission mi = new Mission(1000, new Caps(), specs);
        mi.bootstrap(hist, null);
        MissionSnapshot s0 = mi.snapshot();
        System.out.println("      gates after learning: proven=" + s0.provenCount + " paper=" + s0.paperCount + " rejected=" + s0.rejectedCount + " demoted=" + s0.demotedCount);
        // force at least one tradable pair so the trading path is exercised even if validation (rightly) rejected everything
        for (String mk : ms) for (Strategy st : Strategies.all()) {
            if (!mi.gate.canTrade(mk, st.name())) { Report r = new Report(); r.market = mk; r.strategy = st.name(); r.passed = true; r.n = 60; r.winRate = 0.5; r.reason = "forced for test"; mi.gate.apply(r); }
        }
        double worstDay = 0; long maxOpenSeen = 0; boolean riskOk = true;
        int chunk = 20;
        for (int off = 0; off < 2000; off += chunk) {
            for (String mk : ms) mi.onCandles(mk, live.get(mk).subList(off, off + chunk));
            MissionSnapshot sn = mi.snapshot();
            maxOpenSeen = Math.max(maxOpenSeen, sn.open.size());
            for (Position p : sn.open) if (p.riskAmt > sn.equity * 0.02 * 1.0001) riskOk = false;
            if (sn.equity <= 0) riskOk = false;
        }
        MissionSnapshot sn = mi.snapshot();
        System.out.println("      end-to-end: equity $" + String.format("%.2f", sn.equity) + ", closed trades " + sn.recent.size() + ", open " + sn.open.size() + ", limits risk " + sn.limits.riskPerTradePct + "%");
        check(riskOk, "no position ever risked more than the 2% outer cap, equity stayed positive");
        check(maxOpenSeen <= 6, "never more than the outer cap of open trades");
        check(sn.limits.riskPerTradePct <= 2.0, "live limits stay inside the caps");
        check(!sn.log.isEmpty(), "events were logged");

        File f = File.createTempFile("tbtest", ".json");
        mi.save(f);
        Mission m2 = new Mission(1000, new Caps(), specs);
        check(m2.restore(f), "saved state loads back");
        MissionSnapshot s2 = m2.snapshot();
        check(Math.abs(s2.balance - sn.balance) < 1e-6 && s2.open.size() == sn.open.size() && s2.gates.size() == sn.gates.size(), "balance, positions and gate states survive a restart");
        f.delete();

        // ---- limit advisor
        LimitAdvisor.Context c = new LimitAdvisor.Context();
        c.balance = 100; c.equity = 100; c.peak = 100;
        Limits small = LimitAdvisor.baseline(c, caps);
        c.balance = 5000; c.equity = 4500; c.peak = 5000; c.volRatio = 2;
        Limits big = LimitAdvisor.baseline(c, caps);
        check(small.maxOpen == 3 && big.maxOpen == 5, "limits scale with account size");
        check(big.riskPerTradePct < small.riskPerTradePct, "drawdown and high volatility lower the risk");

        System.out.println();
        System.out.println(checks + " checks, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
