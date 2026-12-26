package com.tradebrain.autonomous.engine;

public final class Candle {
    public final long t; // epoch seconds (candle open time)
    public final double o, h, l, c;

    public Candle(long t, double o, double h, double l, double c) {
        this.t = t; this.o = o; this.h = h; this.l = l; this.c = c;
    }
}
