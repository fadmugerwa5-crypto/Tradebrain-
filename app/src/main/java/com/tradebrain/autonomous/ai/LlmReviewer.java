package com.tradebrain.autonomous.ai;

import com.tradebrain.autonomous.engine.Json;
import com.tradebrain.autonomous.engine.Mission;

import java.util.LinkedHashMap;
import java.util.Map;

/** Second opinion on a trade the validated rules already want. It can only say no, never create a trade. */
public final class LlmReviewer implements Mission.Reviewer {
    private final AiProvider ai;

    public LlmReviewer(AiProvider ai) { this.ai = ai; }

    private static final String SYSTEM =
            "You review one proposed trade from a rule-based system that has been statistically validated. Veto only for a "
          + "concrete reason visible in the data given (clashes with the higher trend, exhausted move, obvious conflict). "
          + "If unsure, approve. Reply with JSON only: {\"decision\":\"TRADE\" or \"VETO\",\"reason\":\"max 20 words\"}";

    public String veto(String market, String strategy, int side, double prob, double evR, String features) {
        try {
            Map<String, Object> in = new LinkedHashMap<String, Object>();
            in.put("market", market); in.put("strategy", strategy); in.put("side", side > 0 ? "BUY" : "SELL");
            in.put("estimatedWinProbability", prob); in.put("expectedValueR", evR); in.put("conditions", features);
            Map<String, Object> o = LlmProvider.extractJson(ai.complete(SYSTEM, Json.write(in)));
            if ("VETO".equalsIgnoreCase(Json.str(o.get("decision"), "TRADE"))) return Json.str(o.get("reason"), "no reason given");
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
