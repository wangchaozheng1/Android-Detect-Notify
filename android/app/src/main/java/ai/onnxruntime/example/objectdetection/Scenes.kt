package ai.onnxruntime.example.objectdetection

internal data class Scene(
    val title: String, val target: String, val tip: String,
    val threshold: Int, val cooldown: Int, val zone: Int = 100,
    val count: Int = 1, val frames: Int = 3, val eco: Boolean = false, val fine: Boolean = false
) {
    fun apply(old: Options) = old.profile(if (eco) 0 else if (fine) 2 else 1).copy(
        scene = title, target = target,
        fishing = false, armed = true, popup = true, vibrate = true,
        background = false, sms = false, remote = false, focus = true,
        minimum = count, confirm = frames, threshold = threshold, cooldown = cooldown, zone = zone, eco = eco
    )
}

internal val scenes = listOf(
    Scene("门口访客", "person", "对准自家入口，避开公共通道。", 55, 60, 70, frames = 5),
    Scene("猫咪进食", "cat", "食盆放在正中，只提醒猫进入画面。", 45, 90, 60, eco = true),
    Scene("狗狗上沙发", "dog", "镜头正对沙发，缩小区域排除地面。", 50, 60, 60, frames = 5),
    Scene("窗台观鸟", "bird", "固定手机靠近窗台，避免玻璃反光。", 35, 20, fine = true),
    Scene("车位来车", "car", "车位居中，缩小范围避开相邻车位。", 55, 90, 60, frames = 6),
    Scene("自行车入库", "bicycle", "保留完整车轮轮廓。", 45, 45, 80),
    Scene("货车到场", "truck", "正对卸货区，避免车身被遮挡。", 50, 60, 80),
    Scene("双瓶装箱", "bottle", "两瓶分开放置，同时出现才提醒。", 40, 15, 80, count = 2, fine = true),
    Scene("行李转盘", "suitcase", "对准行李出口，不能区分物主。", 45, 15, 60, fine = true),
    Scene("桌面手机", "cell phone", "让手机完整入画，避免屏幕强反光。", 40, 30, 70, fine = true),
    Scene("牧场牛群", "cow", "同时出现三头牛才提示，不累计过往数量。", 45, 60, count = 3, eco = true),
    Scene("池塘来船", "boat", "固定岸边镜头，远处小船优先高准确率档。", 40, 45, fine = true)
)

private val aliases = mapOf("person" to "人访客", "cat" to "猫", "dog" to "狗", "bird" to "鸟",
    "bicycle" to "自行车", "car" to "汽车轿车", "truck" to "货车卡车", "bottle" to "瓶子水瓶",
    "suitcase" to "行李箱", "cell phone" to "手机", "cow" to "牛", "boat" to "船",
    "bus" to "公交车", "cup" to "杯子", "book" to "书", "laptop" to "电脑", "text" to "文字",
    "pothole" to "坑洞", "elephant" to "大象", "pallet" to "托盘", "fire" to "火", "smoke" to "烟")

internal fun searchLabels(labels: List<String>, query: String): List<String> {
    val key = query.trim()
    return labels.filter { it.contains(key, true) || aliases[it.lowercase()]?.contains(key) == true }
}

internal fun Options.matches(box: OverlayDetection, labels: List<String>, w: Int, h: Int): Boolean {
    if (labels.getOrNull(box.classIndex) != target || w <= 0 || h <= 0) return false
    val edge = (100 - zone) / 200f
    return (box.left + box.right) / (2f * w) in edge..(1f - edge) &&
        (box.top + box.bottom) / (2f * h) in edge..(1f - edge)
}

internal fun Options.problem(smsReady: Boolean): String? = when {
    !armed -> null
    !(popup || vibrate || remote || sms) -> "至少选择一种提醒方式"
    remote && !validHook(hook) -> "请填写完整的飞书机器人 Webhook"
    sms && !smsReady -> "请检查短信权限、发信卡和收件号码"
    else -> null
}
