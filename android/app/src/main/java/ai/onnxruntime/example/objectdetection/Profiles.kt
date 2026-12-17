package ai.onnxruntime.example.objectdetection

internal val tiers = listOf("低功耗极速", "均衡", "高准确率")
internal val engines = linkedMapOf(
    "GPU" to "优先推荐 · 图形处理器允许半精度，适合实时检测。",
    "GPU32" to "保留单精度，减少舍入误差，耗时通常略高。识别率取决于画面。",
    "CPU" to "通用处理器 · 无需 GPU 驱动。均衡档用混合精度，高准确率档用原始权重。",
    "XNNPACK" to "针对移动 CPU 优化，速度取决于模型与设备。",
    "NNAPI" to "实验选项 · 交给系统驱动分配。本机曾使用参考实现，建议优先选 GPU。"
)
internal fun String.modelTitle() = substringAfter('-').substringAfter('-')
    .removeSuffix(".onnx").removeSuffix(".ort")
internal val Options.sceneTitle: String get() = when {
    fishing -> "钓鱼看漂"
    file in specialties -> specialties.getValue(file).name
    file !in presets -> file.modelTitle()
    else -> scenes.firstOrNull { it.title == scene && it.target == target }?.title ?: "通用检测"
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
internal val Options.reportName get() = alertNames[nameKey]?.trim().orEmpty().ifEmpty { target }
internal fun Options.renameTarget(name: String): Options {
    val value = name.filterNot { it.isISOControl() }.take(32)
    return copy(alertNames = if (value.isEmpty()) alertNames - nameKey else alertNames + (nameKey to value))
}

// A raw YOLOv8/11 tensor without names can still be used by index.
internal fun unnamedLabels(shape: LongArray, coco: List<String>): List<String> {
    require(shape.size == 3 && shape[0] == 1L)
    val width = minOf(shape[1], shape[2])
    require(width in 5L..1004L && maxOf(shape[1],shape[2]) > width) { "无法推断类别，请导出带 names 的 raw YOLO" }
    if (width == 84L || width == 85L) return coco
    return List(width.toInt() - 4) { "类别 $it" }
}
