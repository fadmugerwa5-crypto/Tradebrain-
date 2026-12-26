package com.tradebrain.autonomous.engine;

/** The outer safety envelope. The AI may choose anything inside it and nothing outside it. */
public final class Caps {
    public double perTradePct = 2.0, dailyLossPct = 5.0, maxDrawdownPct = 15.0, maxTotalRiskPct = 8.0;
    public int maxOpen = 6;

    public Caps copy() {
        Caps c = new Caps();
        c.perTradePct = perTradePct; c.dailyLossPct = dailyLossPct; c.maxDrawdownPct = maxDrawdownPct;
        c.maxTotalRiskPct = maxTotalRiskPct; c.maxOpen = maxOpen;
        return c;
    }
}
