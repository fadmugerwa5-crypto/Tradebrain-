package com.tradebrain.autonomous.engine;

import java.util.List;

public final class Stats {
    public int n;
    public double winRate, mean, sd, tstat, profitFactor, maxDdR, sumR;

    public static Stats of(List<Double> rs) {
        Stats s = new Stats();
        s.n = rs.size();
        if (s.n == 0) return s;
        double win = 0, gw = 0, gl = 0, cum = 0, peak = 0, dd = 0;
        for (double r : rs) {
            s.sumR += r;
            if (r > 0) { win++; gw += r; } else gl += -r;
            cum += r;
            if (cum > peak) peak = cum;
            if (peak - cum > dd) dd = peak - cum;
        }
        s.winRate = win / s.n;
        s.mean = s.sumR / s.n;
        double v = 0;
        for (double r : rs) v += (r - s.mean) * (r - s.mean);
        s.sd = s.n > 1 ? Math.sqrt(v / (s.n - 1)) : 0;
        s.tstat = s.sd > 0 ? s.mean / (s.sd / Math.sqrt(s.n)) : 0;
        s.profitFactor = gl > 0 ? gw / gl : (gw > 0 ? 99 : 0);
        s.maxDdR = dd;
        return s;
    }
}
