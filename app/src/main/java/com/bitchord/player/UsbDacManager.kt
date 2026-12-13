package com.bitchord.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build

data class DacCapabilities(
    val sampleRates: Set<Int>,
    val bitDepths: Set<Int>,
    val deviceName: String,
)

class UsbDacManager(
    context: Context,
    private val onDeviceChanged: (DacCapabilities?) -> Unit,
) {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(UsbManager::class.java)
    private val repository = DacCapabilityRepository(appContext)
    private val permissionAction = "${appContext.packageName}.USB_PERMISSION"
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.usbDevice() ?: return
            when (intent.action) {
                permissionAction -> if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) publish(device)
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> requestPermission(device)
                UsbManager.ACTION_USB_DEVICE_DETACHED -> onDeviceChanged(null)
            }
        }
    }

    fun start() {
        if (receiverRegistered) return
        repository.invalidateStale()
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(permissionAction)
        }
        if (Build.VERSION.SDK_INT >= 33) appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else @Suppress("DEPRECATION") appContext.registerReceiver(receiver, filter)
        receiverRegistered = true
        usbManager.deviceList.values.firstOrNull { it.hasAudioInterface() }?.let(::requestPermission)
    }

    fun stop() {
        if (receiverRegistered) appContext.unregisterReceiver(receiver)
        receiverRegistered = false
    }

    private fun requestPermission(device: UsbDevice) {
        if (usbManager.hasPermission(device)) loadOrParse(device)
        else {
            val pendingIntent = PendingIntent.getBroadcast(
                appContext, 0, Intent(permissionAction).setPackage(appContext.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            usbManager.requestPermission(device, pendingIntent)
        }
    }

    private fun loadOrParse(device: UsbDevice) {
        repository.findByDevice(device) { cached ->
            if (cached != null) {
                onDeviceChanged(DacCapabilities(cached.supportedSampleRates.toSet(), cached.supportedBitDepths.toSet(), cached.deviceName))
            } else publish(device)
        }
    }

    private fun publish(device: UsbDevice) {
        if (!device.hasAudioInterface()) return
        val connection = usbManager.openDevice(device) ?: return onDeviceChanged(null)
        val rawDescriptors = try { connection.rawDescriptors } finally { connection.close() }
        val capabilities = parseCapabilities(device, rawDescriptors)
        repository.save(DacCapabilityEntity(
            deviceKey = DacCapabilityRepository.key(device.vendorId, device.productId),
            vendorId = device.vendorId,
            productId = device.productId,
            deviceName = capabilities.deviceName,
            uacVersion = 0,
            supportedSampleRates = capabilities.sampleRates.sorted(),
            supportedBitDepths = capabilities.bitDepths.sorted(),
            endpointType = "unknown",
            lastSeenAt = System.currentTimeMillis(),
        ))
        onDeviceChanged(capabilities)
    }

    private fun parseCapabilities(device: UsbDevice, descriptors: ByteArray): DacCapabilities {
        val rates = mutableSetOf<Int>()
        val depths = mutableSetOf<Int>()
        var offset = 0
        while (offset + 2 <= descriptors.size) {
            val length = descriptors[offset].toInt() and 0xff
            if (length < 2 || offset + length > descriptors.size) break
            val type = descriptors[offset + 1].toInt() and 0xff
            // UAC1 Type I Format Type descriptor: bit resolution then discrete 24-bit rates.
            if (type == 0x24 && length >= 8 &&
                (descriptors[offset + 2].toInt() and 0xff) == 0x02 &&
                (descriptors[offset + 3].toInt() and 0xff) == 0x01
            ) {
                depths += descriptors[offset + 6].toInt() and 0xff
                val count = descriptors[offset + 7].toInt() and 0xff
                if (count != 0) for (i in 0 until count) {
                    val p = offset + 8 + i * 3
                    if (p + 2 < offset + length) rates += (descriptors[p].toInt() and 0xff) or
                        ((descriptors[p + 1].toInt() and 0xff) shl 8) or ((descriptors[p + 2].toInt() and 0xff) shl 16)
                }
            }
            offset += length
        }
        return DacCapabilities(rates, depths, device.productName ?: "USB Audio Device")
    }

    private fun UsbDevice.hasAudioInterface() = (0 until interfaceCount).any {
        getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
    }

    private fun Intent.usbDevice(): UsbDevice? = if (Build.VERSION.SDK_INT >= 33)
        getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    else @Suppress("DEPRECATION") getParcelableExtra(UsbManager.EXTRA_DEVICE)
}
