package com.tradebrain.autonomous.engine;

/** Trading costs expressed as fractions of ATR so one model works for every market. */
public final class CostModel {
    public final double spreadAtr; // full spread
    public final double slipAtr;   // adverse slippage on entries and stop exits

    public CostModel(double spreadAtr, double slipAtr) { this.spreadAtr = spreadAtr; this.slipAtr = slipAtr; }

    public static CostModel standard() { return new CostModel(0.10, 0.03); }

    public double fillEntry(int side, double ref, double atr) { return ref + side * (spreadAtr / 2 + slipAtr) * atr; }

    public double fillExit(int side, double level, double atr, boolean stop) {
        return level - side * (spreadAtr / 2 + (stop ? slipAtr : 0)) * atr;
    }

    /** Approximate round-trip cost in R for a trade with this stop distance. */
    public double costR(double atr, double stopDist) { return (spreadAtr + 1.5 * slipAtr) * atr / stopDist; }
}
