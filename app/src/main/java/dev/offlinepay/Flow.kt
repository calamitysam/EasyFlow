package dev.offlinepay

/** One expected popup: it must match [expect]; [reply] returns what to type, or null to stop. */
class Step(val expect: String, val reply: (String) -> String?)

object Flow {
    private fun matches(text: String, pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)

    /** Finds the number in front of a menu item, e.g. "3. UPI ID" gives "3". */
    private fun option(label: String): (String) -> String? = { text ->
        Regex("(\\d+)\\s*[.):-]?\\s*(?:$label)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
    }

    fun balance() = listOf(Step("balance", option("check\\s*bal")))

    fun pay(to: String, amount: String): List<Step> {
        val phone = to.matches(Regex("\\d{10}"))
        return listOf(
            Step("send money", option("send money")),
            Step(if (phone) "mobile" else "UPI ID", option(if (phone) "mobile" else "UPI ID")),
            Step("enter.*(mobile|UPI)") { to },
            Step("amount") { amount },
            Step("remark") { "1" }
        )
    }

    // A numbered line such as "7. UPI PIN" is a menu item, not the PIN screen.
    fun isPinPrompt(text: String) = text.lines().any { matches(it, "\\bPIN\\b") && !matches(it, "^\\s*\\d+\\s*[.):-]") }
    fun fits(step: Step, text: String) = matches(text.replace('\n', ' '), step.expect)
}
