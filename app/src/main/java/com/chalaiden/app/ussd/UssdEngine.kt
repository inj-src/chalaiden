package com.chalaiden.app.ussd

/** What the driver reads from the phone app's USSD window. */
sealed interface Dialog {
    /** A message with a reply box. */
    data class Prompt(val text: String) : Dialog

    /** A message with only OK/Cancel, so the session has ended. */
    data class Notice(val text: String) : Dialog

    /** "Running USSD code…" between exchanges. */
    data object Progress : Dialog
}

sealed interface Action {
    /**
     * [to]: the exact prompt this answers. Set for the PIN, which goes in from the PIN pad some time
     * after its summary was checked; the driver refuses to type it unless that prompt is still showing.
     */
    data class Reply(val text: String, val to: String? = null) : Action
    data object Cancel : Action
    data object Dismiss : Action
    data object None : Action
}

sealed interface Outcome {
    data class Success(val message: String, val trxId: String?) : Outcome
    /** [menuMissing]: bKash answered with something other than its main menu, e.g. a leftover prompt. */
    /** [fromBkash]: [message] is bKash's own reply; false when it is Chalaiden's account of what happened. */
    data class Failed(val message: String, val pinSent: Boolean, val menuMissing: Boolean = false, val fromBkash: Boolean = true) : Outcome
    data class Unknown(val message: String) : Outcome
    data object Cancelled : Outcome
}

sealed interface RunState {
    /** Details and PIN entry on Chalaiden's screen; nothing dialled yet. */
    data object Ready : RunState
    data class Working(val stepIndex: Int, val label: String) : RunState

    /**
     * bKash's confirmation is up and waits for the PIN. [feeToConfirm]: the PIN was entered up front,
     * but bKash added a fee the user hasn't seen, so it waits for one more go-ahead.
     */
    data class AwaitingPin(
        val details: List<Pair<String, String>>,
        val sinceMillis: Long,
        val feeToConfirm: String? = null,
    ) : RunState
    data object Confirming : RunState
    data class Finished(val outcome: Outcome) : RunState
}

/**
 * Drives one `*247#` session. Pure logic: it is fed dialogs and returns what to do with them.
 *
 * Safety rule: before the PIN is sent any mismatch cancels the session (no money can move).
 * After the PIN is sent nothing is ever answered automatically again.
 */
class UssdEngine(val flow: UssdFlow, private val clock: () -> Long = System::currentTimeMillis) {
    private val service get() = flow.provider.label

    var state: RunState = RunState.Working(0, "Opening ${flow.provider.label} menu")
        private set

    private var lastHandled: Dialog? = null

    /** The confirmation prompt the PIN answered; it can linger on screen after the PIN is sent. */
    private var pinPrompt: String? = null
    private var resumeDeclines = 0

    /** Entered before bKash asked for it; sent only once bKash's summary matches the flow. Wiped once used. */
    private var pin: String? = null

    /** Prompts already answered. OxygenOS keeps the previous dialog around for a moment; seeing it again is not a new question. */
    private val answered = mutableSetOf<String>()

    /** When the state last moved, for spotting a stalled session. */
    var lastChangeAt: Long = clock()
        private set

    fun onDialog(dialog: Dialog): Action {
        if (dialog is Dialog.Progress) {
            lastHandled = null
            return Action.None
        }
        // Content-changed events repeat the same dialog many times; act once per dialog.
        if (dialog == lastHandled) return Action.None
        lastHandled = dialog

        if (dialog is Dialog.Prompt && dialog.text in answered && state is RunState.Working) return Action.None

        return when (val s = state) {
            is RunState.Working -> advance(s.stepIndex, dialog).also { if (it is Action.Reply) answered += dialog.textOrEmpty() }
            is RunState.AwaitingPin -> {
                // A new dialog while we wait for the PIN means the service dropped the session.
                finish(textOf(dialog).let { Outcome.Failed(it.ifBlank { "$service's menu timed out." }, pinSent = false, fromBkash = it.isNotBlank()) })
                if (dialog is Dialog.Prompt) Action.Cancel else Action.Dismiss
            }
            RunState.Confirming -> {
                if (dialog is Dialog.Prompt && dialog.text == pinPrompt) return Action.None
                finish(Outcomes.classify(flow.kind, textOf(dialog), flow.provider))
                if (dialog is Dialog.Prompt) Action.Cancel else Action.Dismiss
            }
            is RunState.Finished -> if (dialog is Dialog.Prompt) Action.Cancel else Action.Dismiss
            RunState.Ready -> Action.None // an engine starts at Working; Ready is the session's
        }
    }

    fun submitPin(pin: String): Action {
        if (state !is RunState.AwaitingPin) return Action.None
        this.pin = null
        lastChangeAt = clock()
        state = RunState.Confirming
        return Action.Reply(pin, to = pinPrompt)
    }

    /**
     * The PIN, entered before the menu is walked. It goes in by itself when bKash's summary shows the
     * same recipient and amount as the flow; a fee the user hasn't seen holds it back for a go-ahead.
     */
    fun presetPin(pin: String): Action {
        if (state is RunState.Finished || state == RunState.Confirming) return Action.None
        this.pin = pin
        val s = state as? RunState.AwaitingPin ?: return Action.None
        if (s.feeToConfirm != null) return Action.None
        return pinPrompt?.let(::usePresetPin) ?: Action.None
    }

    /** The user saw bKash's fee and still wants to go ahead with the PIN entered earlier. */
    fun confirmFee(): Action {
        val s = state as? RunState.AwaitingPin ?: return Action.None
        val p = pin ?: return Action.None
        if (s.feeToConfirm == null) return Action.None
        return submitPin(p)
    }

    fun cancel(): Action {
        pin = null
        val pinSent = state == RunState.Confirming
        if (state is RunState.Finished) return Action.None
        finish(if (pinSent) Outcome.Unknown("You closed Chalaiden after the PIN was sent.") else Outcome.Cancelled)
        return Action.Cancel
    }

    /** A reply (the PIN included) could not be typed because the USSD field was gone. Nothing reached the service. */
    fun onReplyUndelivered() {
        if (state is RunState.Finished) return
        finish(Outcome.Failed("$service closed the menu before Chalaiden could answer. Nothing was sent.", pinSent = false, fromBkash = false))
    }

    /** The phone app's window went away without a final message. */
    fun onSessionLost() {
        when (state) {
            is RunState.Working, is RunState.AwaitingPin ->
                finish(Outcome.Failed("$service's menu closed before your PIN was sent.", pinSent = false, fromBkash = false))
            RunState.Confirming ->
                finish(Outcome.Unknown("$service didn't reply after the PIN."))
            is RunState.Finished, RunState.Ready -> Unit
        }
    }

    private fun advance(index: Int, dialog: Dialog): Action {
        val text = textOf(dialog)
        if (dialog !is Dialog.Prompt) {
            finish(Outcome.Failed(text, pinSent = false))
            return Action.Dismiss
        }
        // bKash remembers a half-finished session and offers to resume it before the menu.
        // Always decline: resuming would land us at an unknown step of a money flow.
        if (index == 0 && Prompt.isResumeOffer(text) && resumeDeclines < 2) {
            val no = Prompt.optionFor(text, "No") ?: return mismatch(text, menuMissing = true)
            resumeDeclines++
            lastChangeAt = clock()
            return Action.Reply(no)
        }
        return when (val step = flow.steps[index]) {
            is Step.Pick -> {
                val option = Prompt.optionFor(text, step.label) ?: step.match?.let { Prompt.optionMatching(text, it) }
                if (option == null && step.optional) {
                    // Not asked this time: the same screen answers the next step.
                    moveTo(index + 1)
                    return advance(index + 1, dialog)
                }
                option ?: return mismatch(text, menuMissing = index == 0)
                moveTo(index + 1)
                Action.Reply(option)
            }
            is Step.Answer -> {
                if (!step.prompt.containsMatchIn(Prompt.lastLine(text))) {
                    if (step.optional) {
                        moveTo(index + 1)
                        return advance(index + 1, dialog)
                    }
                    return mismatch(text)
                }
                moveTo(index + 1)
                Action.Reply(step.value)
            }
            Step.Pin -> {
                if (!Prompt.isPinPrompt(text)) return mismatch(text)
                lastChangeAt = clock()
                pinPrompt = text
                state = RunState.AwaitingPin(Prompt.details(text), clock())
                if (pin != null) usePresetPin(text) else Action.None
            }
        }
    }

    /**
     * Sends the PIN entered up front, but only into a summary that matches: the same recipient and
     * amount as the flow. Anything else cancels (no money moves). A fee holds it for a go-ahead.
     */
    private fun usePresetPin(text: String): Action {
        val p = pin ?: return Action.None
        val details = Prompt.details(text).associate { (k, v) -> k.lowercase() to v }
        flow.recipient?.let { want ->
            // A merchant's name may sit beside its number ("Merchant: Cafe 24", "Account: 0178…"): only fields
            // holding a phone-length number count. At least one must match, and none may disagree.
            val numbers = details.filterKeys { RECIPIENT_KEY.containsMatchIn(it) }.values
                .map { digits(it).orEmpty() }.filter { it.length >= 10 }
            if (numbers.isEmpty() || numbers.any { it != digits(want) }) return mismatch(text)
        }
        flow.amount?.let { want ->
            // An amount that can't be read never matches, not even a summary whose amount can't be read either.
            val wanted = amountOf(want) ?: return mismatch(text)
            if (amountOf(details["amount"]) != wanted) return mismatch(text)
        }
        // A fee Chalaiden can't read is shown too, rather than taken as free.
        // Any fee-like field ("Fee", "Service Charge", "Cash Out Charge"), and the first that isn't zero:
        // "Fee: Tk 0.00" beside "Charge: Tk 5.00" still holds the PIN back.
        val fee = details.filterKeys { FEE_KEY.containsMatchIn(it) && "total" !in it }.values
            .firstOrNull { amountOf(it).let { a -> a == null || a > 0.0 } }
        if (fee != null) {
            state = RunState.AwaitingPin(Prompt.details(text), clock(), feeToConfirm = fee)
            return Action.None
        }
        return submitPin(p)
    }

    /** Summary fields naming who the money goes to (keys lowercased); a reference or counter never counts. */
    private val RECIPIENT_KEY = Regex("""^(?!.*\b(?:ref\w*|counter|trx\w*|txn\w*)\b).*\b(?:to|merchant|receiver|uddokta|agent|account|a/c|number|mobile)\b""")
    private val FEE_KEY = Regex("""\b(?:fee|charge|cost)\b""")

    private fun digits(s: String?) = s?.filter { it.isDigit() }?.takeLast(11)

    /**
     * The one number in an amount ("Tk 1,000.00" -> 1000.0). Anything with more than one ("Tk 10 000")
     * is unreadable rather than guessed, so it can only cancel, never match a different amount.
     */
    private fun amountOf(s: String?): Double? {
        val numbers = Regex("""\d+(?:\.\d+)?""").findAll(s?.replace(",", "") ?: return null).toList()
        return numbers.singleOrNull()?.value?.toDoubleOrNull()
    }

    private fun Dialog.textOrEmpty() = when (this) {
        is Dialog.Prompt -> text
        is Dialog.Notice -> text
        Dialog.Progress -> ""
    }

    private fun moveTo(index: Int) {
        lastChangeAt = clock()
        state = RunState.Working(index, labelFor(index))
    }

    /** A sometimes-asked step takes the next step's words: most menus skip it, so naming it would mislead. */
    private fun labelFor(index: Int): String = when (val step = flow.steps[index]) {
        is Step.Pick -> if (step.optional && index + 1 < flow.steps.size) labelFor(index + 1) else "Choosing ${step.label}"
        is Step.Answer -> if (step.optional && index + 1 < flow.steps.size) labelFor(index + 1) else step.describe
        Step.Pin -> "Waiting for $service to confirm"
    }

    private fun mismatch(text: String, menuMissing: Boolean = false): Action {
        finish(Outcome.Failed(text, pinSent = false, menuMissing = menuMissing))
        return Action.Cancel
    }

    private fun finish(outcome: Outcome) {
        pin = null
        lastChangeAt = clock()
        state = RunState.Finished(outcome)
    }

    private fun textOf(dialog: Dialog) = when (dialog) {
        is Dialog.Prompt -> dialog.text
        is Dialog.Notice -> dialog.text
        Dialog.Progress -> ""
    }
}

object Outcomes {
    /**
     * Reads bKash's reply after the PIN was sent.
     * Misreading a failure as success is the worst case, so anything unrecognised is Unknown.
     */
    fun classify(kind: FlowKind, text: String, provider: Provider = Provider.Bkash): Outcome {
        val trx = Prompt.trxId(text)
        if (trx != null) {
            // bKash only sends a TrxID with a success. Nagad's receipts haven't been seen failing yet, so a
            // TxnID beside failure words and no "successful" is left for the user to check, not shown as paid.
            val doubtful = provider != Provider.Bkash && FAILURE.containsMatchIn(text) && !SUCCESS.containsMatchIn(text)
            return if (doubtful) Outcome.Unknown(text) else Outcome.Success(text, trx)
        }
        if (kind == FlowKind.Balance && Regex("""balance""", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            Regex("""Tk\.?\s*[\d,]+""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        ) return Outcome.Success(text, null)

        // No receipt. bKash's refusals are short sentences ("Cannot pay self.", "Insufficient balance",
        // "Wrong PIN"); too many to list one by one, so they are caught by the words they share. A
        // success always carries a TrxID (checked above), so a match here can't hide one.
        if (FAILURE.containsMatchIn(text)) return Outcome.Failed(text, pinSent = true)
        return Outcome.Unknown(text)
    }

    private val SUCCESS = Regex("""\bsuccess(?:ful(?:ly)?)?\b""", RegexOption.IGNORE_CASE)

    private val FAILURE = Regex(
        """\b(cannot|can'?t|unable|not (?:allowed|permitted|valid|registered|eligible|found|active)|invalid|""" +
            """incorrect|wrong|insufficient|exceed\w*|limit|fail\w*|declined|rejected|blocked|locked|""" +
            """suspended|expired|try again|error|sorry|unsuccessful)\b""",
        RegexOption.IGNORE_CASE,
    )
}
