package com.tradebrain.autonomous.engine;

import java.util.List;
import java.util.Map;

/** Plain code that enforces the limits. Nothing in here asks the AI for permission. */
public final class RiskEngine {
    public double peakEquity, dayStartEquity;
    public long day = -1;
    public int tradesToday, consecLosses;
    public boolean killed, dayBlocked;
    public String blockReason = "";

    public static final class Proposal {
        public String market, strategy;
        public int side;
        public double stopDist, ladder;
    }

    public static final class Decision {
        public boolean ok;
        public String reason = "";
        public double units, riskAmt;
    }

    /** Update from the latest equity. Returns true when a new UTC day has started. */
    public boolean tick(double equity, long tSec, Limits lim, Caps caps) {
        boolean newDay = false;
        long d = tSec / 86400;
        if (day != d) {
            day = d; dayStartEquity = equity; tradesToday = 0; consecLosses = 0; dayBlocked = false;
            if (!killed) blockReason = "";
            newDay = true;
        }
        if (peakEquity <= 0 || equity > peakEquity) peakEquity = equity;
        if (!killed && peakEquity > 0 && (peakEquity - equity) / peakEquity * 100 >= caps.maxDrawdownPct) {
            killed = true;
            blockReason = "Kill switch: drawdown reached " + String.format(java.util.Locale.US, "%.1f", caps.maxDrawdownPct) + "%. Trading stopped until you reset.";
        }
        double dayLimit = Math.min(lim.dailyLossPct, caps.dailyLossPct);
        if (!dayBlocked && dayStartEquity > 0 && (dayStartEquity - equity) / dayStartEquity * 100 >= dayLimit) {
            dayBlocked = true;
            blockReason = "Daily loss limit of " + String.format(java.util.Locale.US, "%.1f", dayLimit) + "% reached. No new trades today.";
        }
        return newDay;
    }

    public void onClosed(double pnl) {
        if (pnl < 0) consecLosses++; else consecLosses = 0;
    }

    public Decision approve(Proposal p, double equity, List<Position> open, Limits lim, Caps caps, Map<String, MarketSpec> specs) {
        Decision d = new Decision();
        MarketSpec spec = specs.get(p.market);
        if (spec == null) { d.reason = "unknown market"; return d; }
        if (killed) { d.reason = "kill switch is active"; return d; }
        if (dayBlocked) { d.reason = "daily loss limit reached"; return d; }
        if (consecLosses >= lim.maxConsecLosses) { d.reason = lim.maxConsecLosses + " losses in a row, paused for today"; return d; }
        if (tradesToday >= lim.maxTradesPerDay) { d.reason = "max trades for today reached"; return d; }
        int maxOpen = Math.min(lim.maxOpen, caps.maxOpen);
        if (open.size() >= maxOpen) { d.reason = "max open trades (" + maxOpen + ") reached"; return d; }
        double openRisk = 0;
        for (Position o : open) {
            if (o.market.equals(p.market)) { d.reason = "already in this market"; return d; }
            MarketSpec os = specs.get(o.market);
            if (os != null && os.group.equals(spec.group) && o.side * os.dir == p.side * spec.dir) {
                d.reason = "correlated with open " + o.market + " trade"; return d;
            }
            openRisk += o.riskAmt;
        }
        double riskPct = Math.min(lim.riskPerTradePct, caps.perTradePct) * p.ladder;
        double riskAmt = equity * riskPct / 100;
        if (p.stopDist <= 0 || riskAmt <= 0) { d.reason = "no risk budget"; return d; }
        double units = Math.floor(riskAmt / p.stopDist / spec.step) * spec.step;
        if (units < spec.minUnits) {
            double minRisk = spec.minUnits * p.stopDist / equity * 100;
            d.reason = "smallest size would risk " + String.format(java.util.Locale.US, "%.2f", minRisk) + "% (limit " + String.format(java.util.Locale.US, "%.2f", riskPct) + "%)";
            return d;
        }
        double actual = units * p.stopDist;
        double totalCap = Math.min(lim.maxTotalRiskPct, caps.maxTotalRiskPct);
        if ((openRisk + actual) / equity * 100 > totalCap) { d.reason = "total open risk would pass " + String.format(java.util.Locale.US, "%.1f", totalCap) + "%"; return d; }
        d.ok = true; d.units = units; d.riskAmt = actual; d.reason = "approved";
        return d;
    }

    public void onOpened() { tradesToday++; }
}
