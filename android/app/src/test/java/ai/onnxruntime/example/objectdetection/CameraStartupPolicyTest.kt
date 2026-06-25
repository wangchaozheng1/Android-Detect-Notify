package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStartupPolicyTest {
    @Test
    fun emulatorDoesNotAutoStartCamera() {
        val policy = CameraStartupPolicy.fromDevice(
            fingerprint = "google/sdk_gphone16k_x86_64/emu64xa16k",
            model = "sdk_gphone16k_x86_64",
            manufacturer = "Google",
            product = "sdk_gphone16k_x86_64",
            brand = "google",
            hardware = "ranchu"
        )

        assertFalse(policy.autoStartCamera)
    }

    @Test
    fun physicalPhoneAutoStartsCamera() {
        val policy = CameraStartupPolicy.fromDevice(
            fingerprint = "vivo/V2425A/V2425A:15/AP3A.240905.015.A2/compiler06181522:user/release-keys",
            model = "V2425A",
            manufacturer = "vivo",
            product = "PD2429",
            brand = "vivo",
            hardware = "qcom"
        )

        assertTrue(policy.autoStartCamera)
    }
}
