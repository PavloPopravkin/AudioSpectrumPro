package com.croscor.audiospectrumpro.audio

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

internal val AudioDeviceInfo.isUsb
    get() = type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_ACCESSORY

private val AudioDeviceInfo.isBuiltInOutput
    get() = type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE ||
        type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE

private val AudioDeviceInfo.isWireless
    get() = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX, AudioDeviceInfo.TYPE_BUS -> true
        else -> false
    }

/** A USB microphone if there is one, else that of the phone. Never one over Bluetooth: it is made for speech only. */
internal fun AudioManager.bestMicrophone(): AudioDeviceInfo? {
    val inputs = getDevices(AudioManager.GET_DEVICES_INPUTS)
    return inputs.firstOrNull { it.isUsb } ?: inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
}

/** Where a sound would go now. Before Android 13 the system does not tell, so this follows its known order. */
private fun AudioManager.currentOutput(): AudioDeviceInfo? {
    if (Build.VERSION.SDK_INT >= 33) getAudioDevicesForAttributes(Loudspeaker.attributes).firstOrNull()?.let { return it }
    val outputs = getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY }
    return outputs.firstOrNull { it.isWireless && it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO && it.type != AudioDeviceInfo.TYPE_REMOTE_SUBMIX }
        ?: outputs.firstOrNull { !it.isBuiltInOutput && !it.isWireless }
        ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
}

internal fun AudioManager.readRoute(microphone: AudioDeviceInfo?, isUnprocessed: Boolean): AudioRoute {
    val output = currentOutput()
    val isBuiltIn = microphone?.isUsb != true
    val address = if (Build.VERSION.SDK_INT >= 28) microphone?.address.orEmpty() else ""
    val id = if (isBuiltIn) "built-in" else "usb:${microphone?.productName}:$address"
    return AudioRoute(
        input = microphone?.productName?.toString().orEmpty(),
        inputID = if (isUnprocessed) id else "$id:processed",
        output = output?.productName?.toString().orEmpty(),
        isBuiltInMicrophone = isBuiltIn,
        isUnprocessed = isUnprocessed,
        isBuiltInSpeaker = output?.isBuiltInOutput ?: true,
        isWirelessOutput = output?.isWireless ?: false,
    )
}
