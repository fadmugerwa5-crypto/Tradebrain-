package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only copy of everything the UI needs. Safe to hand to another thread. */
public final class MissionSnapshot {
    public static final class GateRow {
        public String market, strategy, state, reason;
        public int n, liveN;
        public double mean, tstat, zNeed, baseMean, liveMean, winRate;
    }

    public double startCapital, balance, equity, dayPnl, drawdownPct, peak, brier, avgSkippedR;
    public boolean killed, dayBlocked, bootstrapped;
    public int resolvedTrades, skippedResolved;
    public String blockReason = "";
    public Limits limits = new Limits();
    public Caps caps = new Caps();
    public List<Position> open = new ArrayList<Position>();
    public List<ClosedTrade> recent = new ArrayList<ClosedTrade>();
    public List<GateRow> gates = new ArrayList<GateRow>();
    public List<String> log = new ArrayList<String>();
    public List<Journal.Entry> decisions = new ArrayList<Journal.Entry>();
    public List<double[]> calibration = new ArrayList<double[]>();
    public double[] curve = new double[0];
    public Map<String, Double> lastPrice;
    public int provenCount, paperCount, rejectedCount, demotedCount;
}
