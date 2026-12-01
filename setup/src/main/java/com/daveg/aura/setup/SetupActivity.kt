package com.daveg.aura.setup

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Aura Setup: a one-time helper for phones. Fire OS blocks apps on the TV from using the TV's
 * own ADB, but it still accepts a connection from another device on the same Wi-Fi. This app
 * finds the Fire TV, connects (the TV asks the user to Allow once), installs Aura if needed and
 * switches on Aura's Home button service. After that Aura looks after itself.
 */
class SetupActivity : Activity() {
    private val accent = 0xFF8B7CFF.toInt()
    private lateinit var col: LinearLayout
    @Volatile private var busy = false

    private val service = "com.daveg.aura/com.daveg.aura.HomeGuardService"
    private val auraPkg = "com.daveg.aura"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0C0C14.toInt()
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF0C0C14.toInt()); isFillViewport = true }
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(32))
        }
        scroll.addView(col)
        setContentView(scroll)
        intro()
    }

    // ------------------------------------------------------------------ UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun text(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = s
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
    }

    private fun button(label: String, primary: Boolean, run: () -> Unit): TextView = text(label, 17f, Color.WHITE, primary).apply {
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(16), dp(20), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(if (primary) accent else 0x22FFFFFF)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { if (!busy) run() }
    }

    private fun screen(title: String, body: String, buttons: List<Pair<String, () -> Unit>> = emptyList(), extra: View? = null, spinner: Boolean = false) {
        col.removeAllViews()
        col.addView(text("Aura Setup", 14f, accent, true))
        col.addView(text(title, 28f, Color.WHITE, true), lp(top = 10))
        col.addView(text(body, 17f, 0xCCFFFFFF.toInt()), lp(top = 14))
        if (spinner) col.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(28); gravity = Gravity.CENTER_HORIZONTAL })
        if (extra != null) col.addView(extra, lp(top = 22))
        buttons.forEachIndexed { i, (label, run) ->
            col.addView(button(label, i == 0, run), lp(top = if (i == 0) 28 else 12))
        }
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun ui(f: () -> Unit) = runOnUiThread { if (!isFinishing) f() }

    // ------------------------------------------------------------------ screens

    private fun intro() {
        screen(
            "Set up your Fire TV",
            "This makes the Home button on your Fire TV remote open Aura. You only need to do it once.\n\n" +
                "Before you start, on the Fire TV:\n" +
                "1.  Settings → My Fire TV → About → press OK on the device name 7 times\n" +
                "2.  Back to My Fire TV → Developer options → ADB debugging → On\n\n" +
                "Make sure this phone is on the same Wi‑Fi as the TV.",
            listOf("Find my Fire TV" to { scan() }, "Enter the TV's address myself" to { manual() })
        )
    }

    private fun manual() {
        val et = EditText(this).apply {
            hint = "e.g. 192.168.1.45"
            setHintTextColor(0x66FFFFFF)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0x1AFFFFFF); setStroke(dp(2), accent) }
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        screen(
            "TV address",
            "On the Fire TV: Settings → My Fire TV → About → Network. Type the IP address shown there.",
            listOf(
                "Connect" to { val h = et.text.toString().trim().substringBefore(':'); if (h.isNotEmpty()) connect(h) },
                "Back" to { intro() }
            ),
            et
        )
    }

    private fun scan() {
        screen("Looking for your TV…", "Searching your Wi‑Fi for Fire TVs with ADB debugging on.", spinner = true)
        busy = true
        Thread {
            val me = myIp()
            val found = if (me == null) emptyList() else findTvs(me)
            busy = false
            ui {
                when {
                    me == null -> screen(
                        "Not on Wi‑Fi",
                        "Connect this phone to the same Wi‑Fi as your Fire TV, then try again.",
                        listOf("Try again" to { scan() }, "Enter the TV's address myself" to { manual() })
                    )
                    found.isEmpty() -> screen(
                        "No TV found",
                        "Nothing on your Wi‑Fi is accepting setup connections.\n\n" +
                            "• Check ADB debugging is On (Settings → My Fire TV → Developer options)\n" +
                            "• Make sure the phone and TV are on the same Wi‑Fi (not a guest network)\n" +
                            "• Restart the TV if you've only just switched ADB debugging on",
                        listOf("Search again" to { scan() }, "Enter the TV's address myself" to { manual() })
                    )
                    found.size == 1 -> connect(found[0].first)
                    else -> screen(
                        "Which TV?",
                        "More than one device was found. Pick the Fire TV you want to set up — its address is in Settings → My Fire TV → About → Network.",
                        found.map { (ip, name) -> (if (name != null) "$name  ·  $ip" else ip) to { connect(ip) } } +
                            listOf("Search again" to { scan() })
                    )
                }
            }
        }.start()
    }

    private fun myIp(): String? {
        var fallback: String? = null
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses) {
                    if (a is Inet4Address && a.isSiteLocalAddress) {
                        val h = a.hostAddress ?: continue
                        if (ni.name.startsWith("wlan")) return h
                        if (fallback == null && !ni.name.startsWith("rmnet")) fallback = h
                    }
                }
            }
        } catch (e: Exception) { }
        return fallback
    }

    private fun portOpen(host: String, timeout: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, 5555), timeout) }
        true
    } catch (e: Exception) { false }

    /** Every device on the /24 network with ADB's port open, with its network name where it has one. */
    private fun findTvs(me: String): List<Pair<String, String?>> {
        val base = me.substringBeforeLast('.')
        val hits = Collections.synchronizedList(mutableListOf<String>())
        val pool = Executors.newFixedThreadPool(48)
        for (i in 1..254) {
            val h = "$base.$i"
            if (h == me) continue
            pool.execute { if (portOpen(h, 700)) hits.add(h) }
        }
        pool.shutdown()
        pool.awaitTermination(20, TimeUnit.SECONDS)
        return hits.sortedBy { it.substringAfterLast('.').toIntOrNull() ?: 0 }.map { ip ->
            val name = try {
                val n = InetAddress.getByName(ip).canonicalHostName
                if (n == ip) null else n.substringBefore('.')
            } catch (e: Exception) { null }
            ip to name
        }
    }

    private fun keys(): AdbKeyPair {
        val dir = File(filesDir, "adb").apply { mkdirs() }
        val priv = File(dir, "adbkey")
        val pub = File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    private fun connect(host: String) {
        screen(
            "Look at your TV",
            "A box will appear on the TV asking “Allow USB debugging?”.\n\n" +
                "Use the remote to tick “Always allow from this computer”, then choose OK.",
            spinner = true
        )
        busy = true
        Thread {
            var result = "error"
            var lastError: String? = null
            val deadline = System.currentTimeMillis() + 90_000L
            try {
                val k = keys()
                while (result == "error" && System.currentTimeMillis() < deadline && !isFinishing) {
                    try {
                        Dadb.create(host, 5555, k).use { adb ->
                            val pkgs = adb.shell("pm list packages $auraPkg").output
                            if (pkgs.lines().none { it.trim() == "package:$auraPkg" }) {
                                result = "noaura"
                                return@use
                            }
                            enable(adb)
                            val now = adb.shell("settings get secure enabled_accessibility_services").output
                            result = if (now.contains(service)) "ok" else "unchanged"
                        }
                    } catch (t: Throwable) {
                        lastError = t.javaClass.simpleName + (t.message?.let { ": $it" } ?: "")
                        Thread.sleep(2500)
                    }
                }
            } catch (t: Throwable) {
                lastError = t.javaClass.simpleName + (t.message?.let { ": $it" } ?: "")
            }
            busy = false
            ui {
                when (result) {
                    "ok" -> done()
                    "noaura" -> screen(
                        "Aura isn't on this TV yet",
                        "Install Aura on the TV straight from this phone? It takes about a minute.",
                        listOf("Install Aura" to { install(host) }, "Back" to { intro() })
                    )
                    "unchanged" -> screen(
                        "Nearly there",
                        "The TV connected, but didn't accept the change. Restart the TV and try once more.",
                        listOf("Try again" to { connect(host) }, "Back" to { intro() })
                    )
                    else -> screen(
                        "Couldn't connect",
                        "The TV at $host didn't let Aura Setup in.\n\n" +
                            "• Choose OK on the “Allow USB debugging?” box (tick Always allow)\n" +
                            "• If no box appeared, switch ADB debugging off and on again, then retry\n" +
                            "• Close any other ADB apps on your phones or computers\n\n" +
                            "Details: ${lastError ?: "timed out"}",
                        listOf("Try again" to { connect(host) }, "Back" to { intro() })
                    )
                }
            }
        }.start()
    }

    private fun enable(adb: Dadb) {
        val cur = adb.shell("settings get secure enabled_accessibility_services").output.trim()
        val parts = cur.split(':').filter { it.isNotBlank() && it != "null" && !it.equals(service, ignoreCase = true) }
        val value = (parts + service).joinToString(":")
        adb.shell("settings put secure enabled_accessibility_services '$value'")
        adb.shell("settings put secure accessibility_enabled 1")
        adb.shell("pm grant $auraPkg android.permission.WRITE_SECURE_SETTINGS")
        adb.shell("am start -n $auraPkg/.MainActivity")
    }

    private fun install(host: String) {
        screen("Installing Aura…", "Downloading Aura and sending it to your TV.", spinner = true)
        busy = true
        Thread {
            var err: String? = null
            try {
                val f = File(cacheDir, "Aura-Launcher.apk")
                val c = URL(BuildConfig.AURA_APK).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Aura-Setup")
                c.connectTimeout = 15000
                c.readTimeout = 60000
                c.inputStream.use { inp -> FileOutputStream(f).use { inp.copyTo(it) } }
                Dadb.create(host, 5555, keys()).use { it.install(f) }
            } catch (t: Throwable) {
                err = t.javaClass.simpleName + (t.message?.let { ": $it" } ?: "")
            }
            busy = false
            ui {
                if (err == null) connect(host)
                else screen("Install failed", "Couldn't install Aura on the TV.\n\nDetails: $err",
                    listOf("Try again" to { install(host) }, "Back" to { intro() }))
            }
        }.start()
    }

    private fun done() {
        screen(
            "All set ✓",
            "Aura is now opening on your TV, and the Home button will bring you back to it.\n\n" +
                "You can switch ADB debugging off again if you like — Aura keeps itself switched on, even after Fire OS updates.\n\n" +
                "You won't need this app again.",
            listOf("Close" to { finish() })
        )
    }
}
