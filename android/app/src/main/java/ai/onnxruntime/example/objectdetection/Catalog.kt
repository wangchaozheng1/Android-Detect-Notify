package ai.onnxruntime.example.objectdetection

internal const val projectUrl = "https://github.com/wangchaozheng1/Android-Detect-Notify"
internal data class Specialty(
    private val originalName: String, private val nameId: Int, val file: String, private val tipId: Int, val source: String, val revision: String,
    val license: String, val size: String, val classes: Int, val sha: String
) {
    val name get() = localizedName(nameId, originalName)
    val tip get() = tr(tipId)
    val bundled get() = file.replaceFirst("dn-", "opt-")
    val url get() = "$projectUrl/releases/download/models-v1/$file"
    val origin get() = "https://huggingface.co/$source/tree/$revision"
}
internal val catalog = listOf(
    Specialty("水下鱼类", R.string.ui_underwater_fish, "dn-fish.onnx", R.string.ui_for_grayscale_underwater_video_does_not, "akridge/yolo11-fish-detector-grayscale",
        "ee89537a26ba73122c1ca99c58ff23a91b361fda", "agpl-3.0", "10.1 MiB", 1, "afadfaaf185894b4ca53a59c6ab36215f60d7bb66cd029bc6456e205be14a7e1"),
    Specialty("仓储物流", R.string.ui_warehouse_logistics, "dn-freight.onnx", R.string.ui_mount_the_camera_facing_forklifts_pallets, "AllanDai/freightlens-yolo11n-loco",
        "904cac44199276d8e9443d692d9640326ab6c8e0", "agpl-3.0", "10.1 MiB", 5, "3760e6c7dac8016e6bbf3038487281282380d72f22660fc58a5b42329d4370f8"),
    Specialty("国际象棋", R.string.ui_chess, "dn-chess.onnx", R.string.ui_film_from_above_and_choose_a, "Arulsj/chess-piece-detection-yolo11n",
        "a65628ff38f91be2244e6534a283087a6b3a74f4", "apache-2.0", "10.0 MiB", 12, "d2eecaaeeb8ca4608358f2b90b3818336546c3f0b3d0b822134bab5f3d992633"),
    Specialty("服装分类检测", R.string.ui_clothing, "dn-fashion.onnx", R.string.ui_show_tops_trousers_or_dresses_from, "dumbtintin/yolov8n-deepfashion2",
        "fc05ed4886fef17aabb0dac0897831ad97056c4f", "agpl-3.0", "11.7 MiB", 13, "ce279e4de5d757733df8463216a7ba523fee184c79c5f30b949444ce913c6631"),
    Specialty("地面烟蒂", R.string.ui_cigarette_butts, "dn-litter.onnx", R.string.ui_film_close_to_the_ground_avoid, "lojony/yolo11n-cigarette-butt-detector",
        "2726f3cab27a9440c5c3c8aacc9071cf86be3e36", "agpl-3.0", "10.2 MiB", 1, "30af3b031f9e1160dd49c712bb3b0c17ec62380d066a7f2e2dea5e1fbe3f1ab1"),
    Specialty("车辆外观损伤", R.string.ui_vehicle_damage, "dn-damage.onnx", R.string.ui_close_ups_of_dents_or_lights, "sosa123454321/cekicin-damage-yolo11n-onnx",
        "d1b028c3b7d7512d8da77497f283177bdb2cb86d", "agpl-3.0", "10.1 MiB", 14, "0ff1edfd86ffb03b89de0bd5b4be1f81f83096ae1efec2ea24708dde7077f9ee"),
    Specialty("路面坑洞与井盖", R.string.ui_potholes_and_manholes, "dn-road.onnx", R.string.ui_use_a_fixed_camera_do_not, "tahaUgan/pothole-yolo11n",
        "5cc2892b1366ca3c70d4ef4b13f1a940dddb2cc5", "cc-by-4.0", "10.0 MiB", 2, "c91b4211d06c915ae94519de9def87461703d612569d3ce239bf69bd7baa8c26"),
    Specialty("文字区域", R.string.ui_text_regions, "dn-text.onnx", R.string.ui_finds_text_boxes_without_reading_the, "RyanBours/yolo11n-text",
        "eccb7d5311561631c66c984398268efe2230e360", "apache-2.0", "10.1 MiB", 1, "d45dbf97e0e68bd5ddfd8d3552f21944ca23ba347c50b77bc31b7879ef5a2c58"),
    Specialty("林地巡看", R.string.ui_forest_watch, "dn-forest.onnx", R.string.ui_helps_spot_people_vehicles_and_animals, "sanjeevafk/vanrakshak-forest-yolov8n",
        "94a9e8ac5391044eef54b2a8911fe6bf94057be9", "apache-2.0", "11.7 MiB", 6, "f2d89a656d7bfd34af6392b9965907b8e188e6bb619ecc5f09ebab99f30961d1"),
    Specialty("PCB 缺陷", R.string.ui_pcb_defects, "dn-pcb.onnx", R.string.ui_inspect_close_ups_for_missing_holes, "kenantabak/yolo11s-pcb-defect-inspection-6class-tr",
        "088d78be8b0a03c2676a87d9661186b3dc10619f", "cc-by-4.0", "36.0 MiB", 6, "3b7379856e44c08c7e69a5afea1b4dec9420bd9cee872681d1e7113c82c74ccf"),
    Specialty("机坪地勤", R.string.ui_airport_apron, "dn-apron.onnx", R.string.ui_identify_baggage_carts_and_other_ground, "kenantabak/yolo11s-airport-apron-ground-vehicles-tr",
        "7fef486526f9f0f4186652fc218f333d2ae33967", "cc-by-4.0", "36.0 MiB", 10, "fe940a84d3cf4e6e8d3fe73c99fac3df0276ed6b97e478442baa9743426c73f6"),
    Specialty("仓库托盘", R.string.ui_warehouse_pallets, "dn-pallet.onnx", R.string.ui_for_whole_pallets_keep_them_in, "EFFGRP/yolov11n-warehouse-pallets-640",
        "3772ca4ed77679ef538e197440f8c44429be11d3", "agpl-3.0", "10.1 MiB", 1, "7dd846151778a8ad4d976c6e97304c96a66c1641544dd82b0ab6c0b15af992e1"),
    Specialty("手语指式字母", R.string.ui_chinese_fingerspelling, "dn-gesture.onnx", R.string.ui_practice_static_letters_with_one_hand, "tigerhhzz/chinese-sign-language-tigerhhzz-yolo11s",
        "a3703a62204ffc76a1e70d20a093aecddf8ef90e", "apache-2.0", "36.2 MiB", 30, "5f189e0b7e4dd70ff01fe19be595ad94e0d9f2ed232e298bd379423af6e2cf17")
)
