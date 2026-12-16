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
    return if (n.isEmpty()) "号码未知" else n.take(3) + "****" + n.takeLast(4)
}

internal fun suggestRoute(lines: List<LineChoice>, current: Options): Options {
    if (current.simId >= 0) return current
    val sender = lines.singleOrNull { it.phone.startsWith("189") } ?: return current
    val other = lines.singleOrNull { it.id != sender.id }
    return current.copy(simId = sender.id, recipient = current.recipient.ifBlank { other?.phone.orEmpty() })
}

internal fun smsRouteError(o: Options, lines: List<LineChoice>): String? {
    val line = lines.singleOrNull { it.id == o.simId && it.id >= 0 } ?: return "请选择可用发信卡"
    val dest = domesticNumber(o.recipient)
    if (dest.isEmpty()) return "请输入 11 位国内手机号"
    if (dest == domesticNumber(line.phone)) return "收件号码不能与发信卡相同"
    return null
}

internal fun smsBody(message: String): String {
    val short = message.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ").take(48).trimEnd { it.isHighSurrogate() }
    return "【ONNX视觉】$short"
}
