package com.tradebrain.autonomous

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tradebrain.autonomous.ai.LlmLimits
import com.tradebrain.autonomous.ai.LlmProvider
import com.tradebrain.autonomous.ai.LlmReviewer
import com.tradebrain.autonomous.data.DerivFeed
import com.tradebrain.autonomous.engine.Candle
import com.tradebrain.autonomous.engine.Caps
import com.tradebrain.autonomous.engine.MarketSpec
import com.tradebrain.autonomous.engine.Mission
import com.tradebrain.autonomous.engine.MissionSnapshot
import java.io.File

/** Runs the mission on a background thread and publishes snapshots for the screen. Paper money only. */
object EngineHost {
    var snapshot by mutableStateOf<MissionSnapshot?>(null)
    var status by mutableStateOf("Idle. Press START MISSION.")
    var progress by mutableStateOf(0f)
    var running by mutableStateOf(false)

    private var thread: Thread? = null
    private var stopFlag = false
    private var mission: Mission? = null

    private const val GRAN = 900
    private const val HISTORY = 15000
    private const val RELEARN_MS = 3L * 24 * 3600 * 1000

    fun start(app: Context) {
        if (running) return
        running = true
        stopFlag = false
        val ctx = app.applicationContext
        val t = Thread { runLoop(ctx) }
        t.isDaemon = true
        thread = t
        t.start()
    }

    fun stop() {
        stopFlag = true
        thread?.interrupt()
        running = false
        status = "Stopped"
    }

    fun resetKill() { mission?.resetKill() }

    fun resetPaperAccount(ctx: Context, capital: Double) {
        stop()
        Prefs(ctx).put("capital", capital.toString())
        File(ctx.filesDir, "mission.json").delete()
        Prefs(ctx).putLong("learnedAt", 0L)
        snapshot = null
        status = "Paper account reset to " + capital + ". Press START MISSION."
    }

    private fun buildCaps(prefs: Prefs): Caps {
        val c = Caps()
        c.perTradePct = prefs.num("cap_risk", 2.0)
        c.dailyLossPct = prefs.num("cap_daily", 5.0)
        c.maxDrawdownPct = prefs.num("cap_dd", 15.0)
        c.maxTotalRiskPct = prefs.num("cap_total", 8.0)
        return c
    }

    private fun runLoop(ctx: Context) {
        try {
            val prefs = Prefs(ctx)
            val file = File(ctx.filesDir, "mission.json")
            val specs = MarketSpec.defaults()
            val m = Mission(prefs.num("capital", 1000.0), buildCaps(prefs), specs)
            val restored = m.restore(file)
            val key = Secrets.get(ctx, "ai_key")
            if (key.isNotBlank()) {
                val p = LlmProvider(key, 40)
                if (p.hasKeys()) { m.proposer = LlmLimits(p); m.reviewer = LlmReviewer(p) }
            }
            mission = m
            val fresh = restored && m.hasLearned() && (System.currentTimeMillis() - prefs.long("learnedAt", 0L) < RELEARN_MS)
            val names = ArrayList<String>(specs.keys)
            if (fresh) {
                status = "Resuming saved mission..."
                var i = 0
                for (name in names) {
                    if (stopFlag) return
                    try { m.attachHistory(name, DerivFeed.fetch(specs[name]!!.symbol, GRAN, 1500)) }
                    catch (e: Exception) { m.note(name + ": " + e.message) }
                    i++
                    progress = i.toFloat() / names.size
                }
            } else {
                val hist = LinkedHashMap<String, List<Candle>>()
                var i = 0
                for (name in names) {
                    if (stopFlag) return
                    status = "Downloading history: " + name
                    try { hist[name] = DerivFeed.fetch(specs[name]!!.symbol, GRAN, HISTORY) }
                    catch (e: Exception) { m.note(name + ": " + e.message) }
                    i++
                    progress = i.toFloat() / names.size * 0.3f
                }
                if (hist.isEmpty()) throw Exception("Could not download prices from Deriv. Check your internet.")
                m.bootstrap(hist, Mission.Progress { msg, frac ->
                    status = msg
                    progress = 0.3f + frac.toFloat() * 0.7f
                })
                prefs.putLong("learnedAt", System.currentTimeMillis())
            }
            progress = 1f
            snapshot = m.snapshot()
            while (!stopFlag) {
                status = "Watching " + names.size + " markets. Checking every minute."
                for (name in names) {
                    if (stopFlag) return
                    try { m.onCandles(name, DerivFeed.fetch(specs[name]!!.symbol, GRAN, 60)) }
                    catch (e: Exception) { status = "Deriv problem on " + name + ": " + e.message + " (retrying)" }
                }
                try { m.save(file) } catch (e: Exception) { }
                snapshot = m.snapshot()
                Thread.sleep(60000)
            }
        } catch (e: InterruptedException) {
            status = "Stopped"
        } catch (e: Exception) {
            status = "Error: " + e.message
        } finally {
            try { mission?.save(File(ctx.filesDir, "mission.json")) } catch (e: Exception) { }
            running = false
        }
    }
}
