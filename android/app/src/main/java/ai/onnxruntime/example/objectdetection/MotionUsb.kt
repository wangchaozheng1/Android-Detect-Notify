package ai.onnxruntime.example.objectdetection

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.*

internal object MotionUsb {
    private fun UsbDevice.motionInterface() = (0 until interfaceCount).map { getInterface(it) }.singleOrNull {
        it.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC && it.interfaceSubclass == 0x44 &&
            it.interfaceProtocol == 1 && it.alternateSetting == 0
    }
    fun devices(manager: UsbManager) = manager.deviceList.values.filter { it.motionInterface() != null }

    fun request(context: Context, manager: UsbManager, device: UsbDevice) {
        val action = Intent(context.packageName + ".MOTION_PERMISSION").setPackage(context.packageName)
        val grant = PendingIntent.getBroadcast(context, device.deviceId, action,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        manager.requestPermission(device, grant)
    }

    fun open(manager: UsbManager, device: UsbDevice): MotionPort {
        check(manager.hasPermission(device)) { tr(R.string.ui_access_denied) }
        val face = requireNotNull(device.motionInterface())
        fun endpoint(direction: Int) = (0 until face.endpointCount).map { face.getEndpoint(it) }.single {
            it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == direction && it.maxPacketSize >= 64
        }
        val input = endpoint(UsbConstants.USB_DIR_IN)
        val output = endpoint(UsbConstants.USB_DIR_OUT)
        val link = requireNotNull(manager.openDevice(device)) { tr(R.string.ui_cannot_open_module) }
        try { check(link.claimInterface(face, false)) { tr(R.string.ui_interface_busy) } }
        catch (e: Exception) { link.close(); throw e }
        return object : MotionPort {
            override fun exchange(request: String): String {
                val bytes = request.toByteArray(Charsets.US_ASCII)
                check(link.bulkTransfer(output, bytes, bytes.size, 150) == bytes.size) { tr(R.string.ui_send_failed) }
                val ack = ByteArray(64)
                val count = link.bulkTransfer(input, ack, ack.size, 200)
                check(count > 0) { tr(R.string.ui_response_timed_out) }
                return String(ack, 0, count, Charsets.US_ASCII)
            }
            override fun close() {
                try { link.releaseInterface(face) } finally { link.close() }
            }
        }
    }
}
