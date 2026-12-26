package com.tradebrain.autonomous.ai;

import com.tradebrain.autonomous.engine.Caps;
import com.tradebrain.autonomous.engine.Json;
import com.tradebrain.autonomous.engine.LimitAdvisor;
import com.tradebrain.autonomous.engine.Limits;

import java.util.LinkedHashMap;
import java.util.Map;

/** Lets the AI choose its own limits from the account's situation. The result is clamped to Caps by the caller. */
public final class LlmLimits implements LimitAdvisor.Proposer {
    private final AiProvider ai;

    public LlmLimits(AiProvider ai) { this.ai = ai; }

    private static final String SYSTEM =
            "You are the risk officer of an automated trading system trading simulated money. Decide today's own risk limits "
          + "from the account state. Protect capital first: lower risk after drawdown or in high volatility, raise it only when "
          + "recent results justify it. You may never exceed the hard caps. Reply with JSON only: "
          + "{\"riskPerTradePct\":number,\"dailyLossPct\":number,\"maxTotalRiskPct\":number,\"maxOpen\":integer,"
          + "\"maxTradesPerDay\":integer,\"maxConsecLosses\":integer,\"reason\":\"max 25 words\"}";

    public Limits propose(LimitAdvisor.Context c, Limits baseline, Caps caps) {
        try {
            Map<String, Object> in = new LinkedHashMap<String, Object>();
            in.put("balance", c.balance); in.put("equity", c.equity); in.put("drawdownPct", c.drawdownPct());
            in.put("volatilityVsNormal", c.volRatio); in.put("recentTrades", c.recentTrades); in.put("recentExpectancyR", c.recentExpectancy);
            Map<String, Object> cp = new LinkedHashMap<String, Object>();
            cp.put("maxRiskPerTradePct", caps.perTradePct); cp.put("maxDailyLossPct", caps.dailyLossPct);
            cp.put("maxTotalRiskPct", caps.maxTotalRiskPct); cp.put("maxOpen", caps.maxOpen);
            in.put("hardCaps", cp);
            Map<String, Object> b = new LinkedHashMap<String, Object>();
            b.put("riskPerTradePct", baseline.riskPerTradePct); b.put("dailyLossPct", baseline.dailyLossPct);
            b.put("maxTotalRiskPct", baseline.maxTotalRiskPct); b.put("maxOpen", baseline.maxOpen);
            in.put("ruleBasedSuggestion", b);
            Map<String, Object> o = LlmProvider.extractJson(ai.complete(SYSTEM, Json.write(in)));
            Limits l = new Limits();
            l.riskPerTradePct = Json.num(o.get("riskPerTradePct"), baseline.riskPerTradePct);
            l.dailyLossPct = Json.num(o.get("dailyLossPct"), baseline.dailyLossPct);
            l.maxTotalRiskPct = Json.num(o.get("maxTotalRiskPct"), baseline.maxTotalRiskPct);
            l.maxOpen = Json.integer(o.get("maxOpen"), baseline.maxOpen);
            l.maxTradesPerDay = Json.integer(o.get("maxTradesPerDay"), baseline.maxTradesPerDay);
            l.maxConsecLosses = Json.integer(o.get("maxConsecLosses"), baseline.maxConsecLosses);
            return l;
        } catch (Exception e) {
            return null;
        }
    }
}
