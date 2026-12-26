package com.tradebrain.autonomous.engine;

/** The limits the AI chooses for itself. Enforced by code, not by the AI. */
public final class Limits {
    public double riskPerTradePct = 0.5, dailyLossPct = 1.5, maxTotalRiskPct = 2.0;
    public int maxOpen = 3, maxTradesPerDay = 8, maxConsecLosses = 3;

    public Limits copy() {
        Limits l = new Limits();
        l.riskPerTradePct = riskPerTradePct; l.dailyLossPct = dailyLossPct; l.maxTotalRiskPct = maxTotalRiskPct;
        l.maxOpen = maxOpen; l.maxTradesPerDay = maxTradesPerDay; l.maxConsecLosses = maxConsecLosses;
        return l;
    }

    public Limits clamp(Caps c) {
        Limits l = copy();
        l.riskPerTradePct = Math.max(0.05, Math.min(c.perTradePct, l.riskPerTradePct));
        l.dailyLossPct = Math.max(0.2, Math.min(c.dailyLossPct, l.dailyLossPct));
        l.maxTotalRiskPct = Math.max(l.riskPerTradePct, Math.min(c.maxTotalRiskPct, l.maxTotalRiskPct));
        l.maxOpen = Math.max(1, Math.min(c.maxOpen, l.maxOpen));
        l.maxTradesPerDay = Math.max(1, Math.min(50, l.maxTradesPerDay));
        l.maxConsecLosses = Math.max(1, Math.min(10, l.maxConsecLosses));
        return l;
    }

    /** Tightening is always allowed. Loosening is only allowed when sessionStart is true. */
    public static Limits merge(Limits current, Limits proposed, boolean sessionStart) {
        if (sessionStart) return proposed.copy();
        Limits r = new Limits();
        r.riskPerTradePct = Math.min(current.riskPerTradePct, proposed.riskPerTradePct);
        r.dailyLossPct = Math.min(current.dailyLossPct, proposed.dailyLossPct);
        r.maxTotalRiskPct = Math.min(current.maxTotalRiskPct, proposed.maxTotalRiskPct);
        r.maxOpen = Math.min(current.maxOpen, proposed.maxOpen);
        r.maxTradesPerDay = Math.min(current.maxTradesPerDay, proposed.maxTradesPerDay);
        r.maxConsecLosses = Math.min(current.maxConsecLosses, proposed.maxConsecLosses);
        return r;
    }
}
