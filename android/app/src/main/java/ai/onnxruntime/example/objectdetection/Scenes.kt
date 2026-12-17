package ai.onnxruntime.example.objectdetection

internal data class Scene(
    val key: String, private val titleId: Int, val target: String, private val tipId: Int,
    val threshold: Int, val cooldown: Int, val zone: Int = 100,
    val count: Int = 1, val frames: Int = 3, val eco: Boolean = false, val fine: Boolean = false
) {
    val title get() = localizedName(titleId, key)
    val tip get() = tr(tipId)

    fun apply(old: Options) = old.profile(if (eco) 0 else if (fine) 2 else 1).copy(
        scene = key, target = target,
        fishing = false, armed = true, popup = true, vibrate = true,
        background = false, sms = false, remote = false, focus = true,
        minimum = count, confirm = frames, threshold = threshold, cooldown = cooldown, zone = zone, eco = eco
    )
}

internal val scenes = listOf(
    Scene("门口访客", R.string.ui_door_visitor, "person", R.string.ui_aim_at_your_own_entrance_and, 55, 60, 70, frames = 5),
    Scene("猫咪进食", R.string.ui_cat_at_food_bowl, "cat", R.string.ui_center_the_bowl_alerts_when_a, 45, 90, 60, eco = true),
    Scene("狗狗上沙发", R.string.ui_dog_on_sofa, "dog", R.string.ui_frame_the_sofa_and_crop_out, 50, 60, 60, frames = 5),
    Scene("窗台观鸟", R.string.ui_window_birds, "bird", R.string.ui_mount_near_a_window_and_avoid, 35, 20, fine = true),
    Scene("车位来车", R.string.ui_parking_space, "car", R.string.ui_center_one_space_and_exclude_adjacent, 55, 90, 60, frames = 6),
    Scene("自行车入库", R.string.ui_bike_storage, "bicycle", R.string.ui_keep_both_wheels_in_full_view, 45, 45, 80),
    Scene("货车到场", R.string.ui_truck_arrival, "truck", R.string.ui_face_the_loading_bay_with_an, 50, 60, 80),
    Scene("双瓶装箱", R.string.ui_bottle_pair, "bottle", R.string.ui_separate_the_bottles_both_must_appear, 40, 15, 80, count = 2, fine = true),
    Scene("行李转盘", R.string.ui_baggage_claim, "suitcase", R.string.ui_aim_at_the_belt_exit_cannot, 45, 15, 60, fine = true),
    Scene("桌面手机", R.string.ui_phone_on_desk, "cell phone", R.string.ui_show_the_entire_phone_and_avoid, 40, 30, 70, fine = true),
    Scene("牧场牛群", R.string.ui_cattle, "cow", R.string.ui_requires_three_cows_at_once_counts, 45, 60, count = 3, eco = true),
    Scene("池塘来船", R.string.ui_boat_watch, "boat", R.string.ui_mount_on_shore_use_accuracy_for, 40, 45, fine = true)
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
    !(popup || vibrate || remote || sms) -> tr(R.string.ui_choose_at_least_one_alert_method)
    remote && !validHook(hook) -> tr(R.string.ui_enter_the_full_feishu_bot_webhook)
    sms && !smsReady -> tr(R.string.ui_check_sms_permissions_sim_and_recipient)
    else -> null
}
