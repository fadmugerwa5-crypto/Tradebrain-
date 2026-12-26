package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The honesty layer. A strategy only gets to trade if its edge survives costs, out-of-sample windows,
 *  a luck test (bootstrap), a multiple-testing penalty and a random-entry baseline. */
public final class Validator {
    public static final int MIN_TRADES = 40;

    private Validator() {}

    /** Expected best t-stat among m pure-noise candidates, ~sqrt(2 ln m). */
    public static double zNeeded(int candidates) { return Math.sqrt(2 * Math.log(Math.max(candidates, 2))); }

    /** Statistics-only judgement of a list of trade results (R multiples). Used by tests and by validate(). */
    public static Report judgeStats(List<Double> rs, int candidates, long seed) {
        Report r = new Report();
        Stats st = Stats.of(rs);
        r.n = st.n; r.mean = st.mean; r.winRate = st.winRate; r.tstat = st.tstat;
        r.profitFactor = st.profitFactor; r.maxDdR = st.maxDdR; r.zNeed = zNeeded(candidates);
        if (st.n < MIN_TRADES) { r.reason = "only " + st.n + " trades (need " + MIN_TRADES + ")"; return r; }
        if (st.mean <= 0) { r.reason = "loses money after costs (" + fmt(st.mean) + "R per trade)"; return r; }
        if (st.tstat < r.zNeed) { r.reason = "edge not strong enough: t=" + fmt(st.tstat) + ", needs " + fmt(r.zNeed); return r; }
        int k = 3, per = st.n / k, positive = 0;
        r.windowMeans = new double[k];
        for (int w = 0; w < k; w++) {
            int a = w * per, b = (w == k - 1) ? st.n : a + per;
            double m = 0;
            for (int i = a; i < b; i++) m += rs.get(i);
            m /= (b - a);
            r.windowMeans[w] = m;
            if (m > 0) positive++;
        }
        if (positive < 2 || r.windowMeans[k - 1] < -0.1) { r.reason = "not consistent across time windows"; return r; }
        r.pBoot = bootstrap(rs, seed);
        if (r.pBoot > 0.05) { r.reason = "could be luck (bootstrap p=" + fmt(r.pBoot) + ")"; return r; }
        r.passed = true;
        r.reason = "passed statistics";
        return r;
    }

    public static Report validate(String market, Strategy st, Series s, CostModel cm, int candidates, long seed) {
        List<Trade> trades = Backtester.run(market, s, st, cm);
        List<Double> rs = new ArrayList<Double>();
        double stopAtr = 0, tpR = 0;
        for (Trade t : trades) { rs.add(t.r); stopAtr += t.stopAtr; tpR += t.tpR; }
        Report r = judgeStats(rs, candidates, seed);
        r.market = market; r.strategy = st.name();
        if (!trades.isEmpty()) { stopAtr /= trades.size(); tpR /= trades.size(); r.avgTpR = tpR; }
        if (r.passed) {
            double[] b = baseline(market, s, cm, trades.size(), stopAtr, tpR, 60, seed + 17);
            r.baseMean = b[0]; r.baseSd = b[1];
            if (r.mean <= r.baseMean + 2 * r.baseSd) {
                r.passed = false;
                r.reason = "does not clearly beat random entries (" + fmt(r.mean) + "R vs " + fmt(r.baseMean) + "R)";
            } else r.reason = "validated: beats costs, windows, luck test and random baseline";
        }
        return r;
    }

    /** Probability that resampling the trades gives a non-positive average. Small = unlikely to be luck. */
    public static double bootstrap(List<Double> rs, long seed) {
        Random rnd = new Random(seed);
        int n = rs.size(), bad = 0, runs = 1000;
        double[] a = new double[n];
        for (int i = 0; i < n; i++) a[i] = rs.get(i);
        for (int k = 0; k < runs; k++) {
            double sum = 0;
            for (int i = 0; i < n; i++) sum += a[rnd.nextInt(n)];
            if (sum <= 0) bad++;
        }
        return bad / (double) runs;
    }

    /** Same exits and costs as the strategy, but random entries. Returns {mean of run means, sd of run means}. */
    public static double[] baseline(String market, Series s, CostModel cm, int targetTrades, double stopAtr, double tpR, int runs, long seed) {
        double[] means = new double[runs];
        int usable = Math.max(1, s.n - Backtester.WARMUP);
        double prob = Math.min(0.2, Math.max(0.002, 2.0 * targetTrades / usable));
        int done = 0;
        for (int k = 0; k < runs; k++) {
            RandomStrategy rs = new RandomStrategy(new Random(seed + k), prob, stopAtr, tpR);
            List<Trade> tr = Backtester.run(market, s, rs, cm);
            if (tr.isEmpty()) continue;
            double m = 0;
            for (Trade t : tr) m += t.r;
            means[done++] = m / tr.size();
        }
        if (done == 0) return new double[]{0, 0};
        double mean = 0;
        for (int i = 0; i < done; i++) mean += means[i];
        mean /= done;
        double v = 0;
        for (int i = 0; i < done; i++) v += (means[i] - mean) * (means[i] - mean);
        return new double[]{mean, done > 1 ? Math.sqrt(v / (done - 1)) : 0};
    }

    static final class RandomStrategy implements Strategy {
        final Random rnd; final double p, stopAtr, tpR;
        RandomStrategy(Random rnd, double p, double stopAtr, double tpR) { this.rnd = rnd; this.p = p; this.stopAtr = stopAtr; this.tpR = tpR; }
        public String name() { return "random"; }
        public Signal check(Series s, int i) {
            if (rnd.nextDouble() > p) return null;
            return new Signal("random", rnd.nextBoolean() ? 1 : -1, Math.max(0.3, stopAtr) * s.atr[i], tpR);
        }
    }

    static String fmt(double v) { return String.format(java.util.Locale.US, "%.2f", v); }
}
