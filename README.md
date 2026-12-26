# TradeBrain Autonomous (native Android, paper trading)

An AI-supervised trading system that runs on your phone with simulated money.

## How it decides (and why it can be trusted more than a typical bot)
1. **Learn:** on first start it downloads months of 15-minute prices from Deriv (no key needed) and tests every strategy on every market with realistic costs (spread + slippage).
2. **Prove:** a strategy may only trade if it passes ALL of: enough trades, positive after costs, consistent across time windows, a luck test (bootstrap), a bar that rises with the number of strategies tried, and beating random entries with the same exits.
3. **Capital ladder:** validated strategies start at 1/4 risk on paper. After 30 profitable live paper trades they go to full size. 20 bad trades in a row demotes them.
4. **AI sets its own limits:** risk per trade, daily loss, open trades and total exposure are chosen by the AI (or by rules if no key) from the balance, volatility and recent results. Code enforces them. Limits can tighten any time, loosen only at a new UTC day, and never exceed the outer caps (default 2% per trade, 5% daily, 8% total, 15% drawdown kill switch).
5. **AI veto:** the AI can say no to a trade. It can never create one.
6. **Journal:** every decision stores its win probability; the Journal tab shows whether that confidence was honest, and what skipped trades would have done.

## Nothing here sends real orders
Mode is PAPER. There is no broker connection for orders.

## Engine tests
`bash tools/run-selftest.sh` compiles the engine with plain Java and runs 36 checks (including: random-walk data must not produce a validated strategy). The GitHub workflow runs it before building the APK.
