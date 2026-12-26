package com.tradebrain.autonomous.engine;

/** Result of validating one strategy on one market. */
public final class Report {
    public String market, strategy, reason = "";
    public boolean passed;
    public int n;
    public double mean, winRate, tstat, zNeed, pBoot = 1, baseMean, baseSd, profitFactor, maxDdR, avgTpR = 1.5;
    public double[] windowMeans = new double[0];
}
