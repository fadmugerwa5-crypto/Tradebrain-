package com.tradebrain.autonomous.engine;

/** Rule-based fallback for choosing limits from the account's situation. The AI can improve on it, never exceed Caps. */
public final class LimitAdvisor {
    private LimitAdvisor() {}

    public static final class Context {
        public double balance, equity, peak, volRatio = 1, recentExpectancy;
        public int recentTrades;
        public double drawdownPct() { return peak > 0 ? Math.max(0, (peak - equity) / peak * 100) : 0; }
    }

    public interface Proposer {
        /** Return a proposal or null when unavailable. */
        Limits propose(Context c, Limits baseline, Caps caps);
    }

    public static Limits baseline(Context c, Caps caps) {
        double risk = 0.5;
        if (c.recentTrades >= 20 && c.recentExpectancy > 0.15) risk = 0.75;
        double dd = c.drawdownPct();
        if (dd >= 5) risk = 0.25; else if (dd >= 3) risk = Math.min(risk, 0.35);
        if (c.volRatio > 1.5) risk *= 0.6;
        Limits l = new Limits();
        l.riskPerTradePct = risk;
        l.dailyLossPct = Math.max(1.0, risk * 3);
        l.maxTotalRiskPct = risk * 4;
        l.maxOpen = c.balance < 500 ? 3 : 5;
        l.maxTradesPerDay = 8;
        l.maxConsecLosses = 3;
        return l.clamp(caps);
    }
}
