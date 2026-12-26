package com.tradebrain.autonomous.engine;

public final class Position {
    public int id, side, held;
    public String market, strategy;
    public double units, entry, sl, tp, stopDist, riskAmt, tpR, atrAtEntry, prob, ladder;
    public long openT;
}
