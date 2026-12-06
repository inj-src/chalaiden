package com.chalaiden.app.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chalaiden.app.ui.components.AppIcons
import com.chalaiden.app.ui.components.PhoneGroups
import com.chalaiden.app.ui.components.TextAction
import com.chalaiden.app.ui.components.TopBar
import com.chalaiden.app.ui.components.pressScale
import com.chalaiden.app.ui.theme.Type
import com.chalaiden.app.ui.theme.tokens
import com.chalaiden.app.ussd.FlowKind
import com.chalaiden.app.ussd.History
import com.chalaiden.app.ussd.Transaction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Every transaction made through Chalaiden that bKash confirmed, newest first, under a heading per day.
 * A tap opens it as its result was shown, with the receipt to share again.
 */
@Composable
fun HistoryScreen(items: List<Transaction>, onOpen: (Transaction) -> Unit, onClear: () -> Unit, onBack: () -> Unit) {
    val t = tokens
    var confirmClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(t.bg).systemBarsPadding()) {
        TopBar("History", onBack)
        if (items.isEmpty()) {
            // A little above the middle, as the result screens sit, not hung from the top over an empty page.
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = BiasAlignment(-1f, -0.3f)) {
                Column {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(t.surface), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.History, contentDescription = null, tint = t.ink, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("Nothing here yet", style = Type.display, color = t.ink)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Payments, money sent, cash outs and recharges you make with Chalaiden show up here once bKash or Nagad confirms them.",
                        style = Type.body, color = t.inkSoft,
                    )
                }
            }
            return@Column
        }
        val now = remember { System.currentTimeMillis() }
        val days = remember(items) { items.groupBy { dayOf(it.at) } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            // The oldest go once the list is full: said first, so someone after an old receipt knows before scrolling.
            if (items.size >= History.LIMIT) item(key = "cap") {
                Text(
                    "Only the latest ${History.LIMIT} are kept on this phone.", style = Type.label, color = t.inkSoft,
                    modifier = Modifier.padding(start = 8.dp, top = 12.dp),
                )
            }
            days.forEach { (day, rows) ->
                item(key = "day-$day") {
                    Text(
                        dayLabel(rows.first().at, now), style = Type.label, color = t.inkSoft,
                        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
                    )
                }
                // Position as well: two entries without a TrxID could share a time, and keys must be unique.
                itemsIndexed(rows, key = { i, tx -> "$day-$i-${tx.at}-${tx.trxId}" }) { _, tx -> TransactionRow(tx) { onOpen(tx) } }
            }
            item(key = "clear") {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                    TextAction("Clear history", color = t.inkSoft) { confirmClear = true }
                }
            }
        }
    }
    if (confirmClear) ChoiceSheet(
        art = null,
        title = "Clear history?",
        body = "This removes the list from this phone. Your transactions aren't affected, and bKash and Nagad keep their own records of them.",
        primary = "Clear" to { confirmClear = false; onClear() },
        secondary = "Keep" to { confirmClear = false },
        onDismiss = { confirmClear = false },
    )
}

/** What it was on the left, over who it went to; how much on the right, over when. Read out as one line. */
@Composable
private fun TransactionRow(tx: Transaction, onClick: () -> Unit) {
    val t = tokens
    val press = remember { MutableInteractionSource() }
    val amount = "%,d".format(tx.amount.toLongOrNull() ?: 0)
    val number = spaced(tx.number, tx.groups ?: PhoneGroups)
    val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(tx.at))
    val to = tx.operator?.let { "$number, ${it.label}" } ?: number
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressScale(press, 0.98f).clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = press, indication = LocalIndication.current, role = Role.Button, onClickLabel = "Open receipt", onClick = onClick)
            .clearAndSetSemantics { contentDescription = "${titleFor(tx)}, $amount taka, $to, $time" }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(t.surface), contentAlignment = Alignment.Center) {
            Icon(iconFor(tx.kind), contentDescription = null, tint = t.ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${titleFor(tx)} · ${tx.provider.label}", style = Type.body, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The number alone on its line, so it never wraps at a normal text size; a recharge's operator under it.
            Text(number, style = Type.label, color = t.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
            tx.operator?.let { Text(it.label, style = Type.label, color = t.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$amount TK", style = Type.body.copy(fontFeatureSettings = "tnum"), color = t.ink, maxLines = 1)
            Text(time, style = Type.label, color = t.inkSoft, maxLines = 1)
        }
    }
}

private fun iconFor(kind: FlowKind) = when (kind) {
    FlowKind.Payment -> AppIcons.Scan
    FlowKind.SendMoney -> AppIcons.Send
    FlowKind.CashOut -> AppIcons.CashOut
    FlowKind.Recharge -> AppIcons.Recharge
    FlowKind.Balance -> AppIcons.Taka
}

private fun titleFor(tx: Transaction) = when (tx.kind) {
    FlowKind.Payment -> "Payment"
    FlowKind.SendMoney -> "Sent money"
    FlowKind.CashOut -> "Cash out"
    FlowKind.Recharge -> "Recharge"
    FlowKind.Balance -> "Balance"
}

private fun spaced(number: String, groups: List<Int>): String {
    if (groups.sum() != number.length) return number
    var at = 0
    return groups.joinToString(" ") { n -> number.substring(at, at + n).also { at += n } }
}

private fun dayOf(at: Long): Long = Calendar.getInstance().run {
    timeInMillis = at
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/** "Today", "Yesterday", then "2 Dec" this year and "2 Dec 2025" before it. */
internal fun dayLabel(at: Long, now: Long): String {
    val days = ((dayOf(now) - dayOf(at)) / 86_400_000.0).let(Math::round)
    val sameYear = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR) ==
        Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
    return when (days) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.ENGLISH).format(Date(at))
    }
}
