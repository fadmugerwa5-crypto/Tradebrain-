package com.tradebrain.autonomous.engine;

public final class Trade {
    public String market, strategy, reason;
    public int side, entryIdx, exitIdx;
    public double entry, exit, stopDist, stopAtr, tpR, r;
}
