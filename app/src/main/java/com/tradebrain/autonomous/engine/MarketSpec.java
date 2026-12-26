package com.tradebrain.autonomous.engine;

import java.util.LinkedHashMap;
import java.util.Map;

/** Contract details used for sizing. Units are base units: profit = units x price move. */
public final class MarketSpec {
    public final String name, symbol, group;
    public final double minUnits, step;
    public final int dir; // direction versus the group's common driver (e.g. USD weakness)

    public MarketSpec(String name, String symbol, String group, int dir, double minUnits, double step) {
        this.name = name; this.symbol = symbol; this.group = group; this.dir = dir; this.minUnits = minUnits; this.step = step;
    }

    public static Map<String, MarketSpec> defaults() {
        Map<String, MarketSpec> m = new LinkedHashMap<String, MarketSpec>();
        add(m, new MarketSpec("EURUSD", "frxEURUSD", "usd", 1, 1000, 1000));
        add(m, new MarketSpec("GBPUSD", "frxGBPUSD", "usd", 1, 1000, 1000));
        add(m, new MarketSpec("USDJPY", "frxUSDJPY", "usd", -1, 1000, 1000));
        add(m, new MarketSpec("XAUUSD", "frxXAUUSD", "usd", 1, 0.1, 0.1));
        add(m, new MarketSpec("XAGUSD", "frxXAGUSD", "usd", 1, 5, 5));
        add(m, new MarketSpec("BTCUSD", "cryBTCUSD", "crypto", 1, 0.001, 0.001));
        add(m, new MarketSpec("ETHUSD", "cryETHUSD", "crypto", 1, 0.01, 0.01));
        add(m, new MarketSpec("NASDAQ", "OTC_NDX", "indices", 1, 0.1, 0.1));
        add(m, new MarketSpec("US30", "OTC_DJI", "indices", 1, 0.1, 0.1));
        return m;
    }

    private static void add(Map<String, MarketSpec> m, MarketSpec s) { m.put(s.name, s); }
}
