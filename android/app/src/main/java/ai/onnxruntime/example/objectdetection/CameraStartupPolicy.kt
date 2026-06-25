package ai.onnxruntime.example.objectdetection

import android.os.Build

internal data class CameraStartupPolicy(
    val autoStartCamera: Boolean,
    val reason: String
) {
    companion object {
        fun fromCurrentDevice(): CameraStartupPolicy {
            return fromDevice(
                fingerprint = Build.FINGERPRINT.orEmpty(),
                model = Build.MODEL.orEmpty(),
                manufacturer = Build.MANUFACTURER.orEmpty(),
                product = Build.PRODUCT.orEmpty(),
                brand = Build.BRAND.orEmpty(),
                hardware = Build.HARDWARE.orEmpty()
            )
        }

        fun fromDevice(
            fingerprint: String,
            model: String,
            manufacturer: String,
            product: String,
            brand: String,
            hardware: String
        ): CameraStartupPolicy {
            val deviceText = listOf(fingerprint, model, manufacturer, product, brand, hardware)
                .joinToString(separator = " ")
                .lowercase()
            val emulator = listOf(
                "generic",
                "sdk_gphone",
                "emulator",
                "ranchu",
                "goldfish",
                "android sdk built for"
            ).any { marker -> deviceText.contains(marker) }
            return if (emulator) {
                CameraStartupPolicy(
                    autoStartCamera = false,
                    reason = "emulator detected; camera starts manually"
                )
            } else {
                CameraStartupPolicy(
                    autoStartCamera = true,
                    reason = "physical device; camera starts automatically"
                )
            }
        }
    }
}
