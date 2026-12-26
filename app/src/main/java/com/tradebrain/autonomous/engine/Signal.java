package com.tradebrain.autonomous.engine;

public final class Signal {
    public final String strategy;
    public final int side;        // +1 buy, -1 sell
    public final double stopDist; // price distance from entry to stop
    public final double tpR;      // target as a multiple of the stop distance

    public Signal(String strategy, int side, double stopDist, double tpR) {
        this.strategy = strategy; this.side = side; this.stopDist = stopDist; this.tpR = tpR;
    }
}
