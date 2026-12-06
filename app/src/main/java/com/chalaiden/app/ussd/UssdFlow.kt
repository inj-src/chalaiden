package com.chalaiden.app.ussd

/** Supported mobile financial services and their USSD shortcodes and PIN lengths. */
enum class Provider(
    val label: String,
    val code: String,
    val pinLength: Int,
) {
    Bkash("bKash", "*247#", 5),
    Nagad("Nagad", "*167#", 4),
}

/** One exchange in a USSD session (`*247#` for bKash, `*167#` for Nagad), in the order the menu asks for it. */
sealed interface Step {
    /**
     * Pick a menu entry by its label, so a reordered menu still works. [match]: a looser test for a label
     * worded differently over time ("Cirkle (Airtel)", "GP"). [optional]: asked only sometimes; when the menu
     * doesn't offer it, the step is skipped and the same screen goes to the next step.
     */
    data class Pick(val label: String, val match: Regex? = null, val optional: Boolean = false) : Step

    /**
     * Answer a prompt whose last line matches [prompt]. [optional]: asked only by some flows (e.g. Nagad's
     * counter number); when the current prompt doesn't match, skip it and try the next step on the same screen.
     */
    data class Answer(val prompt: Regex, val value: String, val describe: String, val optional: Boolean = false) : Step

    /** The confirmation screen ending in a PIN prompt. The user takes over here. */
    data object Pin : Step
}

enum class FlowKind { Payment, SendMoney, CashOut, Balance, Recharge }

/**
 * The operators Mobile Recharge menus list: Robi, Cirkle (Airtel), Banglalink, Grameenphone (GP), Teletalk.
 * [prefixes]: who a number belongs to unless it was moved to another operator. [whichNumber]: the menu asks
 * "1. My Number / 2. Enter Other Number" after Prepaid (seen on Airtel).
 */
enum class Operator(
    val label: String,
    val match: Regex,
    val prefixes: List<String>,
    /** MCC-MNC, as [Sim.network] has it. */
    val network: String,
    val whichNumber: Boolean = false,
) {
    Grameenphone("Grameenphone", Regex("grameen|\\bgp\\b", RegexOption.IGNORE_CASE), listOf("013", "017"), "47001"),
    Robi("Robi", Regex("^robi", RegexOption.IGNORE_CASE), listOf("018"), "47002", whichNumber = true),
    Airtel("Cirkle (Airtel)", Regex("airtel|cirkle", RegexOption.IGNORE_CASE), listOf("016"), "47007", whichNumber = true),
    Banglalink("Banglalink", Regex("banglalink", RegexOption.IGNORE_CASE), listOf("019", "014"), "47003"),
    Teletalk("Teletalk", Regex("teletalk", RegexOption.IGNORE_CASE), listOf("015"), "47004");

    companion object {
        /** By the number's prefix; a number moved to another operator keeps its old prefix, so this is a guess. */
        fun forNumber(number: String): Operator? = entries.firstOrNull { op -> op.prefixes.any { number.startsWith(it) } }

        /** By a SIM's carrier name as Android reports it ("Grameenphone", "Robi Axiata", "Airtel"…). */
        fun forCarrier(name: String): Operator? = entries.firstOrNull { it.match.containsMatchIn(name.trim()) }

        /** A SIM's operator: by its network code, which is fixed, else by the name the phone shows. */
        fun forSim(sim: Sim): Operator? = entries.firstOrNull { it.network == sim.network } ?: forCarrier(sim.carrier)
    }
}

data class UssdFlow(
    val kind: FlowKind,
    val steps: List<Step>,
    val recipient: String? = null,
    val amount: String? = null,
    val reference: String? = null,
    /** How the shop's card groups [recipient]'s digits (e.g. 5-3-3), for display only; null for the usual 3-4-4. */
    val groups: List<Int>? = null,
    /** A recharge's operator and whether the line is postpaid. */
    val operator: Operator? = null,
    val postpaid: Boolean = false,
    val provider: Provider = Provider.Bkash,
)

object Flows {
    const val CODE = "*247#"

    /**
     * Sent when the user leaves the reference empty (required by the menu), and hidden wherever echoed.
     * Fixed, so it can be recognised; short, letters and digits only, because menus reject symbols
     * ("<no-reference>" came back invalid); and it says where the payment came from.
     */
    const val DEFAULT_REFERENCE = "ChalaiDen"

    /**
     * Characters USSD menus take in a reference and `input text` can type: ASCII letters, digits and
     * spaces. Anything else is dropped as the user types.
     */
    fun cleanReference(input: String): String =
        input.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == ' ' }.trimStart().take(20)

    /** True for the placeholder above, however the menu echoes it back. */
    fun isDefaultReference(value: String?): Boolean = value?.trim().equals(DEFAULT_REFERENCE, ignoreCase = true)

    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    /** "Enter Amount:" or a bare "Amount:", but not "Invalid amount" or a "Fixed Amount" menu line. */
    private val NAGAD_AMOUNT = rx("""^\s*(?:enter\s+(?:the\s+)?)?amount\b""")

    fun payment(merchant: String, amount: String, reference: String?, provider: Provider = Provider.Bkash): UssdFlow {
        val ref = reference?.takeIf { it.isNotBlank() } ?: DEFAULT_REFERENCE
        val steps = when (provider) {
            Provider.Bkash -> listOf(
                Step.Pick("Payment"),
                Step.Answer(rx("merchant.*account no"), merchant, "Entering shop number"),
                Step.Answer(rx("enter amount"), amount, "Entering amount"),
                Step.Answer(rx("enter reference"), ref, "Adding reference"),
                Step.Pin,
            )
            Provider.Nagad -> listOf(
                Step.Pick("Payment"),
                Step.Answer(rx("merchant.*(?:account|a/c|number|no)"), merchant, "Entering shop number"),
                Step.Answer(NAGAD_AMOUNT, amount, "Entering amount"),
                // Nagad asks single-counter shops' payers for a counter too; 1 is the only one such a shop has.
                Step.Answer(rx("counter"), "1", "Entering counter 1", optional = true),
                Step.Answer(rx("reference"), ref, "Adding reference", optional = true),
                Step.Pin,
            )
        }
        return UssdFlow(
            kind = FlowKind.Payment,
            steps = steps,
            recipient = merchant, amount = amount, reference = ref, provider = provider,
        )
    }

    fun sendMoney(receiver: String, amount: String, reference: String?, provider: Provider = Provider.Bkash): UssdFlow {
        val ref = reference?.takeIf { it.isNotBlank() } ?: DEFAULT_REFERENCE
        val steps = when (provider) {
            Provider.Bkash -> listOf(
                Step.Pick("Send Money"),
                Step.Answer(rx("receiver.*account no"), receiver, "Entering receiver number"),
                Step.Answer(rx("enter amount"), amount, "Entering amount"),
                Step.Answer(rx("enter reference"), ref, "Adding reference"),
                Step.Pin,
            )
            Provider.Nagad -> listOf(
                Step.Pick("Send Money"),
                Step.Answer(rx("receiver.*(?:account|a/c|number|no)"), receiver, "Entering receiver number"),
                Step.Answer(NAGAD_AMOUNT, amount, "Entering amount"),
                Step.Answer(rx("reference"), ref, "Adding reference", optional = true),
                Step.Pin,
            )
        }
        return UssdFlow(
            kind = FlowKind.SendMoney,
            steps = steps,
            recipient = receiver, amount = amount, reference = ref, provider = provider,
        )
    }

    /** Cash out at an agent/uddokta. */
    fun cashOut(agent: String, amount: String, provider: Provider = Provider.Bkash): UssdFlow {
        val steps = when (provider) {
            Provider.Bkash -> listOf(
                Step.Pick("Cash Out"),
                Step.Pick("From Agent"),
                Step.Answer(rx("agent.*account no"), agent, "Entering agent number"),
                Step.Answer(rx("enter amount"), amount, "Entering amount"),
                Step.Pin,
            )
            Provider.Nagad -> listOf(
                Step.Pick("Cash Out"),
                Step.Pick("From Uddokta", match = rx("^(?:from\\s+)?(?:uddokta|agent)\\b"), optional = true),
                Step.Answer(rx("(?:uddokta|agent).*(?:account|a/c|number|no)"), agent, "Entering agent number"),
                Step.Answer(NAGAD_AMOUNT, amount, "Entering amount"),
                Step.Pin,
            )
        }
        return UssdFlow(
            kind = FlowKind.CashOut,
            steps = steps,
            recipient = agent, amount = amount, provider = provider,
        )
    }

    /** Mobile recharge across bKash and Nagad menus. */
    fun recharge(
        number: String,
        amount: String,
        operator: Operator,
        postpaid: Boolean,
        provider: Provider = Provider.Bkash,
    ): UssdFlow = UssdFlow(
        kind = FlowKind.Recharge,
        steps = listOf(
            Step.Pick("Mobile Recharge"),
            Step.Pick(operator.label, match = operator.match),
            Step.Pick(if (postpaid) "Postpaid" else "Prepaid"),
            Step.Pick("Enter Other Number", optional = true),
            Step.Answer(rx("mobile no|mobile number|number"), number, "Entering mobile number"),
            Step.Answer(rx("amount"), amount, "Entering amount"),
            Step.Pin,
        ),
        recipient = number, amount = amount, operator = operator, postpaid = postpaid, provider = provider,
    )

    fun balance(provider: Provider = Provider.Bkash): UssdFlow {
        val steps = when (provider) {
            Provider.Bkash -> listOf(
                Step.Pick("My bKash"),
                Step.Pick("Check Balance"),
                Step.Pin,
            )
            Provider.Nagad -> listOf(
                Step.Pick("My Nagad"),
                Step.Pick("Balance Enquiry", match = rx("balance")),
                Step.Pin,
            )
        }
        return UssdFlow(kind = FlowKind.Balance, steps = steps, provider = provider)
    }
}
