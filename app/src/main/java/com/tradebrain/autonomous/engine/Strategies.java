package com.tradebrain.autonomous.engine;

import java.util.ArrayList;
import java.util.List;

/** The built-in, fixed-rule strategies. Parameters are fixed on purpose: nothing is curve-fitted. */
public final class Strategies {
    private Strategies() {}

    public static List<Strategy> all() {
        List<Strategy> l = new ArrayList<Strategy>();
        l.add(new Pullback());
        l.add(new Breakout());
        l.add(new Sweep());
        l.add(new MeanReversion());
        l.add(new SessionBreakout());
        l.add(new Squeeze());
        return l;
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static final class Pullback implements Strategy {
        public String name() { return "pullback"; }
        public Signal check(Series s, int i) {
            if (i < 250 || s.adx[i] < 20) return null;
            double a = s.atr[i], c = s.c[i];
            boolean up = s.ema20[i] > s.ema50[i] && s.ema50[i] > s.ema200[i];
            boolean dn = s.ema20[i] < s.ema50[i] && s.ema50[i] < s.ema200[i];
            if (up && s.l[i] <= s.ema20[i] + 0.1 * a && c > s.ema20[i] && c > s.o[i]) {
                double low = Math.min(s.l[i], s.l[i - 1]);
                return new Signal(name(), 1, clamp(c - (low - 0.3 * a), 0.8 * a, 3 * a), 1.5);
            }
            if (dn && s.h[i] >= s.ema20[i] - 0.1 * a && c < s.ema20[i] && c < s.o[i]) {
                double high = Math.max(s.h[i], s.h[i - 1]);
                return new Signal(name(), -1, clamp((high + 0.3 * a) - c, 0.8 * a, 3 * a), 1.5);
            }
            return null;
        }
    }

    static final class Breakout implements Strategy {
        public String name() { return "breakout"; }
        public Signal check(Series s, int i) {
            if (i < 250 || s.adx[i] < 18) return null;
            double a = s.atr[i], c = s.c[i], body = Math.abs(c - s.o[i]);
            if (body < 0.6 * a) return null;
            if (c > s.hh(i, 20) && c > s.o[i]) return new Signal(name(), 1, 1.5 * a, 2.0);
            if (c < s.ll(i, 20) && c < s.o[i]) return new Signal(name(), -1, 1.5 * a, 2.0);
            return null;
        }
    }

    static final class Sweep implements Strategy {
        public String name() { return "sweep"; }
        public Signal check(Series s, int i) {
            if (i < 250) return null;
            double a = s.atr[i], c = s.c[i];
            double lo = s.ll(i, 20), hi = s.hh(i, 20);
            if (s.l[i] < lo && c > lo && c > s.o[i]) return new Signal(name(), 1, clamp(c - s.l[i] + 0.2 * a, 0.5 * a, 3 * a), 1.5);
            if (s.h[i] > hi && c < hi && c < s.o[i]) return new Signal(name(), -1, clamp(s.h[i] - c + 0.2 * a, 0.5 * a, 3 * a), 1.5);
            return null;
        }
    }

    static final class MeanReversion implements Strategy {
        public String name() { return "meanrev"; }
        public Signal check(Series s, int i) {
            if (i < 250 || s.adx[i] >= 20) return null;
            double a = s.atr[i], c = s.c[i];
            double loNow = s.sma20[i] - 2 * s.sd20[i], loPrev = s.sma20[i - 1] - 2 * s.sd20[i - 1];
            double upNow = s.sma20[i] + 2 * s.sd20[i], upPrev = s.sma20[i - 1] + 2 * s.sd20[i - 1];
            if (s.c[i - 1] < loPrev && c > loNow && c > s.o[i] && s.rsi[i - 1] < 35) return new Signal(name(), 1, 1.2 * a, 1.0);
            if (s.c[i - 1] > upPrev && c < upNow && c < s.o[i] && s.rsi[i - 1] > 65) return new Signal(name(), -1, 1.2 * a, 1.0);
            return null;
        }
    }

    static final class SessionBreakout implements Strategy {
        public String name() { return "sessionbreakout"; }
        public Signal check(Series s, int i) {
            if (i < 250 || s.tfSeconds > 3600) return null;
            long day = s.t[i] - (s.t[i] % 86400);
            int hour = (int) ((s.t[i] % 86400) / 3600);
            if (hour < 7 || hour >= 16) return null;
            double hi = -Double.MAX_VALUE, lo = Double.MAX_VALUE;
            int cnt = 0, firstLondon = -1;
            for (int j = i; j >= 0 && s.t[j] >= day; j--) {
                int hj = (int) ((s.t[j] % 86400) / 3600);
                if (hj < 7) { cnt++; if (s.h[j] > hi) hi = s.h[j]; if (s.l[j] < lo) lo = s.l[j]; }
                else firstLondon = j;
            }
            if ((long) cnt * s.tfSeconds < 3 * 3600L || firstLondon < 0) return null;
            double a = s.atr[i], c = s.c[i], mid = (hi + lo) / 2;
            if (Math.abs(c - s.o[i]) < 0.5 * a) return null;
            boolean buy = c > hi && s.c[i - 1] <= hi, sell = c < lo && s.c[i - 1] >= lo;
            if (!buy && !sell) return null;
            for (int j = firstLondon; j < i; j++) { // only the first break of the day counts
                if (buy && s.c[j] > hi) return null;
                if (sell && s.c[j] < lo) return null;
            }
            double stop = clamp(Math.abs(c - mid), a, 2.5 * a);
            return new Signal(name(), buy ? 1 : -1, stop, 1.5);
        }
    }

    static final class Squeeze implements Strategy {
        public String name() { return "squeeze"; }
        public Signal check(Series s, int i) {
            if (i < 250) return null;
            double ref = s.bbw[i - 1];
            int rank = 0;
            for (int j = i - 101; j < i - 1; j++) if (s.bbw[j] <= ref) rank++;
            if (rank > 20) return null;
            double a = s.atr[i], c = s.c[i];
            if (Math.abs(c - s.o[i]) < 0.6 * a) return null;
            if (c > s.hh(i, 12) && c > s.o[i] && s.ema50[i] > s.ema200[i]) return new Signal(name(), 1, clamp(c - s.ll(i, 12), 0.8 * a, 2.5 * a), 2.0);
            if (c < s.ll(i, 12) && c < s.o[i] && s.ema50[i] < s.ema200[i]) return new Signal(name(), -1, clamp(s.hh(i, 12) - c, 0.8 * a, 2.5 * a), 2.0);
            return null;
        }
    }
}
