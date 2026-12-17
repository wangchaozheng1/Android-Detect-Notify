package ai.onnxruntime.example.objectdetection

internal val tiers get() = listOf(tr(R.string.ui_eco), tr(R.string.ui_balanced), tr(R.string.ui_accuracy))
internal val engines get() = linkedMapOf(
    "GPU" to tr(R.string.ui_recommended_for_real_time_allows_half),
    "GPU32" to tr(R.string.ui_single_precision_reduces_rounding_errors_but),
    "CPU" to tr(R.string.ui_no_gpu_driver_required_balanced_uses),
    "XNNPACK" to tr(R.string.ui_optimized_for_mobile_cpus_speed_depends),
    "NNAPI" to tr(R.string.ui_experimental_system_driver_routing_it_may)
)
internal fun String.modelTitle() = substringAfter('-').substringAfter('-')
    .removeSuffix(".onnx").removeSuffix(".ort")
internal val Options.sceneTitle: String get() = when {
    fishing -> localizedName(R.string.ui_fishing_float, "钓鱼看漂")
    file in specialties -> specialties.getValue(file).name
    file !in presets -> file.modelTitle()
    else -> scenes.firstOrNull { it.key == scene && it.target == target }?.title ?: localizedName(R.string.ui_general_detection, "通用检测")
}
internal val Options.tier: Int get() = when {
    eco || file == "swift.onnx" || file == "lite.onnx" -> 0
    provider == "GPU32" || (file == "yolov8n.onnx" && provider == "CPU") -> 2
    else -> 1
}
internal fun Options.profile(index: Int): Options {
    require(index in tiers.indices)
    return copy(file = if (index == 0) "swift.onnx" else "yolov8n.onnx",
        eco = index == 0, hd = index != 0, fishing = false,
        backend = if (index == 2) "GPU32" else "GPU")
}
internal fun Options.engineChoice(name: String): Options {
    require(name in engines)
    if (smallGpuModel) {
        require(name == "GPU" || name == "CPU")
        return copy(backend = name)
    }
    val half = name == "CPU" && tier != 2
    return copy(backend = name, file = if (half) "hd640.onnx" else "yolov8n.onnx", eco = false,
        threads = if (half) 5 else threads)
}
internal fun Options.selectFile(name: String) = copy(file = name, fishing = false, scene = "", armed = false,
    remote = false, sms = false, focus = false, backend = "CPU", minimum = 1, zone = 100, confirm = 3, eco = false)
internal val Options.nameKey get() = (if (file in presets) "coco" else file) + "/" + target
internal val Options.reportName get() = alertNames[nameKey]?.trim().orEmpty().ifEmpty { displayClass(target) }
internal fun Options.renameTarget(name: String): Options {
    val value = name.filterNot { it.isISOControl() }.take(32)
    return copy(alertNames = if (value.isEmpty()) alertNames - nameKey else alertNames + (nameKey to value))
}

// A raw YOLOv8/11 tensor without names can still be used by index.
internal fun unnamedLabels(shape: LongArray, coco: List<String>): List<String> {
    require(shape.size == 3 && shape[0] == 1L)
    val width = minOf(shape[1], shape[2])
    require(width in 5L..1004L && maxOf(shape[1],shape[2]) > width) { tr(R.string.ui_cannot_infer_classes_export_raw_yolo) }
    if (width == 84L || width == 85L) return coco
    return List(width.toInt() - 4) { "类别 $it" }
}

// Keep generated class IDs stable across upgrades and locale changes.
internal fun displayClass(value: String): String {
    val index = value.removePrefix("类别 ").toIntOrNull()
    return if (value.startsWith("类别 ") && index != null) tr(R.string.ui_class, index) else value
}
