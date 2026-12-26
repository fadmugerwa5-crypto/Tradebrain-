package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Simulated account. Uses the same cost model and the same worst-case stop-first rule as the backtester. */
public final class PaperBroker {
    public double balance;
    public final List<Position> open = new ArrayList<Position>();
    public final List<ClosedTrade> closed = new ArrayList<ClosedTrade>();
    public final List<double[]> curve = new ArrayList<double[]>();
    public int nextId = 1;
    private final CostModel cm;

    public PaperBroker(double capital, CostModel cm) { this.balance = capital; this.cm = cm; }

    public Position openPosition(String market, String strategy, int side, double units, double ref, double stopDist,
                                 double tpR, double atr, double prob, double ladder, long t) {
        Position p = new Position();
        p.id = nextId++; p.market = market; p.strategy = strategy; p.side = side; p.units = units;
        p.entry = cm.fillEntry(side, ref, atr);
        p.sl = ref - side * stopDist; p.tp = ref + side * stopDist * tpR;
        p.stopDist = stopDist; p.tpR = tpR; p.atrAtEntry = atr; p.riskAmt = units * stopDist;
        p.prob = prob; p.ladder = ladder; p.openT = t;
        open.add(p);
        return p;
    }

    /** Process one finished candle for this market. Returns the trades it closed. */
    public List<ClosedTrade> onCandle(String market, Candle c) {
        List<ClosedTrade> out = new ArrayList<ClosedTrade>();
        Iterator<Position> it = open.iterator();
        while (it.hasNext()) {
            Position p = it.next();
            if (!p.market.equals(market)) continue;
            p.held++;
            boolean hitSl = p.side > 0 ? c.l <= p.sl : c.h >= p.sl;
            boolean hitTp = p.side > 0 ? c.h >= p.tp : c.l <= p.tp;
            double exit = Double.NaN;
            String why = null;
            if (hitSl) {
                double lvl = p.side > 0 ? Math.min(p.sl, c.o) : Math.max(p.sl, c.o);
                exit = cm.fillExit(p.side, lvl, p.atrAtEntry, true); why = "SL";
            } else if (hitTp) {
                exit = cm.fillExit(p.side, p.tp, p.atrAtEntry, false); why = "TP";
            } else if (p.held >= Backtester.MAX_HOLD) {
                exit = cm.fillExit(p.side, c.c, p.atrAtEntry, false); why = "TIMEOUT";
            }
            if (why != null) { it.remove(); out.add(close(p, exit, why, c.t)); }
        }
        return out;
    }

    public List<ClosedTrade> closeAll(Map<String, Double> lastPrice, long t, String why) {
        List<ClosedTrade> out = new ArrayList<ClosedTrade>();
        for (Position p : new ArrayList<Position>(open)) {
            Double px = lastPrice.get(p.market);
            double level = px == null ? p.entry : px;
            open.remove(p);
            out.add(close(p, cm.fillExit(p.side, level, p.atrAtEntry, false), why, t));
        }
        return out;
    }

    private ClosedTrade close(Position p, double exit, String why, long t) {
        ClosedTrade c = new ClosedTrade();
        c.id = p.id; c.market = p.market; c.strategy = p.strategy; c.side = p.side; c.units = p.units;
        c.entry = p.entry; c.exit = exit; c.reason = why; c.openT = p.openT; c.closeT = t; c.riskAmt = p.riskAmt; c.prob = p.prob;
        c.pnl = p.side * (exit - p.entry) * p.units;
        c.r = p.side * (exit - p.entry) / p.stopDist;
        balance += c.pnl;
        closed.add(c);
        if (closed.size() > 500) closed.remove(0);
        return c;
    }

    public double equity(Map<String, Double> lastPrice) {
        double e = balance;
        for (Position p : open) {
            Double px = lastPrice.get(p.market);
            if (px != null) e += p.side * (px - p.entry) * p.units;
        }
        return e;
    }

    public void markCurve(long t, double equity) {
        if (!curve.isEmpty() && curve.get(curve.size() - 1)[0] == t) { curve.get(curve.size() - 1)[1] = equity; return; }
        curve.add(new double[]{t, equity});
        if (curve.size() > 1500) {
            List<double[]> thin = new ArrayList<double[]>();
            for (int i = 0; i < curve.size(); i += 2) thin.add(curve.get(i));
            curve.clear();
            curve.addAll(thin);
        }
    }
}
