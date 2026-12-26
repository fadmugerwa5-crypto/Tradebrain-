package com.tradebrain.autonomous.engine;

public final class ClosedTrade {
    public int id, side;
    public String market, strategy, reason;
    public double units, entry, exit, pnl, r, riskAmt, prob;
    public long openT, closeT;
}
