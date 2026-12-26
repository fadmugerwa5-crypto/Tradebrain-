package com.tradebrain.autonomous

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tradebrain.autonomous.ai.LlmProvider
import com.tradebrain.autonomous.engine.MissionSnapshot
import java.util.Locale

private val Bg = Color(0xFF07111F)
private val Panel = Color(0xFF0D1D30)
private val Line = Color(0xFF203A53)
private val Cyan = Color(0xFF36D5F2)
private val Blue = Color(0xFF438BFF)
private val Green = Color(0xFF36D6A0)
private val Red = Color(0xFFFF647C)
private val Amber = Color(0xFFFFC85C)
private val Muted = Color(0xFF8CA4BC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TradeBrainApp(this) }
    }
}

private fun f2(x: Double): String = String.format(Locale.US, "%.2f", x)
private fun fr(x: Double): String = String.format(Locale.US, "%+.2fR", x)
private fun money(x: Double): String = (if (x < 0) "-$" else "$") + String.format(Locale.US, "%,.2f", Math.abs(x))
private fun px(x: Double): String = String.format(Locale.US, "%.5g", x)

@Composable
private fun TradeBrainApp(activity: ComponentActivity) {
    var page by remember { mutableStateOf("Mission") }
    val snap = EngineHost.snapshot
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Bg, surface = Panel)) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF091625), contentColor = Cyan) {
                    listOf("Mission", "Trades", "Proof", "Journal", "Settings").forEach { item ->
                        NavigationBarItem(
                            selected = page == item,
                            onClick = { page = item },
                            icon = {
                                Icon(
                                    when (item) {
                                        "Mission" -> Icons.Default.Dashboard
                                        "Trades" -> Icons.Default.Radar
                                        "Proof" -> Icons.Default.Flag
                                        "Journal" -> Icons.Default.Psychology
                                        else -> Icons.Default.Settings
                                    },
                                    contentDescription = item
                                )
                            },
                            label = { Text(item, fontSize = 10.sp) }
                        )
                    }
                }
            }
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TRADEBRAIN", color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("AUTONOMOUS INTELLIGENCE", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("●", color = if (EngineHost.running) Green else Muted)
                        Spacer(Modifier.width(5.dp))
                        Text("PAPER", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider(color = Line)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    when (page) {
                        "Mission" -> MissionPage(activity, snap)
                        "Trades" -> TradesPage(snap)
                        "Proof" -> ProofPage(snap)
                        "Journal" -> JournalPage(snap)
                        else -> SettingsPage(activity)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ pages

@Composable
private fun MissionPage(activity: ComponentActivity, snap: MissionSnapshot?) {
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Label("MISSION")
    CardBox {
        Column {
            Text(if (snap == null) "Not started" else money(snap.equity), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
            if (snap != null) {
                Text("Started with " + money(snap.startCapital) + "  ·  today " + money(snap.dayPnl), color = Muted, fontSize = 12.sp)
                Text("Drawdown " + f2(snap.drawdownPct) + "% of peak", color = if (snap.drawdownPct > 5) Amber else Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(EngineHost.status, color = Cyan, fontSize = 12.sp)
            if (EngineHost.running && EngineHost.progress < 1f) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { EngineHost.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    Button(
        onClick = {
            val i = Intent(activity, EngineService::class.java)
            if (EngineHost.running) {
                activity.stopService(i)
                EngineHost.stop()
            } else {
                if (Build.VERSION.SDK_INT >= 33 &&
                    activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                activity.startForegroundService(i)
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = if (EngineHost.running) Red else Blue),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) { Text(if (EngineHost.running) "STOP MISSION" else "START MISSION", fontWeight = FontWeight.Bold) }

    if (snap != null) {
        if (snap.killed || snap.dayBlocked) {
            CardBox {
                Column {
                    Text(if (snap.killed) "TRADING STOPPED" else "PAUSED FOR TODAY", color = Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(snap.blockReason, color = Muted, fontSize = 12.sp)
                    if (snap.killed) TextButton(onClick = { EngineHost.resetKill() }) { Text("RESET KILL SWITCH", color = Cyan, fontSize = 11.sp) }
                }
            }
        }
        CardBox {
            Column {
                Title("LIMITS THE AI CHOSE FOR ITSELF")
                LimitRow("Risk per trade", f2(snap.limits.riskPerTradePct) + "%", "max " + f2(snap.caps.perTradePct) + "%")
                LimitRow("Daily loss limit", f2(snap.limits.dailyLossPct) + "%", "max " + f2(snap.caps.dailyLossPct) + "%")
                LimitRow("Total open risk", f2(snap.limits.maxTotalRiskPct) + "%", "max " + f2(snap.caps.maxTotalRiskPct) + "%")
                LimitRow("Max open trades", snap.limits.maxOpen.toString(), "max " + snap.caps.maxOpen)
                LimitRow("Max trades a day", snap.limits.maxTradesPerDay.toString(), "")
                LimitRow("Pause after losses in a row", snap.limits.maxConsecLosses.toString(), "")
                LimitRow("Kill switch at drawdown", f2(snap.caps.maxDrawdownPct) + "%", "fixed")
                Text("Limits tighten any time. They only loosen at the start of a new day, and never past the outer caps.", color = Muted, fontSize = 10.sp)
            }
        }
        CardBox {
            Column {
                Title("WHAT IT IS DOING")
                if (snap.log.isEmpty()) Text("Nothing yet.", color = Muted, fontSize = 12.sp)
                for (line in snap.log.take(14)) Text(line, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun TradesPage(snap: MissionSnapshot?) {
    Label("TRADES")
    if (snap == null) { Note("Start the mission to see trades."); return }
    CardBox {
        Column {
            Title("OPEN (" + snap.open.size + ")")
            if (snap.open.isEmpty()) Text("No open trades.", color = Muted, fontSize = 12.sp)
            for (p in snap.open) {
                val last = snap.lastPrice?.get(p.market)
                val r = if (last != null && p.stopDist > 0) p.side * (last - p.entry) / p.stopDist else 0.0
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(p.market + " " + (if (p.side > 0) "BUY" else "SELL") + "  " + p.strategy, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(fr(r), color = if (r >= 0) Green else Red, fontWeight = FontWeight.Bold)
                    }
                    Text("entry " + px(p.entry) + "  stop " + px(p.sl) + "  target " + px(p.tp) + "  risk " + money(p.riskAmt), color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
    CardBox {
        Column {
            Title("RECENT CLOSED")
            if (snap.recent.isEmpty()) Text("None yet.", color = Muted, fontSize = 12.sp)
            for (c in snap.recent.take(25)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(c.market + " " + (if (c.side > 0) "BUY" else "SELL") + " " + c.strategy + " (" + c.reason + ")", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(fr(c.r) + "  " + money(c.pnl), color = if (c.pnl >= 0) Green else Red, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ProofPage(snap: MissionSnapshot?) {
    Label("PROOF")
    if (snap == null) { Note("Start the mission. The first run tests every strategy on months of history."); return }
    CardBox {
        Column {
            Title("DOES IT HAVE AN EDGE?")
            Text(snap.provenCount.toString() + " proven   " + snap.paperCount + " on paper trial   " + snap.demotedCount + " demoted   " + snap.rejectedCount + " rejected", color = Color.White, fontSize = 13.sp)
            Text("A strategy only trades if it beats trading costs, stays positive across time windows, passes a luck test, clears a bar that grows with the number of strategies tried, and beats random entries. Paper-trial strategies risk a quarter of full size until 30 live trades prove them.", color = Muted, fontSize = 11.sp)
        }
    }
    CardBox {
        Column {
            Title("EQUITY CURVE")
            CurveChart(snap.curve, Modifier.fillMaxWidth().height(140.dp))
        }
    }
    val order = listOf("PROVEN", "PAPER", "DEMOTED", "REJECTED")
    val rows = snap.gates.sortedWith(compareBy({ order.indexOf(it.state) }, { -it.mean }))
    CardBox {
        Column {
            Title("EVERY MARKET AND STRATEGY")
            for (g in rows) {
                val col = when (g.state) { "PROVEN" -> Green; "PAPER" -> Cyan; "DEMOTED" -> Amber; else -> Muted }
                Column(Modifier.padding(vertical = 5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(g.market + " · " + g.strategy, color = Color.White, fontSize = 12.sp)
                        Text(g.state, color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (g.n > 0) Text("tested " + g.n + " trades, avg " + fr(g.mean) + ", t " + f2(g.tstat) + " (needs " + f2(g.zNeed) + "), random entries " + fr(g.baseMean) + (if (g.liveN > 0) ", live " + g.liveN + " trades avg " + fr(g.liveMean) else ""), color = Muted, fontSize = 10.sp)
                    Text(g.reason, color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun JournalPage(snap: MissionSnapshot?) {
    Label("JOURNAL")
    if (snap == null) { Note("Nothing recorded yet."); return }
    CardBox {
        Column {
            Title("IS ITS CONFIDENCE HONEST?")
            Text(snap.resolvedTrades.toString() + " finished trades with a recorded win probability. Brier score " + f2(snap.brier) + " (0 is perfect, 0.25 is a coin flip).", color = Muted, fontSize = 11.sp)
            for (b in snap.calibration) {
                val n = b[2].toInt()
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("said " + (b[0] * 100).toInt() + "-" + (b[1] * 100).toInt() + "%", color = Color.White, fontSize = 12.sp)
                    Text(if (n == 0) "no trades" else "won " + (b[4] * 100).toInt() + "% of " + n, color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
    CardBox {
        Column {
            Title("TRADES IT SKIPPED")
            Text(if (snap.skippedResolved == 0) "No skipped signals have finished yet." else snap.skippedResolved.toString() + " skipped signals finished. Had it taken them they would have averaged " + fr(snap.avgSkippedR) + ". If that is strongly positive, a filter is too strict.", color = Muted, fontSize = 11.sp)
        }
    }
    CardBox {
        Column {
            Title("RECENT DECISIONS")
            for (e in snap.decisions.take(25)) {
                Column(Modifier.padding(vertical = 3.dp)) {
                    Text(e.decision + " " + e.market + " " + (if (e.side > 0) "BUY" else "SELL") + " " + e.strategy + "  p=" + (e.prob * 100).toInt() + "%" + (if (e.resolved) "  " + fr(e.r) else ""), color = if (e.decision == "TRADE") Green else Color.White, fontSize = 11.sp)
                    Text(e.reason, color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(activity: ComponentActivity) {
    val prefs = remember { Prefs(activity) }
    var capital by remember { mutableStateOf(f2(prefs.num("capital", 1000.0))) }
    var capRisk by remember { mutableStateOf(prefs.num("cap_risk", 2.0).toString()) }
    var capDaily by remember { mutableStateOf(prefs.num("cap_daily", 5.0).toString()) }
    var capDd by remember { mutableStateOf(prefs.num("cap_dd", 15.0).toString()) }
    var capTotal by remember { mutableStateOf(prefs.num("cap_total", 8.0).toString()) }
    var aiKey by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    val saved = remember(msg) { Secrets.get(activity, "ai_key") }
    Label("SETTINGS")
    CardBox {
        Column {
            Title("AI KEY")
            Text("Groq, OpenAI, OpenRouter or Claude keys work. The type is detected from the key. Separate several keys with commas.", color = Muted, fontSize = 11.sp)
            Text(
                if (saved.isBlank()) "No key saved. The system runs on rules only." else "Saved: " + saved.split(",").map { LlmProvider.detect(it.trim()).ifEmpty { "unknown" } }.joinToString(", "),
                color = Cyan, fontSize = 11.sp
            )
            Field("AI API key(s)", aiKey, secret = true) { aiKey = it }
            TextButton(onClick = {
                val ok = Secrets.put(activity, "ai_key", aiKey.trim())
                aiKey = ""
                msg = if (ok) "AI key saved (encrypted). Restart the mission to use it." else "Could not save the key."
            }) { Text("SAVE ENCRYPTED", color = Cyan, fontSize = 10.sp) }
        }
    }
    CardBox {
        Column {
            Title("OUTER SAFETY CAPS (the AI can pick anything below these)")
            Field("Max risk per trade %", capRisk) { capRisk = it }
            Field("Max daily loss %", capDaily) { capDaily = it }
            Field("Kill switch drawdown %", capDd) { capDd = it }
            Field("Max total open risk %", capTotal) { capTotal = it }
            TextButton(onClick = {
                prefs.put("cap_risk", capRisk); prefs.put("cap_daily", capDaily); prefs.put("cap_dd", capDd); prefs.put("cap_total", capTotal)
                msg = "Caps saved. They apply the next time you start the mission."
            }) { Text("SAVE CAPS", color = Cyan, fontSize = 10.sp) }
        }
    }
    CardBox {
        Column {
            Title("PAPER ACCOUNT")
            Field("Starting capital (USD)", capital) { capital = it }
            TextButton(onClick = {
                val c = capital.toDoubleOrNull()
                if (c == null || c < 10) msg = "Enter a capital of at least 10."
                else { EngineHost.resetPaperAccount(activity, c); msg = "Paper account reset." }
            }) { Text("RESET PAPER ACCOUNT", color = Red, fontSize = 10.sp) }
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = Amber, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    Text("Prices come from Deriv's public feed. No Deriv key is needed. This version trades paper money only. No broker orders are sent.", color = Muted, fontSize = 11.sp)
}

// ------------------------------------------------------------------ small pieces

@Composable private fun Label(t: String) { Text(t, color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp); Spacer(Modifier.height(12.dp)) }
@Composable private fun Title(t: String) { Text(t, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp); Spacer(Modifier.height(6.dp)) }
@Composable private fun Note(t: String) { Text(t, color = Muted, fontSize = 12.sp) }

@Composable
private fun CardBox(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = BorderStroke(1.dp, Line)
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

@Composable
private fun LimitRow(label: String, value: String, cap: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White, fontSize = 12.sp)
        Text(value + (if (cap.isNotEmpty()) "   (" + cap + ")" else ""), color = Cyan, fontSize = 12.sp)
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedBorderColor = Cyan, unfocusedBorderColor = Line,
            focusedLabelColor = Cyan, unfocusedLabelColor = Muted
        )
    )
}

@Composable
private fun CurveChart(values: DoubleArray, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        var mn = values[0]
        var mx = values[0]
        for (v in values) { if (v < mn) mn = v; if (v > mx) mx = v }
        val rng = if (mx - mn < 1e-9) 1.0 else mx - mn
        var prev: Offset? = null
        for (i in values.indices) {
            val x = size.width * i / (values.size - 1)
            val y = size.height - (((values[i] - mn) / rng) * size.height).toFloat()
            val cur = Offset(x, y)
            val p = prev
            if (p != null) drawLine(Cyan, p, cur, strokeWidth = 3f)
            prev = cur
        }
    }
}
