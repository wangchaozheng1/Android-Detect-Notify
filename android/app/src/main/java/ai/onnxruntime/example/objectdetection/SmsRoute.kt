package ai.onnxruntime.example.objectdetection

internal data class LineChoice(val id: Int, val slot: Int, val carrier: String, val phone: String) {
    val title get() = "SIM ${slot + 1} · $carrier · ${maskNumber(phone)}"
}

internal fun domesticNumber(input: String): String {
    val digits = input.trim().replace(" ", "").replace("-", "").removePrefix("+86")
    return digits.takeIf { Regex("1[3-9][0-9]{9}").matches(it) }.orEmpty()
}

internal fun maskNumber(input: String): String {
    val n = domesticNumber(input)
    return if (n.isEmpty()) tr(R.string.ui_unknown_number) else n.take(3) + "****" + n.takeLast(4)
}

internal fun suggestRoute(lines: List<LineChoice>, current: Options): Options {
    if (current.simId >= 0) return current
    val sender = lines.singleOrNull { it.phone.startsWith("189") } ?: return current
    val other = lines.singleOrNull { it.id != sender.id }
    return current.copy(simId = sender.id, recipient = current.recipient.ifBlank { other?.phone.orEmpty() })
}

internal fun smsRouteError(o: Options, lines: List<LineChoice>): String? {
    val line = lines.singleOrNull { it.id == o.simId && it.id >= 0 } ?: return tr(R.string.ui_choose_an_active_sim)
    val dest = domesticNumber(o.recipient)
    if (dest.isEmpty()) return tr(R.string.ui_enter_an_11_digit_mainland_china)
    if (dest == domesticNumber(line.phone)) return tr(R.string.ui_recipient_must_differ_from_sender)
    return null
}

internal fun smsBody(message: String): String {
    val short = message.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ").take(48).trimEnd { it.isHighSurrogate() }
    return tr(R.string.ui_onnx, short)
}
