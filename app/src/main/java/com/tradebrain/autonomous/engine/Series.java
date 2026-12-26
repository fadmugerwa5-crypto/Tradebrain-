package com.tradebrain.autonomous.engine;

import java.util.List;

/** Candles plus the indicators every strategy needs, computed once and causally (no look-ahead). */
public final class Series {
    public final int n;
    public final long[] t;
    public final double[] o, h, l, c;
    public final double[] ema20, ema50, ema200, atr, rsi, adx, sma20, sd20, bbw;
    public final int tfSeconds;

    private Series(List<Candle> cs) {
        n = cs.size();
        t = new long[n]; o = new double[n]; h = new double[n]; l = new double[n]; c = new double[n];
        for (int i = 0; i < n; i++) {
            Candle k = cs.get(i);
            t[i] = k.t; o[i] = k.o; h[i] = k.h; l[i] = k.l; c[i] = k.c;
        }
        tfSeconds = n > 1 ? (int) Math.max(1, t[n - 1] - t[n - 2]) : 900;
        ema20 = ema(c, 20); ema50 = ema(c, 50); ema200 = ema(c, 200);
        atr = new double[n]; rsi = new double[n]; adx = new double[n];
        sma20 = new double[n]; sd20 = new double[n]; bbw = new double[n];
        wilder();
        bands();
    }

    public static Series of(List<Candle> cs) { return new Series(cs); }

    private static double[] ema(double[] x, int period) {
        double[] r = new double[x.length];
        if (x.length == 0) return r;
        double a = 2.0 / (period + 1);
        r[0] = x[0];
        for (int i = 1; i < x.length; i++) r[i] = r[i - 1] + a * (x[i] - r[i - 1]);
        return r;
    }

    private void wilder() {
        if (n == 0) return;
        double a = 1.0 / 14;
        double sp = 0, sm = 0, st = 0, ag = 0, al = 0;
        atr[0] = h[0] - l[0];
        for (int i = 1; i < n; i++) {
            double tr = Math.max(h[i] - l[i], Math.max(Math.abs(h[i] - c[i - 1]), Math.abs(l[i] - c[i - 1])));
            atr[i] = atr[i - 1] + a * (tr - atr[i - 1]);
            double up = h[i] - h[i - 1], dn = l[i - 1] - l[i];
            double pdm = (up > dn && up > 0) ? up : 0, mdm = (dn > up && dn > 0) ? dn : 0;
            sp += a * (pdm - sp); sm += a * (mdm - sm); st += a * (tr - st);
            double pdi = st > 0 ? 100 * sp / st : 0, mdi = st > 0 ? 100 * sm / st : 0;
            double dx = (pdi + mdi) > 0 ? 100 * Math.abs(pdi - mdi) / (pdi + mdi) : 0;
            adx[i] = adx[i - 1] + a * (dx - adx[i - 1]);
            double ch = c[i] - c[i - 1];
            ag += a * (Math.max(ch, 0) - ag);
            al += a * (Math.max(-ch, 0) - al);
            rsi[i] = al == 0 ? 100 : 100 - 100 / (1 + ag / al);
        }
    }

    private void bands() {
        for (int i = 19; i < n; i++) {
            double m = 0;
            for (int j = i - 19; j <= i; j++) m += c[j];
            m /= 20;
            double v = 0;
            for (int j = i - 19; j <= i; j++) v += (c[j] - m) * (c[j] - m);
            double sd = Math.sqrt(v / 20);
            sma20[i] = m; sd20[i] = sd; bbw[i] = m > 0 ? 4 * sd / m : 0;
        }
    }

    /** Highest high of the n candles before i (excludes i). */
    public double hh(int i, int len) {
        double m = -Double.MAX_VALUE;
        for (int j = Math.max(0, i - len); j < i; j++) if (h[j] > m) m = h[j];
        return m;
    }

    /** Lowest low of the n candles before i (excludes i). */
    public double ll(int i, int len) {
        double m = Double.MAX_VALUE;
        for (int j = Math.max(0, i - len); j < i; j++) if (l[j] < m) m = l[j];
        return m;
    }
}
