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

    private fun connect(act: Activity, done: () -> Unit) {
        val look = Look(act, Store(act))
        val msg: TextView = Ui.tv(act, look, 17f, 0xE6FFFFFF.toInt())
        msg.text = "A box will pop up on screen asking to allow debugging.\n\n" +
            "Tick “Always allow from this computer”, then choose OK / Allow."
        val box = LinearLayout(act)
        box.addView(msg)
        val d = Ui.dialog(act, "Step 2 of 2 — choose Allow", box, 620, false)
        d.show()
        Thread {
            var error: String? = null
            try {
                val dir = File(act.filesDir, "adb").apply { mkdirs() }
                val priv = File(dir, "adbkey")
                val pub = File(dir, "adbkey.pub")
                if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
                val keys = AdbKeyPair.read(priv, pub)
                Dadb.create("127.0.0.1", 5555, keys).use { adb ->
                    adb.shell("settings put secure enabled_accessibility_services ${servicesValue(act)}")
                    adb.shell("settings put secure accessibility_enabled 1")
                    adb.shell("pm grant ${act.packageName} android.permission.WRITE_SECURE_SETTINGS")
                }
            } catch (t: Throwable) {
                error = t.message ?: t.javaClass.simpleName
            }
            act.runOnUiThread {
                if (act.isFinishing) return@runOnUiThread
                d.dismiss()
                Store(act).put(K.HOME_OVERRIDE, true)
                ensure(act)
                finish(act, guardEnabled(act), error, done)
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
                "Aura couldn't switch the Home button on" + (if (error != null) " ($error)" else "") + ".\n\n" +
                    "Check ADB debugging is on and choose Allow when the box appears, then try again.",
                "Try again"
            ) { start(act, done) }
        }
    }
}
