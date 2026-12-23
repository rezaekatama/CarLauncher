package com.ekatama.carlauncher

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyManager

/** Bluetooth / mobile / Wi-Fi state for the status row; null means "not there, hide the icon". */
data class Status(val bluetooth: Boolean = false, val signal: Int? = null, val wifi: Int? = null)

@Suppress("DEPRECATION") // the replacements need API 31+ or extra permissions
class StatusMonitor(private val context: Context, private val onChange: (Status) -> Unit) {
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val phone = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private var status = Status()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = refresh()
    }
    private val signals = object : PhoneStateListener() {
        override fun onSignalStrengthsChanged(s: SignalStrength) {
            val level = when {
                phone?.simState != TelephonyManager.SIM_STATE_READY -> null
                else -> s.level
            }
            push(status.copy(signal = level))
        }
    }

    fun start() {
        val f = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED) else context.registerReceiver(receiver, f)
        runCatching { phone?.listen(signals, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS) }
        refresh()
    }

    fun stop() {
        context.unregisterReceiver(receiver)
        runCatching { phone?.listen(signals, PhoneStateListener.LISTEN_NONE) }
    }

    private fun refresh() {
        val bt = runCatching { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true }.getOrDefault(false)
        val level = runCatching {
            val info = wifi?.takeIf { it.isWifiEnabled }?.connectionInfo
            if (info == null || info.networkId == -1 && info.rssi <= -127) null else WifiManager.calculateSignalLevel(info.rssi, 5)
        }.getOrNull()
        push(status.copy(bluetooth = bt, wifi = level))
    }

    private fun push(s: Status) {
        status = s
        onChange(s)
    }
}
