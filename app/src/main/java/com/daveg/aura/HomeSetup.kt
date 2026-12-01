package com.daveg.aura

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File

/**
 * One-button Home button setup for Fire TV.
 *
 * Amazon hides third-party accessibility switches, so Aura connects to the device's own
 * ADB service (127.0.0.1:5555) and switches the Home button service on itself. It also grants
 * itself WRITE_SECURE_SETTINGS, so after that it can re-enable the service on its own
 * (e.g. after a Fire OS update) without ADB ever being needed again.
 */
object HomeSetup {
    private const val SERVICE = "com.daveg.aura/com.daveg.aura.HomeGuardService"

    fun isFireTv(ctx: Context): Boolean =
        ctx.packageManager.hasSystemFeature("amazon.hardware.fire_tv") ||
            android.os.Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

    fun guardEnabled(ctx: Context): Boolean {
        val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.equals(SERVICE, ignoreCase = true) }
    }

    private fun canWriteSecure(ctx: Context): Boolean =
        ctx.checkPermission("android.permission.WRITE_SECURE_SETTINGS", android.os.Process.myPid(), android.os.Process.myUid()) ==
            PackageManager.PERMISSION_GRANTED

    private fun adbOn(ctx: Context): Boolean =
        try { Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 } catch (e: Exception) { false }

    private fun servicesValue(ctx: Context): String {
        val cur = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val parts = cur.split(':').filter { it.isNotBlank() && !it.equals(SERVICE, ignoreCase = true) }
        return (parts + SERVICE).joinToString(":")
    }

    /** Quietly switches the service back on if Fire OS turned it off. Needs the one-time setup first. */
    fun ensure(ctx: Context) {
        try {
            if (!Store(ctx).b(K.HOME_OVERRIDE) || guardEnabled(ctx) || !canWriteSecure(ctx)) return
            Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, servicesValue(ctx))
            Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        } catch (e: Throwable) { }
    }

    /** The guided flow. */
    fun start(act: Activity, done: () -> Unit = {}) {
        val st = Store(act)
        if (guardEnabled(act)) {
            st.put(K.HOME_OVERRIDE, true)
            Ui.confirm(act, "Home button is set up ✓", "Pressing Home will bring you back to Aura.", "Great") { done() }
            return
        }
        if (canWriteSecure(act)) {
            st.put(K.HOME_OVERRIDE, true)
            ensure(act)
            finish(act, guardEnabled(act), null, done)
            return
        }
        if (isFireTv(act)) { phoneSetup(act, done); return }
        if (!adbOn(act)) {
            Ui.confirm(
                act, "Step 1 of 2 — switch on ADB debugging",
                "Amazon only lets apps take over the Home button this way. It takes a minute:\n\n" +
                    "1.  Settings → My Fire TV → About\n" +
                    "2.  Press OK on your device name 7 times (until it says you're a developer)\n" +
                    "3.  Back to My Fire TV → Developer options → ADB debugging → On\n\n" +
                    "Then come back to Aura and choose Set up Home button again.",
                "Open Settings"
            ) {
                val tries = listOf(Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS)
                for (a in tries) {
                    try { act.startActivity(Intent(a)); break } catch (e: Exception) { }
                }
            }
            return
        }
        connect(act, done)
    }

    private fun qr(text: String, size: Int): android.graphics.Bitmap? = try {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(
            text, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
            mapOf(com.google.zxing.EncodeHintType.MARGIN to 1)
        )
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.RGB_565)
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        bmp
    } catch (t: Throwable) { null }

    private fun tvAddress(): String? = hosts().firstOrNull { it != "127.0.0.1" && it != "localhost" }

    /**
     * Fire TV route: newer Fire OS blocks apps on the TV from using the TV's own ADB, so the
     * one-time switch-on is done by the Aura Setup app on a phone. This waits and celebrates
     * the moment the phone has finished.
     */
    private fun phoneSetup(act: Activity, done: () -> Unit) {
        val look = Look(act, Store(act))
        val body = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val code = qr(BuildConfig.SETUP_APK, look.dp(220))
        if (code != null) {
            val iv = android.widget.ImageView(act)
            iv.setImageBitmap(code)
            iv.background = Ui.round(android.graphics.Color.WHITE, look.dpf(14f))
            iv.setPadding(look.dp(8), look.dp(8), look.dp(8), look.dp(8))
            iv.clipToOutline = true
            body.addView(iv, LinearLayout.LayoutParams(look.dp(236), look.dp(236)))
        }
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        val adbStep = if (adbOn(act)) "✓  ADB debugging is on" else
            "1.  Settings → My Fire TV → About → press OK on the device name 7 times, then Developer options → ADB debugging → On"
        val steps = Ui.tv(act, look, 16f, 0xE6FFFFFF.toInt())
        steps.text = "$adbStep\n\n" +
            "2.  On your Android phone, scan the code to get the Aura Setup app\n\n" +
            "3.  Open it and tap Find my Fire TV, then choose OK on the box that appears here\n\n" +
            (tvAddress()?.let { "This TV's address: $it" } ?: "")
        col.addView(steps)
        val waiting = Ui.tv(act, look, 15f, look.accent, true)
        waiting.text = "Waiting for your phone…"
        col.addView(waiting, LinearLayout.LayoutParams(-2, -2).apply { topMargin = look.dp(14) })
        body.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = look.dp(26) })

        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        box.addView(body)
        val d = Ui.dialog(act, "Set up the Home button with your phone", box, 880)
        var watching = true
        val btns = Ui.buttons(act, look, listOf<Pair<String, () -> Unit>>(
            "Try on this TV instead" to { watching = false; d.dismiss(); connect(act, done) },
            "Close" to { watching = false; d.dismiss() }
        ))
        box.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(20) })
        d.setOnDismissListener { watching = false }
        d.show()
        btns.getChildAt(btns.childCount - 1)?.requestFocus()

        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val poll = object : Runnable {
            override fun run() {
                if (!watching || act.isFinishing) return
                if (guardEnabled(act)) {
                    watching = false
                    d.dismiss()
                    Store(act).put(K.HOME_OVERRIDE, true)
                    finish(act, true, null, done)
                    return
                }
                if (!adbOn(act)) waiting.text = "Waiting for ADB debugging to be switched on…"
                else waiting.text = "Waiting for your phone…"
                h.postDelayed(this, 2000)
            }
        }
        h.postDelayed(poll, 2000)
    }

    /** Every address the device's own ADB service might answer on. */
    private fun hosts(): List<String> {
        val out = mutableListOf("127.0.0.1", "localhost")
        try {
            for (ni in java.net.NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses) {
                    if (a is java.net.Inet4Address && !a.isLoopbackAddress) a.hostAddress?.let { out.add(it) }
                }
            }
        } catch (e: Exception) { }
        return out.distinct()
    }

    private fun portOpen(host: String): Boolean = try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, 5555), 1500) }
        true
    } catch (e: Exception) { false }

    private fun connect(act: Activity, done: () -> Unit) {
        val look = Look(act, Store(act))
        val msg: TextView = Ui.tv(act, look, 17f, 0xE6FFFFFF.toInt())
        msg.text = "A box will pop up on screen asking to allow debugging.\n\n" +
            "Tick “Always allow from this computer”, then choose OK / Allow.\n\nConnecting…"
        val box = LinearLayout(act)
        box.addView(msg)
        val d = Ui.dialog(act, "Step 2 of 2 — choose Allow", box, 640, false)
        d.show()
        Thread {
            val log = StringBuilder()
            var ok = false
            try {
                val dir = File(act.filesDir, "adb").apply { mkdirs() }
                val priv = File(dir, "adbkey")
                val pub = File(dir, "adbkey.pub")
                if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
                val keys = AdbKeyPair.read(priv, pub)
                val candidates = hosts()
                val open = candidates.filter { portOpen(it) }
                log.append("open: ").append(if (open.isEmpty()) "none" else open.joinToString()).append('\n')
                // Fire OS often drops the first connection while it shows the Allow box,
                // so keep trying for about a minute while the user answers it.
                val deadline = System.currentTimeMillis() + 70_000L
                var attempt = 0
                while (!ok && System.currentTimeMillis() < deadline && !act.isFinishing) {
                    attempt++
                    val n = attempt
                    act.runOnUiThread {
                        msg.text = "A box will pop up on screen asking to allow debugging.\n\n" +
                            "Tick “Always allow from this computer”, then choose OK / Allow.\n\n" +
                            "Waiting for you to choose Allow… (try $n)"
                    }
                    for (host in (if (open.isEmpty()) candidates else open)) {
                        try {
                            Dadb.create(host, 5555, keys).use { adb ->
                                adb.shell("settings put secure enabled_accessibility_services ${servicesValue(act)}")
                                adb.shell("settings put secure accessibility_enabled 1")
                                adb.shell("pm grant ${act.packageName} android.permission.WRITE_SECURE_SETTINGS")
                            }
                            if (guardEnabled(act) || canWriteSecure(act)) { ok = true; break }
                            log.append(host).append(": connected but settings didn't change\n")
                        } catch (t: Throwable) {
                            log.append(host).append(": ").append(t.javaClass.simpleName)
                                .append(t.message?.let { " ($it)" } ?: "").append('\n')
                        }
                    }
                    if (!ok) Thread.sleep(2500)
                }
            } catch (t: Throwable) {
                log.append("setup: ").append(t.javaClass.simpleName).append(t.message?.let { " ($it)" } ?: "").append('\n')
            }
            val details = log.toString().lines().filter { it.isNotBlank() }.distinct().takeLast(6).joinToString("\n")
            act.runOnUiThread {
                if (act.isFinishing) return@runOnUiThread
                d.dismiss()
                Store(act).put(K.HOME_OVERRIDE, true)
                ensure(act)
                finish(act, guardEnabled(act), if (ok) null else details, done)
            }
        }.start()
    }

    private fun finish(act: Activity, ok: Boolean, error: String?, done: () -> Unit) {
        if (ok) {
            Ui.confirm(
                act, "All set ✓",
                "The Home button now brings you back to Aura.\n\n" +
                    "You can switch ADB debugging off again if you like — Aura won't need it.",
                "Done"
            ) { done() }
        } else {
            Ui.confirm(
                act, "That didn't work",
                "Aura couldn't switch the Home button on.\n\n" +
                    "• Check Settings → My Fire TV → Developer options → ADB debugging is On\n" +
                    "• When the “Allow debugging?” box appears, tick Always allow and choose OK\n" +
                    "• If it still fails, restart the Fire TV and try once more" +
                    (if (error != null) "\n\nDetails:\n$error" else ""),
                "Try again"
            ) { start(act, done) }
        }
    }
}
