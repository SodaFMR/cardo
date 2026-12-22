package io.github.sodafmr.cardo.assistant

import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.os.Bundle
import io.github.sodafmr.cardo.CardoApp

/**
 * Where the button of a car or a headset arrives. Any app can open it, so it takes nothing from the intent but the
 * action and which Bluetooth device it was, and it can only do what the assistant gesture does: open Cardo and listen.
 */
class VoiceCommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) open(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
        finish()
    }

    private fun open(intent: Intent) {
        val app = application as CardoApp
        when {
            // Home explains how to make Cardo the assistant.
            app.assistant == null -> packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
            intent.action == Intent.ACTION_VOICE_COMMAND -> app.conversation.openFromCar(device(intent))
            else -> app.conversation.openFromButton()
        }
    }

    private fun device(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) else null
}
