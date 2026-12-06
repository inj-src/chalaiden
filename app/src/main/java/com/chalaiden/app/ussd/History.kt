package com.chalaiden.app.ussd

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One transaction made through Chalaiden: what bKash confirmed with a TrxID. Enough is kept to draw the same
 * result and receipt again ([flow], [outcome]).
 */
data class Transaction(
    val kind: FlowKind,
    val number: String,
    val amount: String,
    val trxId: String?,
    /** Epoch millis, when the reply came. */
    val at: Long,
    val reference: String? = null,
    val groups: List<Int>? = null,
    val operator: Operator? = null,
    val postpaid: Boolean = false,
    /** The provider's reply, as sent. */
    val message: String = "",
    val provider: Provider = Provider.Bkash,
) {
    val flow: UssdFlow
        get() = UssdFlow(kind, emptyList(), number, amount, reference, groups, operator, postpaid, provider)
    val outcome: Outcome.Success
        get() = Outcome.Success(message, trxId)

    companion object {
        /** Only money that moved and was confirmed: no balances, no failures, nothing Chalaiden couldn't confirm. */
        fun of(flow: UssdFlow, outcome: Outcome, at: Long): Transaction? {
            if (outcome !is Outcome.Success || flow.kind == FlowKind.Balance) return null
            return Transaction(
                flow.kind, flow.recipient ?: return null, flow.amount ?: return null, outcome.trxId, at,
                flow.reference, flow.groups, flow.operator, flow.postpaid, outcome.message, flow.provider,
            )
        }
    }
}

/**
 * Transactions made through Chalaiden, newest first. Kept in a file in the app's own storage, on this phone
 * only: nothing here is sent anywhere, and uninstalling Chalaiden removes it.
 */
object History {
    private val _items = MutableStateFlow<List<Transaction>?>(null)
    /** Null until [load] has read the file. */
    val items: StateFlow<List<Transaction>?> = _items.asStateFlow()

    private fun file(context: Context) = File(context.filesDir, "history.json")

    @Synchronized
    fun load(context: Context): List<Transaction> = _items.value ?: runCatching { decode(file(context).readText()) }
        .getOrDefault(emptyList()).also { _items.value = it }

    /** Kept at most; the oldest go first. Every add rewrites the file, so it stays small. */
    const val LIMIT = 500

    /** Adds [t] unless it's already there (the same TrxID), and saves. */
    @Synchronized
    fun add(context: Context, t: Transaction) {
        val now = load(context)
        if (t.trxId != null && now.any { it.trxId == t.trxId }) return
        save(context, (listOf(t) + now).take(LIMIT))
    }

    @Synchronized
    fun clear(context: Context) = save(context, emptyList())

    /**
     * Shown at once, whether or not the disk takes it: a transaction bKash confirmed is better listed for
     * this session than lost from view. Written aside and moved over, so a crash mid-write can't leave half
     * a file; if the move fails, written in place; a clear that can't write deletes the file instead.
     */
    private fun save(context: Context, list: List<Transaction>) {
        _items.value = list
        val f = file(context)
        val tmp = File(f.path + ".tmp")
        val json = encode(list)
        val saved = runCatching { tmp.writeText(json); tmp.renameTo(f) || run { f.writeText(json); tmp.delete(); true } }
            .getOrDefault(false)
        if (!saved && list.isEmpty()) runCatching { f.delete() }
    }

    internal fun encode(list: List<Transaction>): String = JSONArray(list.map { t ->
        JSONObject()
            .put("kind", t.kind.name)
            .put("number", t.number)
            .put("amount", t.amount)
            .put("trxId", t.trxId)
            .put("at", t.at)
            .put("reference", t.reference)
            .put("groups", t.groups?.let { JSONArray(it) })
            .put("operator", t.operator?.name)
            .put("postpaid", t.postpaid)
            .put("message", t.message)
            .put("provider", t.provider.name)
    }).toString()

    /** Entries that can't be read (a kind or operator renamed since) are skipped, not the whole file. */
    internal fun decode(json: String): List<Transaction> {
        val a = JSONArray(json)
        return (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                fun str(key: String) = o.optString(key).takeIf { o.has(key) && !o.isNull(key) }
                Transaction(
                    kind = FlowKind.valueOf(o.getString("kind")),
                    number = o.getString("number"),
                    amount = o.getString("amount"),
                    trxId = str("trxId"),
                    at = o.getLong("at"),
                    reference = str("reference"),
                    groups = o.optJSONArray("groups")?.let { g -> (0 until g.length()).map(g::getInt) },
                    operator = str("operator")?.let(Operator::valueOf),
                    postpaid = o.optBoolean("postpaid"),
                    message = o.optString("message"),
                    provider = str("provider")?.let(Provider::valueOf) ?: Provider.Bkash,
                )
            }.getOrNull()
        }
    }
}
