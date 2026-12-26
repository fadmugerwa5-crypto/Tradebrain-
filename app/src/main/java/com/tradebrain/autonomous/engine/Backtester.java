package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.List;

/** Candle-by-candle simulation with costs. Signals fill at the NEXT candle's open; if stop and target
 *  are both touched inside one candle the stop is assumed to have hit first (worst case). */
public final class Backtester {
    public static final int MAX_HOLD = 96;
    public static final int WARMUP = 250;

    private Backtester() {}

    /** Simulate one trade from a signal on candle sigIdx. Returns null if it has not finished yet. */
    public static Trade simulate(String market, Series s, int sigIdx, Signal sg, CostModel cm) {
        int e = sigIdx + 1;
        if (e >= s.n) return null;
        double ref = s.o[e], a = s.atr[sigIdx];
        double sl = ref - sg.side * sg.stopDist, tp = ref + sg.side * sg.stopDist * sg.tpR;
        double entry = cm.fillEntry(sg.side, ref, a);
        int last = Math.min(s.n - 1, e + MAX_HOLD);
        for (int j = e; j <= last; j++) {
            boolean hitSl = sg.side > 0 ? s.l[j] <= sl : s.h[j] >= sl;
            boolean hitTp = sg.side > 0 ? s.h[j] >= tp : s.l[j] <= tp;
            double exit = Double.NaN;
            String why = null;
            if (hitSl) {
                double lvl = (j > e) ? (sg.side > 0 ? Math.min(sl, s.o[j]) : Math.max(sl, s.o[j])) : sl;
                exit = cm.fillExit(sg.side, lvl, a, true); why = "SL";
            } else if (hitTp) {
                exit = cm.fillExit(sg.side, tp, a, false); why = "TP";
            } else if (j == e + MAX_HOLD) {
                exit = cm.fillExit(sg.side, s.c[j], a, false); why = "TIMEOUT";
            }
            if (why != null) {
                Trade t = new Trade();
                t.market = market; t.strategy = sg.strategy; t.side = sg.side;
                t.entryIdx = e; t.exitIdx = j; t.entry = entry; t.exit = exit; t.reason = why;
                t.stopDist = sg.stopDist; t.stopAtr = sg.stopDist / a; t.tpR = sg.tpR;
                t.r = sg.side * (exit - entry) / sg.stopDist;
                return t;
            }
        }
        return null;
    }

    public static List<Trade> run(String market, Series s, Strategy st, CostModel cm) {
        return run(market, s, st, cm, WARMUP, s.n - 2);
    }

    public static List<Trade> run(String market, Series s, Strategy st, CostModel cm, int from, int to) {
        List<Trade> out = new ArrayList<Trade>();
        for (int i = Math.max(from, WARMUP); i <= to && i < s.n - 1; i++) {
            Signal sg = st.check(s, i);
            if (sg == null) continue;
            Trade t = simulate(market, s, i, sg, cm);
            if (t == null) break; // ran off the end of the data
            out.add(t);
            i = t.exitIdx;
        }
        return out;
    }
}
