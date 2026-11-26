package hu.ha8mz.usbspectrometer.usb

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler

/**
 * Wraps a Context so that registerReceiver() without flags adds RECEIVER_NOT_EXPORTED on
 * Android 13+. The UVC libraries (USBMonitor) were written before API 33 and would otherwise
 * crash with a SecurityException when registering their permission receiver.
 */
class ReceiverFlagWrapper(base: Context) : ContextWrapper(base) {

    override fun getApplicationContext(): Context {
        // Keep the wrapper active when libraries call context.applicationContext.
        return this
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            super.registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            super.registerReceiver(receiver, filter)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun registerReceiver(
        receiver: BroadcastReceiver?,
        filter: IntentFilter,
        broadcastPermission: String?,
        scheduler: Handler?
    ): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            super.registerReceiver(receiver, filter, broadcastPermission, scheduler, RECEIVER_NOT_EXPORTED)
        } else {
            super.registerReceiver(receiver, filter, broadcastPermission, scheduler)
        }
    }
}
