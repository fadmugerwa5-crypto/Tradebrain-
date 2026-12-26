package com.tradebrain.autonomous.engine;

public interface Strategy {
    String name();

    /** Evaluate the candle that just closed (index i). Return null for no trade. Must not look past i. */
    Signal check(Series s, int i);
}
