package com.ekatama.carlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/**
 * Reads the USB receiver of the tyre pressure sensors: a CH340 serial chip at 19200 baud. Everything is reported on the
 * main thread. Only one app can hold the receiver, so the one that came with it must not be running.
 */
class TyreReceiver(private val context: Context, private val onChange: () -> Unit) {
    enum class State { OFF, NO_RECEIVER, UNKNOWN, NOT_ALLOWED, FAILED, SILENT, READING }

    var state = State.OFF
        private set

    /** What is plugged in instead of a receiver this class knows, as "vendor:product". */
    var stranger = ""
        private set

    val tyres = arrayOfNulls<Tyre>(Wheel.entries.size)

    private val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val main = Handler(Looper.getMainLooper())
    private var link: Link? = null
    private var on = false
    private var asked = false

    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                asked = false
                @Suppress("DEPRECATION")
                val gone = i.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                if (gone == null || gone.deviceName == link?.device?.deviceName) hangUp()
            }
            look()
        }
    }

    private val again = Runnable { look() }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun start() {
        if (on) return
        on = true
        asked = false
        listen(true)
        val filter = IntentFilter(ALLOWED).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(events, filter)
        }
        look()
    }

    fun stop() {
        if (!on) return
        on = false
        main.removeCallbacks(again)
        context.unregisterReceiver(events)
        hangUp()
        show(State.OFF)
    }

    /** The user no longer wants it: Android need not offer the launcher for the receiver either. */
    fun forget() {
        stop()
        listen(false)
    }

    private fun listen(yes: Boolean) {
        val want = if (yes) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val name = ComponentName(context, TyrePluggedActivity::class.java)
        val pm = context.packageManager
        if (pm.getComponentEnabledSetting(name) != want) pm.setComponentEnabledSetting(name, want, PackageManager.DONT_KILL_APP)
    }

    private fun show(s: State) {
        state = s
        onChange()
    }

    private fun look() {
        main.removeCallbacks(again)
        if (!on || link != null) return
        val usb = manager
        val all = runCatching { usb?.deviceList?.values }.getOrNull().orEmpty()
        val device = all.firstOrNull { it.vendorId == WCH && it.productId in CH340 }
        if (device == null) {
            // hubs, and what head units have built in, are not worth mentioning
            val other = all.firstOrNull { it.deviceClass != UsbConstants.USB_CLASS_HUB && isSerial(it) }
            stranger = other?.let { "%04x:%04x".format(it.vendorId, it.productId) }.orEmpty()
            show(if (other == null) State.NO_RECEIVER else State.UNKNOWN)
            return
        }
        if (usb == null || !usb.hasPermission(device)) {
            show(State.NOT_ALLOWED)
            ask(device)
            return
        }
        val opened = runCatching { open(usb, device) }.onFailure { Log.w(TAG, "open", it) }.getOrNull()
        link = opened
        if (opened == null) {
            show(State.FAILED)
            main.postDelayed(again, RETRY_MS)
        } else {
            show(State.SILENT)
            opened.run()
        }
    }

    /** Once per time it is plugged in; a "no" is not asked again and again. */
    private fun ask(device: UsbDevice) {
        if (asked) return
        asked = true
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val answer = PendingIntent.getBroadcast(context, 0, Intent(ALLOWED).setPackage(context.packageName), flags)
        runCatching { manager?.requestPermission(device, answer) }.onFailure { Log.w(TAG, "ask", it) }
    }

    /** From the settings: also after an earlier "no". */
    fun retry() {
        asked = false
        look()
    }

    private fun hangUp() {
        link?.close()
        link = null
        tyres.fill(null)
    }

    private fun isSerial(d: UsbDevice) = (0 until d.interfaceCount).any {
        val c = d.getInterface(it).interfaceClass
        c == UsbConstants.USB_CLASS_COMM || c == UsbConstants.USB_CLASS_CDC_DATA || c == UsbConstants.USB_CLASS_VENDOR_SPEC
    }

    private fun open(usb: UsbManager, device: UsbDevice): Link? {
        for (i in 0 until device.interfaceCount) {
            val face = device.getInterface(i)
            val ends = (0 until face.endpointCount).map(face::getEndpoint).filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
            val input = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: continue
            val output = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: continue
            val c = usb.openDevice(device) ?: return null
            if (c.claimInterface(face, true) && setUp(c)) return Link(device, c, input, output)
            c.close()
            return null
        }
        return null
    }

    /** 19200 baud, 8 bits, no parity, one stop bit: the steps every CH340 driver takes. */
    private fun setUp(c: UsbDeviceConnection): Boolean {
        fun set(request: Int, value: Int, index: Int) = c.controlTransfer(0x40, request, value, index, null, 0, 1000) >= 0
        val (high, low) = ch340Speed(BAUD)
        set(0xA1, 0, 0)
        val fast = set(0x9A, 0x1312, high) && set(0x9A, 0x0F2C, low)
        val bits = set(0x9A, 0x2518, 0x00C3)
        set(0xA1, 0x501F, 0xD90A)
        // starting it up may have put the speed back
        val still = set(0x9A, 0x1312, high) && set(0x9A, 0x0F2C, low)
        set(0xA4, 0xFF9F, 0)   // "ready" and "send", active low
        return fast && bits && still
    }

    private inner class Link(
        val device: UsbDevice, private val c: UsbDeviceConnection, private val input: UsbEndpoint, private val output: UsbEndpoint,
    ) {
        @Volatile private var open = true
        private val request = UsbRequest()

        fun run() {
            thread(name = "tyres", isDaemon = true) {
                val got = ArrayList<Pair<Wheel, Tyre>>()
                val frames = TyreFrames { w, t -> got += w to t }
                val buffer = ByteBuffer.allocateDirect(input.maxPacketSize)
                val data = ByteArray(input.maxPacketSize)
                runCatching {
                    // waits without a timeout, so it costs nothing between two messages
                    if (request.initialize(c, input)) {
                        send(TyreFrames.HELLO)
                        while (open) {
                            buffer.clear()
                            @Suppress("DEPRECATION")
                            if (!request.queue(buffer, data.size) || c.requestWait() !== request) break
                            val n = buffer.position()
                            buffer.flip()
                            buffer.get(data, 0, n)
                            if (n == 0 || !frames.feed(data, n)) continue
                            send(TyreFrames.RECEIVED)
                            val news = got.toList()
                            got.clear()
                            if (news.isNotEmpty()) main.post { if (open) take(news) }
                        }
                    }
                }.onFailure { Log.w(TAG, "read", it) }
                runCatching { request.close() }
                runCatching { c.close() }
                main.post { if (link === this) lost() }
            }
        }

        private fun send(f: ByteArray) = c.bulkTransfer(output, f, f.size, 200)

        fun close() {
            open = false
            runCatching { request.cancel() }
        }
    }

    private fun take(news: List<Pair<Wheel, Tyre>>) {
        var changed = state != State.READING
        for ((w, t) in news) {
            if (tyres[w.ordinal] == t) continue
            tyres[w.ordinal] = t
            changed = true
        }
        if (changed) show(State.READING)
    }

    /** The connection broke off by itself: unplugged, or the head unit went to sleep. */
    private fun lost() {
        hangUp()
        show(State.FAILED)
        if (on) main.postDelayed(again, RETRY_MS)
    }

    companion object {
        private const val TAG = "Tyres"
        private const val ALLOWED = "com.ekatama.carlauncher.USB_ALLOWED"
        private const val WCH = 0x1A86
        private val CH340 = setOf(0x7523, 0x5523)
        private const val BAUD = 19200
        private const val RETRY_MS = 10_000L

        /** The two register values for a speed. */
        fun ch340Speed(baud: Int): Pair<Int, Int> {
            var factor = 1532620800L / baud
            var divisor = 3
            while (factor > 0xFFF0 && divisor > 0) {
                factor = factor shr 3
                divisor--
            }
            val f = (0x10000 - factor).toInt()
            return (f and 0xFF00 or divisor or 0x80) to (f and 0xFF)
        }
    }
}

/**
 * Only there so Android can offer "always open with AirCarLauncher" for the receiver. That gives the permission by itself
 * every time the head unit starts. It shows nothing, and is switched on only while the USB sensors are chosen.
 */
class TyrePluggedActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        finish()
    }
}
